# Copyright 2027 xiaoyu-hue and Aerie contributors
# SPDX-License-Identifier: Apache-2.0

"""健康检查与启动校验（零额外依赖，直接起真实 HTTP 服务）。"""

from __future__ import annotations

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


def _free_port() -> int:
    with socket.socket() as sock:
        sock.bind(("127.0.0.1", 0))
        return sock.getsockname()[1]


class HealthTest(unittest.TestCase):
    def test_missing_password_fails_startup(self) -> None:
        old = os.environ.pop("AERIE_ADMIN_PASSWORD", None)
        try:
            with self.assertRaises(ValueError):
                load_settings()
        finally:
            if old is not None:
                os.environ["AERIE_ADMIN_PASSWORD"] = old

    def test_health_endpoints(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            base = Path(tmp)
            os.environ.update(
                {
                    "AERIE_ADMIN_PASSWORD": "test-password-at-least-16-chars",
                    "AERIE_DB": str(base / "aerie.db"),
                    "AERIE_BLOB_DIR": str(base / "blob"),
                    "AERIE_LOG_DIR": str(base / "logs"),
                }
            )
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
                            import json

                            body = json.load(resp)
                            self.assertTrue(body["ok"])
                            self.assertGreaterEqual(body["schema_migrations"], 2)
                        break
                    except (urllib.error.URLError, ConnectionError):
                        threading.Event().wait(0.1)
                else:
                    self.fail("服务在 5 秒内未就绪")

                with urllib.request.urlopen(
                    f"http://127.0.0.1:{port}/admin/health", timeout=2
                ) as resp:
                    import json

                    self.assertEqual(json.load(resp)["scope"], "admin")
            finally:
                server.should_exit = True
                thread.join(timeout=5)


if __name__ == "__main__":
    unittest.main()
