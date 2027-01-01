# Copyright 2027 xiaoyu-hue
# SPDX-License-Identifier: Apache-2.0

"""统一错误格式、会话刷新与账号状态的接口契约测试。"""

from __future__ import annotations

import sqlite3
import tempfile
import unittest
from pathlib import Path

from fastapi.testclient import TestClient

from aerie.config import Settings
from aerie.main import create_app


class ApiContractTests(unittest.TestCase):
    def setUp(self) -> None:
        self.tmp = tempfile.TemporaryDirectory()
        base = Path(self.tmp.name)
        settings = Settings(
            db_path=base / "aerie.db",
            blob_dir=base / "blob",
            log_dir=base / "logs",
            endpoint="",
            rate_limit_enabled=False,
        )
        self.client = TestClient(create_app(settings))
        self.client.__enter__()

    def tearDown(self) -> None:
        self.client.__exit__(None, None, None)
        self.tmp.cleanup()

    def _register(self, email: str = "api@t.local") -> str:
        resp = self.client.post(
            "/v1/auth/register",
            json={"email": email, "password": "Pw#2027!api", "device_id": "apidev01"},
        )
        self.assertEqual(resp.status_code, 200, resp.text)
        return resp.json()["token"]

    def _assert_error_shape(self, resp, status: int, code: str) -> None:
        self.assertEqual(resp.status_code, status, resp.text)
        body = resp.json()
        self.assertEqual(set(body.keys()), {"code", "message"}, body)
        self.assertEqual(body["code"], code)
        self.assertTrue(body["message"])

    def test_unauthorized_uses_code_message_shape(self) -> None:
        resp = self.client.get("/v1/pair/state")
        self._assert_error_shape(resp, 401, "unauthorized")

    def test_unknown_route_uses_code_message_shape(self) -> None:
        resp = self.client.get("/v1/does-not-exist")
        self._assert_error_shape(resp, 404, "not_found")

    def test_method_not_allowed_uses_code_message_shape(self) -> None:
        resp = self.client.delete("/v1/health")
        self._assert_error_shape(resp, 405, "method_not_allowed")
        self.assertIn("allow", {k.lower() for k in resp.headers.keys()})

    def test_refresh_rotates_token_and_revokes_old(self) -> None:
        token = self._register()
        headers = {"Authorization": f"Bearer {token}"}
        resp = self.client.post(
            "/v1/auth/refresh", json={"device_id": "apidev01"}, headers=headers
        )
        self.assertEqual(resp.status_code, 200, resp.text)
        fresh = resp.json()["token"]
        self.assertNotEqual(fresh, token)
        old_state = self.client.get("/v1/pair/state", headers=headers)
        self._assert_error_shape(old_state, 401, "unauthorized")
        new_state = self.client.get(
            "/v1/pair/state", headers={"Authorization": f"Bearer {fresh}"}
        )
        self.assertEqual(new_state.status_code, 200, new_state.text)

    def test_disabled_account_cannot_login(self) -> None:
        self._register("disabled@t.local")
        conn = sqlite3.connect(self.tmp.name + "/aerie.db")
        try:
            conn.execute("UPDATE accounts SET status='disabled' WHERE email=?", ("disabled@t.local",))
            conn.commit()
        finally:
            conn.close()
        resp = self.client.post(
            "/v1/auth/login",
            json={"email": "disabled@t.local", "password": "Pw#2027!api", "device_id": "apidev01"},
        )
        self._assert_error_shape(resp, 403, "account_disabled")

    def test_login_unknown_email_and_wrong_password_share_shape(self) -> None:
        self._register("known@t.local")
        for email in ("known@t.local", "nobody@t.local"):
            resp = self.client.post(
                "/v1/auth/login",
                json={"email": email, "password": "wrong-password-1", "device_id": "apidev01"},
            )
            self._assert_error_shape(resp, 401, "invalid_credentials")


if __name__ == "__main__":
    unittest.main()
