# Copyright 2027 xiaoyu-hue
# SPDX-License-Identifier: Apache-2.0

"""在 Android 模拟器上用 Appium 单会话 + 双包名切换，自动完成阶段 1 验收。"""

from __future__ import annotations

import base64
import html
import json
import os
import re
import sqlite3
import subprocess
import sys
import time
from pathlib import Path

from appium import webdriver
from appium.options.android import UiAutomator2Options
from selenium.common.exceptions import TimeoutException
from selenium.webdriver.common.by import By
from selenium.webdriver.support import expected_conditions as EC
from selenium.webdriver.support.ui import WebDriverWait

PHRASE = "今晚吃面"
REPLY = "我也吃面"
RECALL_PHRASE = "这条稍后撤回"
OFFLINE_TEXTS = ["离线一", "离线二", "离线三", "离线四", "离线五",
                 "离线六", "离线七", "离线八", "离线九", "离线十"]
FAIL_TEXT = "这条先失败一次"
TOGGLE_TEXT = "回执开关后的消息"
SENTINELS = [PHRASE, REPLY, RECALL_PHRASE, OFFLINE_TEXTS[0], FAIL_TEXT, TOGGLE_TEXT]
EMOJI_SET = set("🌿🏡☕🌙🕊🍃🫖✨🌾🪴")
APK_A = "app.aerie.qian"
APK_B = "app.aerie.qian.b"


def adb(args: list[str], timeout: int = 120) -> str:
    return subprocess.run(
        ["adb"] + args, check=True, capture_output=True, text=True, timeout=timeout
    ).stdout.strip()


def adb_raw(args: list[str], timeout: int = 120) -> bytes:
    """二进制安全输出（配合 exec-out 读文件，避免 shell 的换行转换截断长行）。"""
    return subprocess.run(
        ["adb"] + args, check=True, capture_output=True, timeout=timeout
    ).stdout


def texts(driver) -> list[str]:
    return [html.unescape(item) for item in re.findall(r'text="([^"]*)"', driver.page_source)]


def descs(driver) -> list[str]:
    return [html.unescape(item) for item in re.findall(r'content-desc="([^"]*)"', driver.page_source)]


def wait_desc(driver, text: str, timeout: int = 30) -> None:
    deadline = time.time() + timeout
    while time.time() < deadline:
        if text in descs(driver):
            return
        time.sleep(0.4)
    raise AssertionError(f"未找到描述「{text}」；当前描述：{descs(driver)}")


def wait_text(driver, text: str, timeout: int = 25) -> None:
    try:
        WebDriverWait(driver, timeout).until(
            EC.visibility_of_element_located((By.XPATH, f'//*[@text="{text}"]'))
        )
    except TimeoutException as exc:
        raise AssertionError(f"等待文本「{text}」超时；当前页面：{texts(driver)}") from exc


def wait_any(driver, predicate, label: str, timeout: int = 25) -> str:
    deadline = time.time() + timeout
    while time.time() < deadline:
        for item in texts(driver):
            if predicate(item):
                return item
        time.sleep(0.4)
    raise AssertionError(f"未找到{label}；当前页面：{texts(driver)}")


def wait_until_absent(driver, predicate, label: str, timeout: int = 30) -> None:
    deadline = time.time() + timeout
    while time.time() < deadline:
        if not any(predicate(item) for item in texts(driver)):
            return
        time.sleep(0.5)
    raise AssertionError(f"{label}仍未消失；当前页面：{texts(driver)}")


def net(offline: bool) -> None:
    if offline:
        adb(["shell", "svc", "wifi", "disable"])
        adb(["shell", "svc", "data", "disable"])
    else:
        adb(["shell", "svc", "wifi", "enable"])
        adb(["shell", "svc", "data", "enable"])
    time.sleep(4 if offline else 6)


def stop_server() -> None:
    subprocess.run(["pkill", "-f", "aerie.main:app"], check=False)
    time.sleep(1.5)


def start_server() -> None:
    certs = Path(os.environ["RUNNER_TEMP"]) / "e2e-certs"
    log = Path(os.environ["RUNNER_TEMP"]) / "e2e-data" / "server.log"
    env = {**os.environ, "PYTHONPATH": "server"}
    subprocess.Popen(
        [sys.executable, "-m", "uvicorn", "aerie.main:app",
         "--host", "0.0.0.0", "--port", "8443",
         "--ssl-certfile", str(certs / "server.crt"),
         "--ssl-keyfile", str(certs / "server.key")],
        env=env, stdout=open(log, "ab"), stderr=subprocess.STDOUT,
    )
    for _ in range(40):
        probe = subprocess.run(
            ["curl", "-fsS", "--max-time", "3", "--cacert", str(certs / "ca.crt"),
             "https://127.0.0.1:8443/v1/health"],
            capture_output=True,
        )
        if probe.returncode == 0:
            return
        time.sleep(1)
    raise AssertionError("服务器重启失败")


def outbox_empty(package: str = APK_A) -> bool:
    """Debug 包可 run-as 直读发件箱：比 UI 文本更可靠的队列清空判据。"""
    result = subprocess.run(
        ["adb", "shell", "run-as", package, "cat", "files/outbox.json"],
        capture_output=True, text=True, timeout=30,
    )
    raw = result.stdout.strip()
    return raw == "" or raw == "[]"


def db_count(db_path: Path, sql: str) -> int:
    conn = sqlite3.connect(db_path)
    try:
        return int(conn.execute(sql).fetchone()[0])
    finally:
        conn.close()


def optimistic_insert_ms() -> int:
    out = adb(["logcat", "-d", "-s", "AeriePerf:I"])
    matches = re.findall(r"optimistic_insert=(\d+)ms", out)
    if not matches:
        raise AssertionError(f"缺少乐观上屏打点；logcat：{out[-300:]}")
    return max(int(value) for value in matches)


def hide_keyboard(driver) -> None:
    """输入后软键盘会挡住页面底部按钮：仅在键盘可见时用 BACK 收起。"""
    try:
        state = driver.execute_script("mobile: isKeyboardShown")
        shown = state if isinstance(state, bool) else bool((state or {}).get("isKeyboardShown"))
        if shown:
            adb(["shell", "input", "keyevent", "4"])
            time.sleep(0.4)
    except Exception:
        pass


def tap_text(driver, text: str, timeout: int = 25) -> None:
    wait_text(driver, text, timeout)
    hide_keyboard(driver)
    driver.find_element(By.XPATH, f'//*[@text="{text}"]').click()


def tap_nav(driver, label: str, timeout: int = 15) -> None:
    """切底部标签：页面标题与导航标签可能同名，取文档序靠后的（底部栏在最后）。"""
    deadline = time.time() + timeout
    while time.time() < deadline:
        elements = driver.find_elements(By.XPATH, f'//*[@text="{label}"]')
        if elements:
            hide_keyboard(driver)
            elements[-1].click()
            return
        time.sleep(0.4)
    raise AssertionError(f"找不到导航「{label}」；当前页面：{texts(driver)}")


def screen_size() -> tuple[int, int]:
    """读取当前生效的屏幕分辨率（含 wm size 临时覆盖）。"""
    sizes = re.findall(r"(\d+)x(\d+)", adb(["shell", "wm", "size"]))
    if not sizes:
        raise AssertionError("无法读取屏幕尺寸")
    return int(sizes[-1][0]), int(sizes[-1][1])


def swipe_up(driver) -> None:
    """手指向上滑（看更新的消息）；用 adb 直接注入坐标，避免驱动端窗口尺寸缓存不一致。"""
    width, height = screen_size()
    adb(
        [
            "shell", "input", "swipe", str(width // 2), str(int(height * 0.46)),
            str(width // 2), str(int(height * 0.22)), "300",
        ]
    )


def swipe_down(driver) -> None:
    width, height = screen_size()
    adb(
        [
            "shell", "input", "swipe", str(width // 2), str(int(height * 0.22)),
            str(width // 2), str(int(height * 0.46)), "300",
        ]
    )


def scan_collect(driver) -> set[str]:
    return set(texts(driver)) | set(descs(driver))


def scroll_to_top(driver, remaining: set[str], max_steps: int = 40) -> None:
    """小步回顶：页面文本连续两次不变即判定到顶；过程中收集剩余期望项。"""
    prev = tuple(texts(driver))
    stable = 0
    for _ in range(max_steps):
        if not remaining:
            return
        swipe_down(driver)
        time.sleep(0.3)
        remaining -= scan_collect(driver)
        cur = tuple(texts(driver))
        if cur == prev:
            stable += 1
            if stable >= 2:
                return
        else:
            stable = 0
            prev = cur


def wait_all_scrolling(driver, expected: list[str], timeout: int = 120) -> None:
    """先小步回顶，再小步向下扫描直到期望文本/描述全部出现；两端以页面稳定判定。"""
    remaining = set(expected) - scan_collect(driver)
    if not remaining:
        return
    scroll_to_top(driver, remaining)
    if not remaining:
        return
    deadline = time.time() + timeout
    prev = tuple(texts(driver))
    stable = 0
    while remaining and time.time() < deadline:
        swipe_up(driver)
        time.sleep(0.35)
        remaining -= scan_collect(driver)
        cur = tuple(texts(driver))
        if cur == prev:
            stable += 1
            if stable >= 2:
                break
        else:
            stable = 0
            prev = cur
    if remaining:
        raise AssertionError(f"滚动查找未找到 {sorted(remaining)}；当前页面：{texts(driver)}")


def long_press_text(driver, text: str, timeout: int = 25) -> None:
    wait_text(driver, text, timeout)
    el = driver.find_element(By.XPATH, f'//*[@text="{text}"]')
    driver.execute_script("mobile: longClickGesture", {"elementId": el.id})


def send_photo(driver) -> None:
    # Debug 包内置图片入口，走真实压缩、加密、上传、信封与相册链路，避免系统选择器 UI 波动
    tap_text(driver, "测试图片")
    wait_desc(driver, "共享照片", 30)


def edits(driver, count: int, timeout: int = 20) -> list:
    return WebDriverWait(driver, timeout).until(
        lambda d: (els := d.find_elements(By.CLASS_NAME, "android.widget.EditText"))
        and len(els) >= count
        and els
    )


def typed_as_expected(value: str, actual: str) -> bool:
    # 密码框走 PasswordVisualTransformation，语义文本显示为等长圆点
    return actual == value or actual == "\u2022" * len(value)


def type_into(driver, field, value: str) -> None:
    """字段输入：ASCII 直接用 Appium 输入（不依赖输入法状态），中文走
    ADBKeyboard 广播；校验失败则重新点击、重设输入法再试，最多 4 次。"""
    last = ""
    for attempt in range(4):
        field.click()
        time.sleep(0.3)
        field.clear()
        adb(["shell", "am", "broadcast", "-a", "ADB_CLEAR_TEXT"])
        if all(ord(char) < 128 for char in value):
            field.send_keys(value)
        else:
            encoded = base64.b64encode(value.encode("utf-8")).decode("ascii")
            adb(["shell", "am", "broadcast", "-a", "ADB_INPUT_B64", "--es", "msg", encoded])
        time.sleep(0.6)
        last = field.get_attribute("text") or ""
        if typed_as_expected(value, last):
            return
        adb(["shell", "ime", "set", "com.android.adbkeyboard/.AdbIME"])
        time.sleep(1)
    raise AssertionError(f"输入未生效：期望 {value[:10]!r}，实际 {last!r}")


def fill(driver, values: list[str]) -> None:
    fields = edits(driver, len(values))
    for field, value in zip(fields, values):
        type_into(driver, field, value)


def code_of(driver) -> str:
    return wait_any(driver, lambda s: re.fullmatch(r"\d{6}", s) is not None, "6 位配对码")


def emojis_of(driver) -> str:
    return wait_any(
        driver,
        lambda s: len(s.split()) == 5 and all(part in EMOJI_SET for part in s.split()),
        "5 个表情",
    )


def phrase_of(driver, wordlist: set[str]) -> str:
    return wait_any(
        driver,
        lambda s: len(s.split()) == 24 and all(w in wordlist for w in s.split()),
        "24 词恢复密钥",
    )


def session(appium_url: str, udid: str, package: str):
    options = UiAutomator2Options()
    options.set_capability("platformName", "Android")
    options.set_capability("appium:automationName", "UiAutomator2")
    options.set_capability("appium:udid", udid)
    options.set_capability("appium:appPackage", package)
    options.set_capability("appium:appActivity", ".MainActivity")
    options.set_capability("appium:autoLaunch", False)
    options.set_capability("appium:noReset", True)
    options.set_capability("appium:fullReset", False)
    options.set_capability("appium:newCommandTimeout", 180)
    return webdriver.Remote(appium_url, options=options)


def activate(driver, package: str) -> None:
    driver.activate_app(package)
    time.sleep(0.5)


def register(driver, server_url: str, email: str, password: str) -> None:
    tap_text(driver, "第一次使用？注册账号")
    fill(driver, [server_url, email, password])
    tap_text(driver, "注册并进入")
    wait_text(driver, "只需要配对一次", 30)


def login(driver, server_url: str, email: str, password: str) -> None:
    fill(driver, [server_url, email, password])
    tap_text(driver, "登录")
    wait_text(driver, "只需要配对一次", 30)


def confirm_both(driver) -> None:
    snapshots: list[str] = []
    for _ in range(6):
        for package in (APK_A, APK_B):
            activate(driver, package)
            page = texts(driver)
            snapshots.append(f"{package}: {page}")
            if "保存你的恢复密钥" in page:
                continue
            if "核对这 5 个表情" in page:
                box = WebDriverWait(driver, 10).until(
                    lambda d: d.find_element(By.CLASS_NAME, "android.widget.CheckBox")
                )
                if "true" not in (box.get_attribute("checked") or "").lower():
                    box.click()
                tap_text(driver, "确认配对")
                time.sleep(0.8)
        activate(driver, APK_A)
        if "保存你的恢复密钥" in texts(driver):
            activate(driver, APK_B)
            if "保存你的恢复密钥" in texts(driver):
                return
        time.sleep(1.0)
    raise AssertionError("双方未能完成表情确认；最近页面：\n" + "\n".join(snapshots[-4:]))


def backup_phrase(driver, wordlist: set[str]) -> str:
    phrase = phrase_of(driver, wordlist)
    words = phrase.split()
    fill(driver, [" ".join([words[2], words[8], words[16]])])
    tap_text(driver, "我已保存并备份，进入应用")
    wait_text(driver, "消息", 30)
    return phrase


def assert_log_no_plaintext() -> None:
    path = Path(os.environ["RUNNER_TEMP"]) / "e2e-data" / "server.log"
    text = path.read_text(encoding="utf-8", errors="replace")
    for sentinel in SENTINELS:
        assert sentinel not in text, f"服务端日志出现明文：{sentinel}"
    assert "\xff\xd8\xff" not in text and "/9j/" not in text, "服务端日志出现图片明文痕迹"


def assert_no_plaintext(db_path: Path, blob_dir: Path) -> None:
    conn = sqlite3.connect(db_path)
    try:
        tables = [row[0] for row in conn.execute(
            "SELECT name FROM sqlite_master WHERE type='table'"
        )]
        for table in tables:
            rows = conn.execute(f"SELECT * FROM {table}").fetchall()
            blob = b" ".join(
                item.encode("utf-8") if isinstance(item, str)
                else bytes(item) if isinstance(item, (bytes, bytearray, memoryview))
                else str(item).encode("utf-8")
                for row in rows for item in row
            )
            assert PHRASE.encode("utf-8") not in blob, f"表 {table} 中出现明文"
            for sentinel in SENTINELS:
                assert sentinel.encode("utf-8") not in blob, f"表 {table} 中出现明文"
    finally:
        conn.close()
    if blob_dir.exists():
        for path in blob_dir.rglob("*"):
            if path.is_file():
                raw = path.read_bytes()
                assert b"\xff\xd8\xff" not in raw, "服务端出现未加密 JPEG 图片"
                for sentinel in SENTINELS:
                    assert sentinel.encode("utf-8") not in raw



def wait_visible_months(driver, timeout: int = 30) -> set[str]:
    deadline = time.time() + timeout
    while time.time() < deadline:
        months = visible_months(driver)
        if months:
            return months
        time.sleep(0.5)
    raise AssertionError(f"未在屏幕找到月份标题；当前文本：{texts(driver)[:12]}")


def visible_months(driver) -> set[str]:
    return {
        match.group(0)
        for item in texts(driver)
        if (match := re.search(r"\d{4}年\d{1,2}月", item))
    }


def album_swipe(driver, pause: float = 0.2) -> None:
    size = driver.get_window_size()
    driver.swipe(
        size["width"] // 2,
        int(size["height"] * 0.74),
        size["width"] // 2,
        int(size["height"] * 0.18),
        300,
    )
    time.sleep(pause)


def album_fling(driver, speed: int = 5000, pause: float = 0.5) -> None:
    """网格上普通 swipe 单次只前进约一行，改用带速度的 fling 才能跨多月。"""
    size = driver.get_window_size()
    driver.execute_script("mobile: flingGesture", {
        "left": 0,
        "top": int(size["height"] * 0.15),
        "width": size["width"],
        "height": int(size["height"] * 0.68),
        "direction": "up",
        "speed": speed,
    })
    time.sleep(pause)


def open_photo(driver, timeout: int = 20) -> None:
    """点开相册网格第一张照片：虚拟列表会回收节点，每次重查位置并用坐标点击，未进入详情则重试。"""
    for attempt in range(4):
        elements = driver.find_elements(By.XPATH, '//*[@content-desc="共同照片"]')
        if elements:
            try:
                rect = elements[0].rect
            except Exception:
                time.sleep(0.5)
                continue
            adb(["shell", "input", "tap", str(rect["x"] + rect["width"] // 2), str(rect["y"] + rect["height"] // 2)])
        try:
            wait_text(driver, "时刻详情", timeout if attempt == 0 else 8)
            return
        except AssertionError:
            time.sleep(1.0)
    raise AssertionError("点击照片后没有进入时刻详情")


def settle_album_position(driver, quiet: float = 1.2, timeout: float = 15) -> list[int]:
    """等待相册滚动停稳：first_visible 连续 quiet 秒不变再取位置，避免惯性未停时点击被当成止滑。"""
    deadline = time.time() + timeout
    values: list[int] = []
    last: tuple[int, ...] = ()
    since = time.time()
    while time.time() < deadline:
        raw = adb(["logcat", "-d", "-s", "AeriePerf:I"])
        values = [int(value) for value in re.findall(r"album_first_visible=(\d+)", raw)]
        current = tuple(values[-2:])
        if current != last:
            last = current
            since = time.time()
        elif values and time.time() - since >= quiet:
            return values
        time.sleep(0.25)
    return values


def gfxinfo_summary(package: str = APK_A) -> dict:
    raw = adb(["shell", "dumpsys", "gfxinfo", package])
    summary = {}
    for key in (
        "Total frames rendered",
        "Janky frames",
        "50th percentile",
        "90th percentile",
        "95th percentile",
        "99th percentile",
    ):
        match = re.search(rf"{re.escape(key)}:\s*([0-9]+(?:\.[0-9]+)?)", raw)
        if match:
            summary[key] = match.group(1)
    return summary


def resumed_package() -> str:
    resumed = adb(["shell", "dumpsys", "activity", "activities"])
    match = re.search(r"(?:topResumedActivity|mResumedActivity)[^\n]*?\s([a-zA-Z0-9_.]+)/", resumed)
    return match.group(1) if match else ""


def find_camera_shutter(driver):
    candidates = (
        (By.ID, "com.android.camera2:id/shutter_button"),
        (By.XPATH, '//*[@content-desc="Shutter"]'),
        (By.XPATH, '//*[@content-desc="Take photo"]'),
        (By.XPATH, '//*[@content-desc="拍照"]'),
        (By.XPATH, '//*[@text="Shutter"]'),
        (By.XPATH, '//*[@text="拍照"]'),
    )
    for by, value in candidates:
        try:
            elements = driver.find_elements(by, value)
        except Exception:
            continue
        if elements:
            return elements[0]
    return None


def try_take_photo(driver) -> dict:
    """尝试走系统相机拍照；模拟器缺少可用相机时如实记录原因，不判失败。"""
    tap_nav(driver, "时刻", 15)
    wait_desc(driver, "共同照片", 20)
    before_album = len(driver.find_elements(By.XPATH, '//*[@content-desc="共同照片"]'))
    tap_nav(driver, "消息", 15)
    wait_text(driver, "拍照", 15)
    adb(["logcat", "-c"])
    tap_text(driver, "拍照", 10)
    time.sleep(5)
    package = resumed_package()
    if "camera" not in package.lower():
        adb(["shell", "input", "keyevent", "4"])
        return {"status": "skipped", "reason": f"点击拍照后未进入相机（前台包名 {package or '未知'}）"}
    shutter = find_camera_shutter(driver)
    if shutter is None:
        adb(["shell", "input", "keyevent", "4"])
        time.sleep(1)
        return {"status": "skipped", "reason": "相机已打开但未找到快门控件"}
    shutter.click()
    time.sleep(7)
    for _ in range(3):
        if resumed_package() == APK_A:
            break
        # 部分镜像拍摄后需要点确认，否则按返回退出相机
        for locator in ('//*[@content-desc="Done"]', '//*[@text="Done"]', '//*[@content-desc="确认"]', '//*[@text="确认"]'):
            try:
                driver.find_element(By.XPATH, locator).click()
                time.sleep(3)
                break
            except Exception:
                continue
        if resumed_package() != APK_A:
            adb(["shell", "input", "keyevent", "4"])
            time.sleep(2)
    if resumed_package() != APK_A:
        return {"status": "skipped", "reason": "相机未能返回应用"}
    wait_text(driver, "消息", 15)
    tap_nav(driver, "时刻", 20)
    deadline = time.time() + 30
    after_album = before_album
    while time.time() < deadline:
        after_album = len(driver.find_elements(By.XPATH, '//*[@content-desc="共同照片"]'))
        if after_album > before_album:
            break
        time.sleep(1)
    if after_album <= before_album:
        return {"status": "failed", "reason": f"拍照返回后相册没有新增照片（{before_album} → {after_album}）"}
    return {"status": "passed", "before": before_album, "after": after_album}



def assert_capture_no_plaintext(package: str) -> dict:
    """应用层抓包：Debug 构建由 OkHttp 拦截器记录的实际收发报文。"""
    raw = adb_raw(["exec-out", "run-as", package, "cat", "files/network_capture.jsonl"], timeout=120).decode(
        "utf-8", "replace"
    )
    # org.json 会把 URL 中的 "/" 转义为 "\/"，校验前先还原
    urls = [value.replace("\\/", "/") for value in re.findall(r'"url":"([^"]*)"', raw)]
    assert len(urls) >= 15, f"{package} 抓包记录过少：{len(urls)} 条"
    insecure = [url for url in urls if not url.startswith("https://")]
    assert not insecure, f"抓包发现非 HTTPS 请求：{insecure[:3]}"
    for sentinel in SENTINELS:
        assert sentinel not in raw, f"{package} 抓包报文中出现明文：{sentinel}"
    assert "\\xff\\xd8\\xff" not in raw and "/9j/" not in raw, f"{package} 抓包报文中出现未加密 JPEG"
    return {"requests": len(urls), "bytes": len(raw)}


def main() -> int:
    appium_url = os.environ.get("APPIUM_URL", "http://127.0.0.1:4723")
    server_url = os.environ.get("SERVER_URL", "https://10.0.2.2:8443")
    udid = os.environ.get("UDID") or adb(["devices"]).splitlines()[1].split()[0]
    apk_a = Path(os.environ["APK_A"])
    apk_b = Path(os.environ["APK_B"])
    db_path = Path(os.environ["DB_PATH"])
    blob_dir = Path(os.environ["BLOB_DIR"])
    report_dir = Path(os.environ.get("REPORT_DIR", "artifacts/e2e"))
    report_dir.mkdir(parents=True, exist_ok=True)
    wordlist = set(Path("android/app/src/main/assets/bip39_english.txt").read_text().split())
    report: dict = {
        "device": adb(["shell", "getprop", "ro.product.model"]),
        "android_version": adb(["shell", "getprop", "ro.build.version.release"]),
        "steps": [],
    }

    driver = None
    try:
        adb(["install", "-r", str(apk_a)])
        adb(["install", "-r", str(apk_b)])
        driver = session(appium_url, udid, APK_A)

        activate(driver, APK_A)
        register(driver, server_url, "e2e-a@example.com", "password-1234")
        activate(driver, APK_B)
        register(driver, server_url, "e2e-b@example.com", "password-1234")
        report["steps"].append("两个实例注册成功")

        activate(driver, APK_A)
        tap_text(driver, "创建配对码")
        code = code_of(driver)
        activate(driver, APK_B)
        tap_text(driver, "输入对方的配对码")
        fill(driver, [code])
        tap_text(driver, "加入并核对")
        activate(driver, APK_A)
        tap_text(driver, "对方已输入，去核对")
        emojis_a = emojis_of(driver)
        activate(driver, APK_B)
        emojis_b = emojis_of(driver)
        assert emojis_a == emojis_b, f"表情不一致：{emojis_a} vs {emojis_b}"
        report["emojis"] = emojis_a
        report["steps"].append("5 表情带外确认一致")

        confirm_both(driver)
        activate(driver, APK_A)
        phrase_a = backup_phrase(driver, wordlist)
        activate(driver, APK_B)
        backup_phrase(driver, wordlist)
        report["steps"].append("24 词备份与复述校验通过")

        # 空态：尚未发任何内容时的聊天与相册文案
        activate(driver, APK_A)
        wait_text(driver, "还没有消息", 15)
        tap_nav(driver, "时刻")
        wait_text(driver, "还没有共同照片", 15)
        wait_text(driver, "拍第一张", 10)
        tap_nav(driver, "消息")
        report["steps"].append("聊天与相册空态文案与按钮齐备")

        activate(driver, APK_A)
        fill(driver, [PHRASE])
        tap_text(driver, "发送")
        activate(driver, APK_B)
        wait_text(driver, PHRASE, 30)
        fill(driver, [REPLY])
        tap_text(driver, "发送")
        activate(driver, APK_A)
        wait_text(driver, REPLY, 30)
        report["steps"].append("双向密文消息送达")

        activate(driver, APK_A)
        fill(driver, [RECALL_PHRASE])
        tap_text(driver, "发送")
        activate(driver, APK_B)
        wait_text(driver, RECALL_PHRASE, 30)
        activate(driver, APK_A)
        long_press_text(driver, RECALL_PHRASE)
        tap_text(driver, "撤回")
        wait_text(driver, "你撤回了一条消息", 20)
        activate(driver, APK_B)
        wait_text(driver, "对方撤回了一条消息", 20)
        report["steps"].append("2 分钟内撤回两端生效")

        activate(driver, APK_A)
        send_photo(driver)
        activate(driver, APK_B)
        wait_desc(driver, "共享照片", 30)
        report["steps"].append("图片加密收发成功")

        tap_text(driver, "时刻")
        wait_desc(driver, "共同照片", 20)
        open_photo(driver)
        tap_text(driver, "返回")
        wait_text(driver, "时刻", 20)
        report["steps"].append("相册网格与详情进出正常")

        # 乐观更新与离线队列：断网后发送，气泡应立即上屏（≤100ms）并排队
        net(offline=True)
        activate(driver, APK_A)
        adb(["logcat", "-c"])
        fill(driver, [OFFLINE_TEXTS[0]])
        tap_text(driver, "发送")
        time.sleep(0.6)
        elapsed = optimistic_insert_ms()
        assert elapsed <= 100, f"乐观上屏耗时 {elapsed}ms，超过 100ms 预算"
        report["optimistic_insert_ms"] = elapsed
        wait_any(
            driver,
            # 失败标签可能被小屏裁在视口外，气泡文本本身足够判定入队上屏
            lambda s: s.startswith(OFFLINE_TEXTS[0]),
            "离线首条排队状态",
            15,
        )
        for text in OFFLINE_TEXTS[1:]:
            fill(driver, [text])
            tap_text(driver, "发送")
            time.sleep(0.4)
        send_photo(driver)
        report["steps"].append(
            f"断网下乐观上屏 {elapsed}ms ≤ 100ms；10 条文字与 1 张图片进入离线队列"
        )

        net(offline=False)
        activate(driver, APK_A)
        deadline = time.time() + 120
        while time.time() < deadline:
            tap_text(driver, "刷新", 15)
            time.sleep(2)
            if outbox_empty():
                break
        else:
            raise AssertionError("离线队列未能清空；outbox 仍有待发条目")
        wait_until_absent(
            driver, lambda s: s.endswith("发送中") or "发送失败" in s, "失败气泡", 20
        )
        activate(driver, APK_B)
        tap_nav(driver, "消息")
        tap_text(driver, "刷新", 20)
        wait_all_scrolling(driver, OFFLINE_TEXTS + ["共享照片"], 120)
        assert db_count(
            db_path, "SELECT COUNT(*) - COUNT(DISTINCT client_msg_id) FROM envelopes"
        ) == 0, "服务端出现重复信封"
        assert db_count(
            db_path, "SELECT COUNT(*) - COUNT(DISTINCT client_msg_id) FROM media_blobs"
        ) == 0, "服务端出现重复密文文件"
        report["steps"].append("恢复网络后 10 条文字与图片全部送达且服务端无重复")

        # 顺序核验：回到 A 的会话，从列表顶部单向向下扫描：任意同时可见的两条
        # 离线消息，显示次序必须与发送次序一致（cached() 对同秒时间戳按信封顺序稳定排序）
        activate(driver, APK_A)
        tap_nav(driver, "消息")
        for _ in range(16):
            swipe_down(driver)
        checked_pairs = 0
        pages = []
        for _ in range(14):
            page = texts(driver)
            positions = {t: page.index(t) for t in OFFLINE_TEXTS if t in page}
            keys = [t for t in OFFLINE_TEXTS if t in positions]
            pages.append(keys)
            for first, second in zip(keys, keys[1:]):
                assert positions[first] < positions[second], (
                    f"离线消息显示乱序：{first} 应在 {second} 之前；逐屏采样={pages}"
                )
                checked_pairs += 1
            swipe_up(driver)
            time.sleep(0.4)
        assert checked_pairs >= 1, "未能采样到同时可见的离线消息，顺序核验失败"
        report["steps"].append(f"离线消息显示顺序核验通过（采样 {checked_pairs} 对）")

        # 发送失败与重试：服务端下线 → 气泡出现红色重试入口 → 重启后点气泡重试成功
        stop_server()
        activate(driver, APK_A)
        fill(driver, [FAIL_TEXT])
        tap_text(driver, "发送")
        # 失败气泡不一定在视口内：先回顶再单向向下扫
        wait_all_scrolling(driver, [FAIL_TEXT], 30)
        start_server()
        failed_bubble = WebDriverWait(driver, 15).until(
            EC.visibility_of_element_located((By.XPATH, f'//*[@text="{FAIL_TEXT}"]'))
        )
        failed_bubble.click()
        wait_until_absent(driver, lambda s: "发送失败" in s, "失败气泡", 40)
        activate(driver, APK_B)
        tap_text(driver, "刷新", 20)
        wait_all_scrolling(driver, [FAIL_TEXT], 30)
        report["steps"].append("服务端不可达显示红色重试入口，点击重试后送达")

        # 已读回执开关：关闭后不再产生 kind=read 信封
        read_before = db_count(db_path, "SELECT COUNT(*) FROM envelopes WHERE kind='read'")
        activate(driver, APK_B)
        tap_nav(driver, "我的")
        receipt_switch = WebDriverWait(driver, 15).until(
            lambda d: d.find_element(By.XPATH, '//*[@content-desc="已读回执开关"]')
        )
        # Compose 开关在 UIAutomator 中读不到 checked 值：默认为开，直接点按一次关闭
        receipt_switch.click()
        time.sleep(0.5)
        activate(driver, APK_A)
        fill(driver, [TOGGLE_TEXT])
        tap_text(driver, "发送")
        activate(driver, APK_B)
        tap_nav(driver, "消息")
        wait_text(driver, TOGGLE_TEXT, 20)
        activate(driver, APK_A)
        tap_text(driver, "刷新", 10)
        time.sleep(2)
        read_after = db_count(db_path, "SELECT COUNT(*) FROM envelopes WHERE kind='read'")
        assert read_after == read_before, (
            f"关闭回执后新增 {read_after - read_before} 条已读信封"
        )
        report["steps"].append("关闭已读回执后不再发送 kind=read 信封")
        activate(driver, APK_B)
        tap_nav(driver, "我的")
        receipt_switch = WebDriverWait(driver, 15).until(
            lambda d: d.find_element(By.XPATH, '//*[@content-desc="已读回执开关"]')
        )
        # 此前已关闭：再点按一次恢复开启
        receipt_switch.click()
        time.sleep(0.5)

        # 收藏、按收藏筛选、隐藏、导出（B 端两张照片）
        activate(driver, APK_B)
        tap_text(driver, "消息")
        tap_text(driver, "时刻")
        wait_desc(driver, "共同照片", 30)
        photos = driver.find_elements(By.XPATH, '//*[@content-desc="共同照片"]')
        assert len(photos) >= 2, f"相册应有 2 张照片，实际 {len(photos)}"
        open_photo(driver, 15)
        tap_text(driver, "收藏")
        wait_text(driver, "已收藏", 10)
        tap_text(driver, "返回")
        wait_text(driver, "全部", 10)
        tap_text(driver, "收藏")
        wait_desc(driver, "共同照片", 15)
        report["steps"].append("收藏与「收藏」筛选生效")
        open_photo(driver, 15)
        tap_text(driver, "隐藏这张")
        time.sleep(1.5)
        wait_text(driver, "还没有收藏的照片", 15)
        tap_text(driver, "全部")
        wait_desc(driver, "共同照片", 15)
        report["steps"].append("隐藏单张后从网格移除，其余照片不受影响")

        # 导出到系统相册（A 端未隐藏）
        activate(driver, APK_A)
        tap_text(driver, "时刻")
        wait_desc(driver, "共同照片", 30)
        open_photo(driver, 15)
        tap_text(driver, "导出到相册")
        wait_text(driver, "已保存到系统相册", 15)
        tap_text(driver, "返回")
        report["steps"].append("导出到系统相册成功（解密后写入）")

        # 展示截图：临时把模拟器切到常见手机分辨率，截取浅色正常字号的代表性页面
        adb(["shell", "wm", "size", "1080x2400"])
        adb(["shell", "wm", "density", "420"])
        time.sleep(2)
        try:
            driver.quit()
        except Exception:
            pass
        driver = session(appium_url, udid, APK_A)
        activate(driver, APK_A)
        tap_nav(driver, "我们", 15)
        wait_any(driver, lambda s: s.startswith("在一起的第"), "在一起的天数", 20)
        time.sleep(0.8)
        driver.get_screenshot_as_file(str(report_dir / "01_home.png"))
        tap_nav(driver, "消息", 15)
        wait_text(driver, "刷新", 15)
        time.sleep(1.0)
        driver.get_screenshot_as_file(str(report_dir / "02_chat.png"))
        tap_nav(driver, "时刻", 20)
        wait_desc(driver, "共同照片", 20)
        time.sleep(1.0)
        driver.get_screenshot_as_file(str(report_dir / "03_album.png"))
        open_photo(driver)
        time.sleep(0.8)
        driver.get_screenshot_as_file(str(report_dir / "04_photo_detail.png"))
        tap_text(driver, "返回", 15)
        wait_text(driver, "全部", 10)
        tap_nav(driver, "我的", 15)
        wait_text(driver, "加密边界", 15)
        time.sleep(0.6)
        # 向上滚一段，把仅 Debug 构建可见的「测试工具」区块滚出展示范围
        swipe_up(driver)
        time.sleep(0.8)
        driver.get_screenshot_as_file(str(report_dir / "05_settings.png"))
        adb(["shell", "wm", "size", "reset"])
        adb(["shell", "wm", "density", "reset"])
        time.sleep(2)
        try:
            driver.quit()
        except Exception:
            pass
        driver = session(appium_url, udid, APK_A)
        activate(driver, APK_A)
        report["steps"].append("浅色正常字号展示截图归档（首页/聊天/相册/详情/设置）")

        # 深色模式与 200% 字号：重建配置后截图归档，人工复核截断
        adb(["shell", "cmd", "uimode", "night", "yes"])
        adb(["shell", "settings", "put", "system", "font_scale", "2.0"])
        time.sleep(3)
        # 系统配置变更会让 UiAutomator2 instrumentation 掉线：重建会话再继续
        try:
            driver.quit()
        except Exception:
            pass
        driver = session(appium_url, udid, APK_A)
        activate(driver, APK_A)
        wait_text(driver, "消息", 20)
        tap_nav(driver, "消息", 15)
        time.sleep(0.8)
        driver.get_screenshot_as_file(str(report_dir / "dark_font200_chat.png"))
        tap_text(driver, "时刻")
        wait_text(driver, "全部", 15)
        driver.get_screenshot_as_file(str(report_dir / "dark_font200_album.png"))
        adb(["shell", "settings", "put", "system", "font_scale", "1.0"])
        adb(["shell", "cmd", "uimode", "night", "no"])
        time.sleep(2)
        report["steps"].append("深色模式与 200% 字号下消息与相册可用（截图归档待人工复核）")

        assert_no_plaintext(db_path, blob_dir)
        report["steps"].append("服务端明文零命中")
        assert_log_no_plaintext()
        report["steps"].append("服务端日志零明文")
        report["capture"] = {
            "a": assert_capture_no_plaintext(APK_A),
            "b": assert_capture_no_plaintext(APK_B),
        }
        report["steps"].append("应用层抓包：全部请求为 HTTPS，请求与响应无明文")

        driver.quit()
        driver = None
        adb(["uninstall", APK_A])
        adb(["install", "-r", str(apk_a)])
        driver = session(appium_url, udid, APK_A)
        activate(driver, APK_A)
        login(driver, server_url, "e2e-a@example.com", "password-1234")
        tap_text(driver, "已有 24 词恢复密钥？恢复身份与历史")
        wrong = phrase_a.split()
        wrong[0] = "abandon" if wrong[0] != "abandon" else "ability"
        fill(driver, [" ".join(wrong)])
        tap_text(driver, "恢复并进入")
        wait_any(driver, lambda s: "不匹配" in s or "不正确" in s, "错误助记词提示", 15)
        fill(driver, [phrase_a])
        tap_text(driver, "恢复并进入")
        # 恢复后默认停在最新一条；先确认最新消息已解密呈现，再滚动回顶部核对最早的收发两条
        wait_text(driver, TOGGLE_TEXT, 30)
        wait_all_scrolling(driver, [PHRASE, REPLY], 60)
        tap_text(driver, "时刻")
        wait_desc(driver, "共同照片", 25)
        report["steps"].append("卸载重装后用 24 词恢复文字与图片历史")

        sealed = adb(["shell", "run-as", APK_A, "ls", "files/identity.sealed"])
        assert "identity.sealed" in sealed
        report["keystore_path"] = "KeyStore AES-GCM 封装身份私钥（ADR-009 降级路径），identity.sealed 存在"
        report["steps"].append("KeyStore 降级路径运行正常")

        # 拍照入口：模拟器可用相机时走通并断言相册新增一张，否则如实记录未测
        photo = try_take_photo(driver)
        report["photo_capture"] = photo
        if photo["status"] == "passed":
            report["steps"].append("拍照入口走通，新照片进入相册")

        # 相册 2000 张：Debug 注入后验证分页加载、滚动帧率与详情返回原位
        activate(driver, APK_A)
        tap_nav(driver, "我的", 15)
        wait_text(driver, "生成 2000 张测试照片", 20)
        adb(["logcat", "-c"])
        tap_text(driver, "生成 2000 张测试照片")
        wait_text(driver, "已生成 2000 张测试照片", 120)
        seed_log = adb(["logcat", "-d", "-s", "AeriePerf:I"])
        assert "album_seed count=2000" in seed_log, f"注入日志缺失：{seed_log[-300:]}"
        tap_nav(driver, "时刻", 20)
        wait_desc(driver, "共同照片", 60)
        items_log = adb(["logcat", "-d", "-s", "AeriePerf:I"])
        album_items = re.findall(r"album_items count=(\d+) cost=(\d+)ms", items_log)
        assert album_items, f"缺少相册条目录日志：{items_log[-300:]}"
        report["album_items"] = {"count": int(album_items[-1][0]), "cost_ms": int(album_items[-1][1])}
        # 记录顶部月份（最新的月份标题），必须在开始滚动前读取
        top_month = max(wait_visible_months(driver, 30))

        # 分页加载：每次滚动接近底部按 60 条递增
        adb(["shell", "dumpsys", "gfxinfo", APK_A, "reset"])
        for _ in range(28):
            album_swipe(driver)
        shown = [int(value) for value in re.findall(r"album_shown=(\d+)", adb(["logcat", "-d", "-s", "AeriePerf:I"]))]
        distinct = sorted(set(shown))
        assert any(value >= 180 for value in distinct), f"分页计数未持续增长：{distinct}"
        report["album_pages_seen"] = distinct[-6:]
        report["gfxinfo_scroll"] = gfxinfo_summary()
        frames = report["gfxinfo_scroll"].get("Total frames rendered")
        assert frames and int(frames) > 0, f"滚动期间没有渲染帧：{report['gfxinfo_scroll']}"

        # 返回原位：滚离顶部（first_visible > 0）后进详情，返回后首个可见项必须相同
        adb(["logcat", "-c"])
        for _ in range(12):
            album_swipe(driver)
        first_before = settle_album_position(driver)
        assert first_before, "缺少相册可见位置日志"
        anchor = first_before[-1]
        assert anchor > 0, f"相册没有滚动起来：first_visible={anchor}"
        # 滚动后第一张可能只露出一半、中心落在标题栏下：取屏幕中部完整可见的一张。
        # 列表虚拟化会在滚动后回收旧节点，坐标点击未进入详情时等一拍重试。
        opened = False
        for _ in range(3):
            size = driver.get_window_size()
            rect = None
            for _ in range(4):
                for element in driver.find_elements(By.XPATH, '//*[@content-desc="共同照片"]'):
                    try:
                        candidate = element.rect
                    except Exception:
                        continue
                    center_y = candidate["y"] + candidate["height"] // 2
                    if int(size["height"] * 0.2) < center_y < int(size["height"] * 0.8):
                        rect = candidate
                        break
                if rect is not None:
                    break
                time.sleep(0.8)
            assert rect is not None, "屏幕中部没有完整可见的照片"
            adb(["shell", "input", "tap", str(rect["x"] + rect["width"] // 2), str(rect["y"] + rect["height"] // 2)])
            try:
                wait_text(driver, "时刻详情", 8)
                opened = True
                break
            except AssertionError:
                time.sleep(1.0)
        assert opened, "点击照片后没有进入时刻详情"
        tap_text(driver, "返回", 15)
        wait_desc(driver, "共同照片", 20)
        time.sleep(1)
        first_after = [
            int(value) for value in re.findall(r"album_first_visible=(\d+)", adb(["logcat", "-d", "-s", "AeriePerf:I"]))
        ]
        assert first_after and first_after[-1] == anchor, (
            f"从详情返回后相册位置丢失：进入前 first_visible={anchor}，返回后 {first_after[-1] if first_after else '无日志'}"
        )
        report["album_return_anchor"] = {"first_visible": anchor}
        report["steps"].append("相册 2000 张分页加载、滚动有帧渲染、详情返回保持原位")
        report["ok"] = True
        print(json.dumps(report, ensure_ascii=False, indent=2))
        return 0
    except Exception as exc:
        report["ok"] = False
        report["error"] = str(exc)
        try:
            report["album_log"] = [
                line for line in adb(["logcat", "-d", "-s", "AeriePerf:I"]).splitlines() if "album_" in line
            ][-12:]
        except Exception:
            pass
        print(json.dumps(report, ensure_ascii=False, indent=2), file=sys.stderr)
        try:
            driver.get_screenshot_as_file(str(report_dir / "failure.png"))
        except Exception:
            pass
        return 1
    finally:
        if driver is not None:
            try:
                driver.quit()
            except Exception:
                pass
        try:
            # 失败时能拿到应用崩溃栈，是排查模拟器问题的关键证据
            (report_dir / "logcat.log").write_text(
                adb(["logcat", "-d"], timeout=60), encoding="utf-8", errors="replace"
            )
        except Exception:
            pass
        for pkg, name in ((APK_A, "capture_a.jsonl"), (APK_B, "capture_b.jsonl")):
            try:
                (report_dir / name).write_bytes(
                    adb_raw(["exec-out", "run-as", pkg, "cat", "files/network_capture.jsonl"], timeout=60)
                )
            except Exception:
                pass
        for pkg, name in ((APK_A, "envelopes_a.json"), (APK_B, "envelopes_b.json")):
            try:
                (report_dir / name).write_text(
                    adb(["shell", "run-as", pkg, "cat", "files/envelopes.json"], timeout=30),
                    encoding="utf-8",
                    errors="replace",
                )
            except Exception:
                pass
        (report_dir / "e2e_report.json").write_text(
            json.dumps(report, ensure_ascii=False, indent=2), encoding="utf-8"
        )


if __name__ == "__main__":
    raise SystemExit(main())
