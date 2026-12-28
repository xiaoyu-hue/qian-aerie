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
TOKEN_PATTERN = re.compile(r"gh[pousr]_[A-Za-z0-9]{20,}")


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
    manifest = ROOT / "android/app/src/main/AndroidManifest.xml"
    if not manifest.exists():
        return
    text = manifest.read_text(encoding="utf-8")
    for item in FORBIDDEN_MANIFEST:
        if item in text:
            errors.append(f"{manifest}: 出现禁止项 {item}")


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


def main() -> int:
    errors: list[str] = []
    for path in sorted((ROOT / "server/aerie").rglob("*.py")):
        check_python(path, errors)
    for path in sorted((ROOT / "android").rglob("*.kt")) + sorted((ROOT / "android").rglob("*.kts")):
        check_kotlin(path, errors)
    check_manifest(errors)
    check_tokens(errors)
    if errors:
        print("护栏检查未通过：")
        for item in errors:
            print(" -", item)
        return 1
    print("护栏检查通过")
    return 0


if __name__ == "__main__":
    sys.exit(main())
