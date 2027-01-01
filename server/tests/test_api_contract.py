# Copyright 2027 xiaoyu-hue
# SPDX-License-Identifier: Apache-2.0

"""统一错误格式、会话刷新与账号状态的接口契约测试。"""

from __future__ import annotations

import json
import socket
import sqlite3
import tempfile
import threading
import unittest
import urllib.error
import urllib.request
from pathlib import Path

import uvicorn

from aerie.config import Settings
from aerie.main import create_app


def free_port() -> int:
    with socket.socket() as sock:
        sock.bind(("127.0.0.1", 0))
        return sock.getsockname()[1]


class Response:
    def __init__(self, status: int, headers: dict[str, str], body: bytes) -> None:
        self.status_code = status
        self.headers = headers
        self._body = body

    def json(self):
        return json.loads(self._body.decode("utf-8")) if self._body else None

    @property
    def text(self) -> str:
        return self._body.decode("utf-8", "replace")


class ApiContractTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls) -> None:
        cls.tmp = tempfile.TemporaryDirectory()
        base = Path(cls.tmp.name)
        cls.db_path = base / "aerie.db"
        settings = Settings(
            db_path=cls.db_path,
            blob_dir=base / "blob",
            log_dir=base / "logs",
            endpoint="",
            rate_limit_enabled=False,
        )
        port = free_port()
        cls.server = uvicorn.Server(
            uvicorn.Config(create_app(settings), host="127.0.0.1", port=port, log_level="error")
        )
        cls.thread = threading.Thread(target=cls.server.run, daemon=True)
        cls.thread.start()
        cls.base = f"http://127.0.0.1:{port}"
        for _ in range(50):
            try:
                with urllib.request.urlopen(f"{cls.base}/v1/health", timeout=1):
                    return
            except urllib.error.URLError:
                threading.Event().wait(0.1)
        raise RuntimeError("服务未就绪")

    @classmethod
    def tearDownClass(cls) -> None:
        cls.server.should_exit = True
        cls.thread.join(timeout=5)
        cls.tmp.cleanup()

    def call(
        self,
        method: str,
        path: str,
        body: dict | None = None,
        token: str | None = None,
    ) -> Response:
        data = json.dumps(body).encode("utf-8") if body is not None else None
        headers = {"Content-Type": "application/json"}
        if token:
            headers["Authorization"] = f"Bearer {token}"
        req = urllib.request.Request(self.base + path, data=data, headers=headers, method=method)
        try:
            with urllib.request.urlopen(req, timeout=3) as resp:
                return Response(resp.status, dict(resp.headers.items()), resp.read())
        except urllib.error.HTTPError as err:
            return Response(err.code, dict(err.headers.items()), err.read())

    def _register(self, email: str = "api@t.local") -> str:
        resp = self.call(
            "POST",
            "/v1/auth/register",
            {"email": email, "password": "Pw#2027!api", "device_id": "apidev01"},
        )
        self.assertEqual(resp.status_code, 200, resp.text)
        return resp.json()["token"]

    def _assert_error_shape(self, resp: Response, status: int, code: str) -> None:
        self.assertEqual(resp.status_code, status, resp.text)
        body = resp.json()
        self.assertEqual(set(body.keys()), {"code", "message"}, body)
        self.assertEqual(body["code"], code)
        self.assertTrue(body["message"])

    def test_unauthorized_uses_code_message_shape(self) -> None:
        resp = self.call("GET", "/v1/pair/state")
        self._assert_error_shape(resp, 401, "unauthorized")

    def test_unknown_route_uses_code_message_shape(self) -> None:
        resp = self.call("GET", "/v1/does-not-exist")
        self._assert_error_shape(resp, 404, "not_found")

    def test_method_not_allowed_uses_code_message_shape(self) -> None:
        resp = self.call("DELETE", "/v1/health")
        self._assert_error_shape(resp, 405, "method_not_allowed")
        self.assertIn("allow", {k.lower() for k in resp.headers})

    def test_refresh_rotates_token_and_revokes_old(self) -> None:
        token = self._register()
        resp = self.call("POST", "/v1/auth/refresh", {"device_id": "apidev01"}, token=token)
        self.assertEqual(resp.status_code, 200, resp.text)
        fresh = resp.json()["token"]
        self.assertNotEqual(fresh, token)
        old_state = self.call("GET", "/v1/pair/state", token=token)
        self._assert_error_shape(old_state, 401, "unauthorized")
        new_state = self.call("GET", "/v1/pair/state", token=fresh)
        self.assertEqual(new_state.status_code, 200, new_state.text)

    def test_disabled_account_cannot_login(self) -> None:
        self._register("disabled@t.local")
        conn = sqlite3.connect(self.db_path, timeout=5)
        try:
            conn.execute(
                "UPDATE accounts SET status='disabled' WHERE email=?", ("disabled@t.local",)
            )
            conn.commit()
        finally:
            conn.close()
        resp = self.call(
            "POST",
            "/v1/auth/login",
            {"email": "disabled@t.local", "password": "Pw#2027!api", "device_id": "apidev01"},
        )
        self._assert_error_shape(resp, 403, "account_disabled")

    def test_login_unknown_email_and_wrong_password_share_shape(self) -> None:
        self._register("known@t.local")
        for email in ("known@t.local", "nobody@t.local"):
            resp = self.call(
                "POST",
                "/v1/auth/login",
                {"email": email, "password": "wrong-password-1", "device_id": "apidev01"},
            )
            self._assert_error_shape(resp, 401, "invalid_credentials")


if __name__ == "__main__":
    unittest.main()
