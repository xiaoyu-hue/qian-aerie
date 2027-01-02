# Copyright 2027 xiaoyu-hue
# SPDX-License-Identifier: Apache-2.0

"""按账号限流回归：刷新令牌后不得重置同一账号的限流额度。"""

from __future__ import annotations

import base64
import secrets
import socket
import sqlite3
import tempfile
import threading
import time
import unittest
import urllib.error
import urllib.request
from pathlib import Path

import uvicorn

from aerie.main import create_app
from aerie.infrastructure.security import sha256_hex
from tests.envpatch import apply_env, restore_env
from tests.test_pair_rules import Client, b64
from tests.x25519 import public_from_private


def free_port() -> int:
    with socket.socket() as sock:
        sock.bind(("127.0.0.1", 0))
        return sock.getsockname()[1]


class AccountRateLimitTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls) -> None:
        cls.tmp = tempfile.TemporaryDirectory()
        base = Path(cls.tmp.name)
        cls.db_path = base / "aerie.db"
        cls._env = apply_env(
            {
                "AERIE_DB": str(cls.db_path),
                "AERIE_BLOB_DIR": str(base / "blob"),
                "AERIE_LOG_DIR": str(base / "logs"),
                "AERIE_RATE_LIMIT_ENABLED": "1",
            }
        )
        port = free_port()
        cls.server = uvicorn.Server(
            uvicorn.Config(create_app(), host="127.0.0.1", port=port, log_level="error")
        )
        cls.thread = threading.Thread(target=cls.server.run, daemon=True)
        cls.thread.start()
        cls.base = f"http://127.0.0.1:{port}"
        for _ in range(50):
            try:
                urllib.request.urlopen(f"{cls.base}/v1/health", timeout=1)
                return
            except urllib.error.URLError:
                time.sleep(0.1)
        raise RuntimeError("服务未就绪")

    @classmethod
    def tearDownClass(cls) -> None:
        cls.server.should_exit = True
        cls.thread.join(timeout=5)
        cls.tmp.cleanup()
        restore_env(cls._env)

    def aad_of(self, client: Client, pair_id: str) -> str:
        conn = sqlite3.connect(self.db_path)
        try:
            row = conn.execute(
                "SELECT account_id FROM sessions WHERE token_hash=?", (sha256_hex(client.token),)
            ).fetchone()
        finally:
            conn.close()
        return f"v1|{pair_id}|{row[0]}|presence|current"

    def test_refresh_token_does_not_reset_account_bucket(self) -> None:
        tag = secrets.token_hex(3)
        a, b = Client(self.base), Client(self.base)
        a.register(f"rl-a-{tag}@example.com", "dev-rla")
        b.register(f"rl-b-{tag}@example.com", "dev-rlb")
        a_pub = b64(public_from_private(secrets.token_bytes(32)))
        b_pub = b64(public_from_private(secrets.token_bytes(32)))
        _, body = a.call("POST", "/v1/pair/code", {"device_id": "dev-rla", "public_key": a_pub})
        code = body["code"]
        b.call("POST", "/v1/pair/join", {"code": code, "device_id": "dev-rlb", "public_key": b_pub})
        a.call("POST", "/v1/pair/confirm", {"confirmed": True})
        _, body = b.call("POST", "/v1/pair/confirm", {"confirmed": True})
        self.assertEqual(body["status"], "active")
        pair_id = body["pair_id"]

        payload = {"ciphertext": b64(secrets.token_bytes(64)), "aad": self.aad_of(a, pair_id)}
        codes = [a.call("PUT", "/v1/presence", payload)[0] for _ in range(31)]
        self.assertEqual(codes[:30], [200] * 30)
        self.assertEqual(codes[30], 429)

        status, refreshed = a.call("POST", "/v1/auth/refresh", {"device_id": "dev-rla"})
        self.assertEqual(status, 200)
        a.token = refreshed["token"]
        # 刷新令牌取得新会话，但同一账号仍应落在原限流桶内
        self.assertEqual(a.call("PUT", "/v1/presence", payload)[0], 429)
        # 重新登录也不应重置额度
        status, logged = a.call(
            "POST", "/v1/auth/login",
            {"email": f"rl-a-{tag}@example.com", "password": "password-1234", "device_id": "dev-rla2"},
        )
        self.assertEqual(status, 200)
        a.token = logged["token"]
        self.assertEqual(a.call("PUT", "/v1/presence", payload)[0], 429)


if __name__ == "__main__":
    unittest.main()
