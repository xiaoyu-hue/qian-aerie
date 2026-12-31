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
EMOJI_SET = set("🌿🏡☕🌙🕊🍃🫖✨🌾🪴")
APK_A = "app.aerie.qian"
APK_B = "app.aerie.qian.b"


def adb(args: list[str], timeout: int = 120) -> str:
    return subprocess.run(
        ["adb"] + args, check=True, capture_output=True, text=True, timeout=timeout
    ).stdout.strip()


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


def tap_text(driver, text: str, timeout: int = 25) -> None:
    wait_text(driver, text, timeout)
    driver.find_element(By.XPATH, f'//*[@text="{text}"]').click()


def long_press_text(driver, text: str, timeout: int = 25) -> None:
    wait_text(driver, text, timeout)
    el = driver.find_element(By.XPATH, f'//*[@text="{text}"]')
    driver.execute_script("mobile: longClickGesture", {"elementId": el.id})


def send_photo(driver) -> None:
    tap_text(driver, "图片")
    label = wait_any(driver, lambda s: "aerie_test" in s or "test.jpg" in s, "测试图片条目", 20)
    tap_text(driver, label)
    wait_desc(driver, "共享照片", 30)


def edits(driver, count: int, timeout: int = 20) -> list:
    return WebDriverWait(driver, timeout).until(
        lambda d: (els := d.find_elements(By.CLASS_NAME, "android.widget.EditText"))
        and len(els) >= count
        and els
    )


def type_into(driver, field, value: str) -> None:
    field.click()
    adb(["shell", "am", "broadcast", "-a", "ADB_CLEAR_TEXT"])
    encoded = base64.b64encode(value.encode("utf-8")).decode("ascii")
    adb(["shell", "am", "broadcast", "-a", "ADB_INPUT_B64", "--es", "msg", encoded])
    time.sleep(0.2)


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
            assert REPLY.encode("utf-8") not in blob, f"表 {table} 中出现明文"
            assert RECALL_PHRASE.encode("utf-8") not in blob, f"表 {table} 中出现明文"
    finally:
        conn.close()
    if blob_dir.exists():
        for path in blob_dir.rglob("*"):
            if path.is_file():
                raw = path.read_bytes()
                assert b"\xff\xd8\xff" not in raw, "服务端出现未加密 JPEG 图片"
                assert PHRASE.encode("utf-8") not in raw
                assert REPLY.encode("utf-8") not in raw
                assert RECALL_PHRASE.encode("utf-8") not in raw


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
        driver.find_element(By.XPATH, '//*[@content-desc="共同照片"]').click()
        wait_text(driver, "时刻详情", 20)
        tap_text(driver, "返回")
        wait_text(driver, "时刻", 20)
        report["steps"].append("相册网格与详情进出正常")

        assert_no_plaintext(db_path, blob_dir)
        report["steps"].append("服务端明文零命中")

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
        wait_text(driver, PHRASE, 30)
        wait_text(driver, REPLY, 30)
        tap_text(driver, "时刻")
        wait_desc(driver, "共同照片", 25)
        report["steps"].append("卸载重装后用 24 词恢复文字与图片历史")

        sealed = adb(["shell", "run-as", APK_A, "ls", "files/identity.sealed"])
        assert "identity.sealed" in sealed
        report["keystore_path"] = "KeyStore AES-GCM 封装身份私钥（ADR-009 降级路径），identity.sealed 存在"
        report["steps"].append("KeyStore 降级路径运行正常")
        report["ok"] = True
        print(json.dumps(report, ensure_ascii=False, indent=2))
        return 0
    except Exception as exc:
        report["ok"] = False
        report["error"] = str(exc)
        print(json.dumps(report, ensure_ascii=False, indent=2), file=sys.stderr)
        return 1
    finally:
        if driver is not None:
            try:
                driver.quit()
            except Exception:
                pass
        (report_dir / "e2e_report.json").write_text(
            json.dumps(report, ensure_ascii=False, indent=2), encoding="utf-8"
        )


if __name__ == "__main__":
    raise SystemExit(main())
