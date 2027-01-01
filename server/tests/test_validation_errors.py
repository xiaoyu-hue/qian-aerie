# Copyright 2027 xiaoyu-hue
# SPDX-License-Identifier: Apache-2.0

"""校验错误响应回归测试：深嵌套不 500、不回显原始输入。"""

from __future__ import annotations

import json
import os
import socket
import tempfile
import threading
import time
import unittest
import urllib.error
import urllib.request
from pathlib import Path

import uvicorn

from aerie.main import create_app
from tests.envpatch import apply_env, restore_env


def _free_port() -> int:
    with socket.socket() as sock:
        sock.bind(("127.0.0.1", 0))
        return sock.getsockname()[1]


class ValidationErrorResponseTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls) -> None:
        cls.tmp = tempfile.TemporaryDirectory()
        base = Path(cls.tmp.name)
        cls._env = apply_env(
            {
                "AERIE_DB": str(base / "aerie.db"),
                "AERIE_BLOB_DIR": str(base / "blob"),
                "AERIE_LOG_DIR": str(base / "logs"),
                "AERIE_RATE_LIMIT_ENABLED": "0",
            }
        )
        cls.port = _free_port()
        cls.server = uvicorn.Server(
            uvicorn.Config(create_app(), host="127.0.0.1", port=cls.port, log_level="error")
        )
        cls.thread = threading.Thread(target=cls.server.run, daemon=True)
        cls.thread.start()
        deadline = time.time() + 15
        while time.time() < deadline:
            try:
                urllib.request.urlopen(f"http://127.0.0.1:{cls.port}/v1/health", timeout=1)
                break
            except Exception:
                time.sleep(0.2)

    @classmethod
    def tearDownClass(cls) -> None:
        cls.server.should_exit = True
        cls.thread.join(timeout=5)
        cls.tmp.cleanup()
        restore_env(cls._env)

    def _post_raw(self, body: bytes, path: str = "/v1/auth/login") -> tuple[int, str]:
        req = urllib.request.Request(
            f"http://127.0.0.1:{self.port}{path}",
            data=body,
            headers={"Content-Type": "application/json"},
            method="POST",
        )
        try:
            with urllib.request.urlopen(req, timeout=30) as resp:
                return resp.status, resp.read().decode("utf-8")
        except urllib.error.HTTPError as e:
            return e.code, e.read().decode("utf-8")

    def _register(self) -> str:
        req = urllib.request.Request(
            f"http://127.0.0.1:{self.port}/v1/auth/register",
            data=json.dumps({"email": f"ve-{os.urandom(3).hex()}@t.local",
                             "password": "Ve#2027!ok", "device_id": os.urandom(8).hex()}).encode(),
            headers={"Content-Type": "application/json"}, method="POST")
        with urllib.request.urlopen(req, timeout=15) as resp:
            return json.loads(resp.read().decode())["token"]

    def test_deep_nesting_authenticated_returns_422_not_500(self) -> None:
        # 深嵌套 JSON 带认证打业务端点：修复前 RequestValidationError 渲染时
        # jsonable_encoder 递归溢出 -> 500；修复后统一 422 且不回显 input
        deep = ('{"a":' * 2000) + "1" + ("}" * 2000)
        req = urllib.request.Request(
            f"http://127.0.0.1:{self.port}/v1/envelopes", data=deep.encode(),
            headers={"Content-Type": "application/json", "Authorization": f"Bearer {self._register()}"},
            method="POST")
        try:
            with urllib.request.urlopen(req, timeout=30) as resp:
                status, body = resp.status, resp.read().decode("utf-8")
        except urllib.error.HTTPError as e:
            status, body = e.code, e.read().decode("utf-8")
        # 400/422 均可：关键是不得 500、不得回显原始输入
        self.assertIn(status, (400, 422), body[:200])
        self.assertNotIn('{"a":{"a":', body)

    def test_error_response_is_fixed_shape_and_does_not_echo_input(self) -> None:
        status, body = self._post_raw(b'{"email": "' + b"x" * 20000 + b'"}')
        self.assertEqual(status, 422)
        parsed = json.loads(body)
        self.assertEqual(parsed["code"], "invalid_request")
        self.assertNotIn("detail", parsed)
        self.assertNotIn("xxxxxx", body)  # 原始输入未回显

    def test_normal_validation_failure_keeps_working(self) -> None:
        # 合法 JSON 但缺必填字段：仍是 422 与统一错误格式
        status, body = self._post_raw(b'{"unrelated": 1}')
        self.assertEqual(status, 422)
        self.assertEqual(json.loads(body)["code"], "invalid_request")


if __name__ == "__main__":
    unittest.main()
