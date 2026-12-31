#!/usr/bin/env bash
# 在 android-emulator-runner 启动的模拟器内执行；由单个 bash 进程承接全部变量
set -euo pipefail

echo "=== E2E: 启动 HTTPS 后端 ==="
export AERIE_ADMIN_PASSWORD="test-password-at-least-16-chars"
export AERIE_DB="$RUNNER_TEMP/e2e-data/aerie.db"
export AERIE_BLOB_DIR="$RUNNER_TEMP/e2e-data/blob"
export AERIE_LOG_DIR="$RUNNER_TEMP/e2e-data/logs"
mkdir -p "$AERIE_BLOB_DIR" "$AERIE_LOG_DIR"

PYTHONPATH=server python -m uvicorn aerie.main:app \
  --host 0.0.0.0 --port 8443 \
  --ssl-certfile "$RUNNER_TEMP/e2e-certs/server.crt" \
  --ssl-keyfile "$RUNNER_TEMP/e2e-certs/server.key" \
  > "$RUNNER_TEMP/e2e-data/server.log" 2>&1 &
for i in $(seq 1 40); do
  if curl -fsS --max-time 5 --cacert "$RUNNER_TEMP/e2e-certs/ca.crt" https://127.0.0.1:8443/v1/health; then
    break
  fi
  sleep 1
done

echo "=== E2E: 准备测试图片 ==="
python - <<'PY'
from pathlib import Path
from PIL import Image, ImageDraw
out = Path(__import__("os").environ["RUNNER_TEMP"]) / "e2e-data" / "aerie_test.jpg"
im = Image.new("RGB", (640, 480), (250, 225, 215))
ImageDraw.Draw(im).rectangle((100, 100, 540, 380), fill=(196, 118, 104))
im.save(out, quality=85)
PY
adb push "$RUNNER_TEMP/e2e-data/aerie_test.jpg" /sdcard/Pictures/aerie_test.jpg
adb shell content insert --uri content://media/external/images/media \
  --bind _data:s:/sdcard/Pictures/aerie_test.jpg --bind mime_type:s:image/jpeg || true

echo "=== E2E: 安装中文输入法 ==="
adb install -r "$RUNNER_TEMP/ADBKeyboard.apk"
IME="com.android.adbkeyboard/.AdbIME"
for i in $(seq 1 30); do
  if adb shell ime list -a -s | grep -q "adbkeyboard"; then
    break
  fi
  sleep 1
done
echo "可用输入法：$(adb shell ime list -a -s | tr '\n' ' ')"
adb shell ime enable "$IME"
adb shell ime set "$IME"
DEFAULT_IME="$(adb shell settings get secure default_input_method)"
echo "默认输入法：$DEFAULT_IME"
case "$DEFAULT_IME" in
  *adbkeyboard*) ;;
  *) echo "中文输入法未生效" >&2; exit 1 ;;
esac

echo "=== E2E: 启动 Appium ==="
appium --base-path / > "$RUNNER_TEMP/e2e-data/appium.log" 2>&1 &
for i in $(seq 1 30); do
  if curl -fsS --max-time 5 http://127.0.0.1:4723/status; then
    break
  fi
  sleep 1
done

echo "=== E2E: 运行双实例验收脚本 ==="
APK_A="$RUNNER_TEMP/app-a.apk" \
APK_B="$RUNNER_TEMP/app-b.apk" \
DB_PATH="$AERIE_DB" \
BLOB_DIR="$AERIE_BLOB_DIR" \
REPORT_DIR="$GITHUB_WORKSPACE/artifacts/e2e" \
timeout 600 python scripts/e2e/run_e2e.py
