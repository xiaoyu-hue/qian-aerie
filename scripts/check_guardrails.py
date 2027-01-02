# Copyright 2027 xiaoyu-hue
# SPDX-License-Identifier: Apache-2.0

"""CI 护栏：源码体量与禁止项检查。"""

from __future__ import annotations

import ast
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
MAX_FILE_LINES = 300
MAX_FUNC_LINES = 60

FORBIDDEN_MANIFEST = (
    'usesCleartextTraffic="true"',
    "addJavascriptInterface",
    "PACKAGE_USAGE_STATS",
    "REQUEST_INSTALL_PACKAGES",
)
TOKEN_PATTERN = re.compile(r"(?:gh[pousr]_[A-Za-z0-9]{20,}|github_pat_[A-Za-z0-9_]{20,})")
FORBIDDEN_NAME = "与" + "安"
SECRET_LITERAL_PATTERNS = (
    ("测试邮箱", re.compile(r"@example\.com")),
    ("测试口令", re.compile(r"password-1234")),
    ("私有密钥", re.compile(r"-----BEGIN [A-Z ]*PRIVATE KEY-----")),
)
HARDCODED_URL = re.compile(r"https?://[A-Za-z0-9.-]+\.[A-Za-z]{2,}")


def check_python(path: Path, errors: list[str]) -> None:
    lines = path.read_text(encoding="utf-8").splitlines()
    if len(lines) > MAX_FILE_LINES:
        errors.append(f"{path}: {len(lines)} 行，超过 {MAX_FILE_LINES}")
    tree = ast.parse("\n".join(lines), filename=str(path))
    for node in ast.walk(tree):
        if isinstance(node, (ast.FunctionDef, ast.AsyncFunctionDef)):
            end = getattr(node, "end_lineno", node.lineno)
            if end - node.lineno + 1 > MAX_FUNC_LINES:
                errors.append(f"{path}:{node.lineno} 函数 {node.name} 超过 {MAX_FUNC_LINES} 行")


def check_kotlin(path: Path, errors: list[str]) -> None:
    lines = path.read_text(encoding="utf-8").splitlines()
    if len(lines) > MAX_FILE_LINES:
        errors.append(f"{path}: {len(lines)} 行，超过 {MAX_FILE_LINES}")


def check_manifest(errors: list[str]) -> None:
    for manifest in (
        ROOT / "android/app/src/main/AndroidManifest.xml",
        ROOT / "android/app/src/debug/AndroidManifest.xml",
    ):
        if not manifest.exists():
            continue
        text = manifest.read_text(encoding="utf-8")
        for item in FORBIDDEN_MANIFEST:
            if item in text:
                errors.append(f"{manifest}: 出现禁止项 {item}")


def check_forbidden_name(errors: list[str]) -> None:
    """产品源码、界面与文档不得出现来源项目的中文名（README 的来源说明除外）。"""
    skip = {".git", "build", ".gradle"}
    suffixes = {".md", ".py", ".kt", ".kts", ".xml", ".yml", ".yaml", ".toml", ".json", ".txt"}
    for path in ROOT.rglob("*"):
        if not path.is_file() or any(part in skip for part in path.parts):
            continue
        if path.suffix not in suffixes or path.name == "README.md":
            continue
        try:
            if FORBIDDEN_NAME in path.read_text(encoding="utf-8"):
                errors.append(f"{path}: 出现来源项目名称（除 README 来源说明外禁止）")
        except UnicodeDecodeError:
            continue


def check_spdx(errors: list[str]) -> None:
    skip = {".git", "build", ".gradle"}
    for path in ROOT.rglob("*"):
        if not path.is_file() or any(part in skip for part in path.parts):
            continue
        if path.suffix not in {".py", ".kt", ".kts"}:
            continue
        try:
            head = path.read_text(encoding="utf-8")[:600]
        except UnicodeDecodeError:
            continue
        if "SPDX-License-Identifier:" not in head:
            errors.append(f"{path}: 缺少 SPDX 许可证头")


def check_tokens(errors: list[str]) -> None:
    skip = {".git", "build", ".gradle"}
    for path in ROOT.rglob("*"):
        if not path.is_file() or any(part in skip for part in path.parts):
            continue
        if path.suffix not in {".md", ".py", ".kt", ".kts", ".xml", ".yml", ".yaml", ".toml", ".example", ".ini"}:
            continue
        try:
            if TOKEN_PATTERN.search(path.read_text(encoding="utf-8")):
                errors.append(f"{path}: 疑似包含明文凭证")
        except UnicodeDecodeError:
            continue


def check_hardcoded() -> list[str]:
    """产品源码不得内置域名、测试账号、测试口令或真实签名口令。"""
    errors: list[str] = []
    targets = list((ROOT / "server/aerie").rglob("*.py"))
    targets += list((ROOT / "android/app/src/main/java").rglob("*.kt"))
    targets += list((ROOT / "android/app/src/debug").rglob("*.kt"))
    targets += [path for path in (ROOT / "scripts").rglob("*.py") if path.resolve() != Path(__file__).resolve()]
    for path in sorted(targets):
        text = path.read_text(encoding="utf-8")
        for label, pattern in SECRET_LITERAL_PATTERNS:
            if pattern.search(text):
                errors.append(f"{path}: 疑似内置{label}")
        found = HARDCODED_URL.search(text)
        if found:
            errors.append(f"{path}: 疑似内置固定域名 {found.group(0)}")
    # 测试代码允许 @example.com 与测试口令，但仍不得内置私钥
    for path in sorted((ROOT / "server/tests").rglob("*.py")):
        if SECRET_LITERAL_PATTERNS[2][1].search(path.read_text(encoding="utf-8")):
            errors.append(f"{path}: 疑似内置私钥")
    return errors


def check_compose(errors: list[str]) -> None:
    """compose 的代理信任网段必须默认 loopback，只能由环境变量显式放开。"""
    path = ROOT / "server/docker-compose.yml"
    if not path.exists():
        return
    for line in path.read_text(encoding="utf-8").splitlines():
        stripped = line.strip()
        if stripped.startswith("#"):
            continue
        if "--forwarded-allow-ips=" in stripped and "${AERIE_TRUSTED_PROXY_IPS:-127.0.0.1}" not in stripped:
            errors.append(f"{path}: forwarded-allow-ips 必须默认 127.0.0.1，仅允许 AERIE_TRUSTED_PROXY_IPS 显式放开")


UI_FORBIDDEN_DEPS = (
    "container.client", "container.prefs", "container.outbox", "container.store",
    "container.mediaStore", "container.albumStore", "container.anniversaryStore",
)


def check_layers(errors: list[str]) -> None:
    """页面层（feature/ 与 ui/）不得直连网络客户端、发件箱、偏好与各存储对象，须经用例或容器门面。"""
    base = ROOT / "android/app/src/main/java/app/aerie/qian"
    for folder in ("feature", "ui"):
        for path in sorted((base / folder).rglob("*.kt")):
            text = path.read_text(encoding="utf-8")
            for lineno, line in enumerate(text.splitlines(), 1):
                code = line.split("//", 1)[0]
                for dep in UI_FORBIDDEN_DEPS:
                    if re.search(re.escape(dep) + r"\b", code):
                        errors.append(f"{path}:{lineno}: 页面层不得直接访问 {dep}，请改走用例或容器门面")


def main() -> int:
    errors: list[str] = []
    for path in sorted((ROOT / "server/aerie").rglob("*.py")):
        check_python(path, errors)
    for path in sorted((ROOT / "server/tests").rglob("*.py")):
        check_python(path, errors)
    for path in sorted((ROOT / "android").rglob("*.kt")) + sorted((ROOT / "android").rglob("*.kts")):
        check_kotlin(path, errors)
    check_manifest(errors)
    check_compose(errors)
    check_layers(errors)
    check_forbidden_name(errors)
    check_spdx(errors)
    check_tokens(errors)
    errors.extend(check_hardcoded())
    if errors:
        print("护栏检查未通过：")
        for item in errors:
            print(" -", item)
        return 1
    print("护栏检查通过")
    return 0


if __name__ == "__main__":
    sys.exit(main())
