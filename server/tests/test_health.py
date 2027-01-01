# Copyright 2027 xiaoyu-hue
# SPDX-License-Identifier: Apache-2.0

"""健康检查与配置加载（零额外依赖，直接起真实 HTTP 服务）。"""

from __future__ import annotations

import json
import os
import socket
import tempfile
import threading
import unittest
import urllib.error
import urllib.request
from pathlib import Path

import uvicorn

from aerie.config import load_settings
from aerie.main import create_app
from tests.envpatch import patched_env


def _free_port() -> int:
    with socket.socket() as sock:
        sock.bind(("127.0.0.1", 0))
        return sock.getsockname()[1]


class HealthTest(unittest.TestCase):
    def test_settings_load_without_admin_password(self) -> None:
        old = os.environ.pop("AERIE_ADMIN_PASSWORD", None)
        try:
            settings = load_settings()
            self.assertTrue(str(settings.db_path).endswith(".db"))
        finally:
            if old is not None:
                os.environ["AERIE_ADMIN_PASSWORD"] = old

    def test_health_endpoints(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            base = Path(tmp)
            env = {
                "AERIE_DB": str(base / "aerie.db"),
                "AERIE_BLOB_DIR": str(base / "blob"),
                "AERIE_LOG_DIR": str(base / "logs"),
                "AERIE_RATE_LIMIT_ENABLED": "0",
            }
            with patched_env(env):
                app = create_app()
                port = _free_port()
                config = uvicorn.Config(app, host="127.0.0.1", port=port, log_level="error")
                server = uvicorn.Server(config)
                thread = threading.Thread(target=server.run, daemon=True)
                thread.start()
                try:
                    for _ in range(50):
                        try:
                            with urllib.request.urlopen(
                                f"http://127.0.0.1:{port}/v1/health", timeout=1
                            ) as resp:
                                body = json.load(resp)
                                self.assertEqual(body, {"ok": True})
                            break
                        except (urllib.error.URLError, ConnectionError):
                            threading.Event().wait(0.1)
                    else:
                        self.fail("服务在 5 秒内未就绪")

                    with self.assertRaises(urllib.error.HTTPError) as ctx:
                        urllib.request.urlopen(
                            f"http://127.0.0.1:{port}/admin/health", timeout=2
                        )
                    self.assertEqual(ctx.exception.code, 404)
                finally:
                    server.should_exit = True
                    thread.join(timeout=5)


if __name__ == "__main__":
    unittest.main()
