# Copyright 2027 xiaoyu-hue
# SPDX-License-Identifier: Apache-2.0

"""配对状态机修复的回归测试：重复加入、幂等确认、已配对保护与请求上限。"""

from __future__ import annotations

import json
import os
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
from tests.envpatch import apply_env, restore_env
from tests.test_pair_rules import Client, b64, envelope_payload, free_port
from tests.x25519 import public_from_private


class PairStateTest(unittest.TestCase):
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
                "AERIE_RATE_LIMIT_ENABLED": "0",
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

    def setUp(self) -> None:
        self.sql("DELETE FROM recovery_backups")
        self.sql("DELETE FROM envelopes")
        self.sql("DELETE FROM pairs")
        self.sql("DELETE FROM pair_codes")
        self.sql("DELETE FROM device_keys")
        self.sql("DELETE FROM sessions")
        self.sql("DELETE FROM accounts")
        self.tag = secrets.token_hex(3)

    def sql(self, statement: str, params: tuple = ()) -> list[sqlite3.Row]:
        conn = sqlite3.connect(self.db_path)
        conn.row_factory = sqlite3.Row
        try:
            rows = conn.execute(statement, params).fetchall()
            conn.commit()
            return rows
        finally:
            conn.close()

    def accounts(self) -> tuple[Client, Client]:
        a, b = Client(self.base), Client(self.base)
        a.register(f"state-a-{self.tag}@example.com", "dev-a")
        b.register(f"state-b-{self.tag}@example.com", "dev-b")
        return a, b

    def keys(self) -> tuple[bytes, bytes, bytes, bytes]:
        a_priv, b_priv = secrets.token_bytes(32), secrets.token_bytes(32)
        return a_priv, b_priv, public_from_private(a_priv), public_from_private(b_priv)

    def create_code(self, a: Client, a_pub: bytes) -> str:
        status, body = a.call(
            "POST", "/v1/pair/code", {"device_id": "dev-a", "public_key": b64(a_pub)}
        )
        self.assertEqual(status, 200, body)
        return body["code"]

    def join(self, b: Client, code: str, b_pub: bytes) -> tuple[int, dict]:
        return b.call(
            "POST", "/v1/pair/join",
            {"code": code, "device_id": "dev-b", "public_key": b64(b_pub)},
        )

    def _account(self, label: str) -> Client:
        client = Client(self.base)
        client.register(f"rules-{label}-{self.tag}@example.com", f"dev-{label}")
        return client

    def test_account_cannot_join_two_codes(self) -> None:
        a, b, c = self._account("a1"), self._account("b1"), self._account("c1")
        _, _, a_pub, b_pub = self.keys()
        c_pub = public_from_private(secrets.token_bytes(32))
        code_c = self.create_code(c, c_pub)
        self.assertEqual(self.join(a, code_c, a_pub)[0], 200)
        code_b = self.create_code(b, b_pub)
        status, body = self.join(a, code_b, a_pub)
        self.assertEqual((status, body.get("code")), (409, "pending_exists"))
        self.assertEqual(
            self.sql(
                "SELECT COUNT(*) FROM pair_codes WHERE applicant_id="
                "(SELECT id FROM accounts WHERE email=?)",
                (f"rules-a1-{self.tag}@example.com",),
            )[0][0],
            1,
        )

    def test_waiting_applicant_cannot_create_new_code(self) -> None:
        a, c = self._account("a2"), self._account("c2")
        _, _, a_pub, _ = self.keys()
        c_pub = public_from_private(secrets.token_bytes(32))
        self.assertEqual(self.join(a, self.create_code(c, c_pub), a_pub)[0], 200)
        status, body = a.call(
            "POST", "/v1/pair/code", {"device_id": "dev-a2", "public_key": b64(a_pub)}
        )
        self.assertEqual((status, body.get("code")), (409, "pending_exists"))

    def test_confirm_retry_is_idempotent_after_pair_created(self) -> None:
        a, b = self.accounts()
        _, _, a_pub, b_pub = self.keys()
        code = self.create_code(a, a_pub)
        self.assertEqual(self.join(b, code, b_pub)[0], 200)
        first = a.call("POST", "/v1/pair/confirm", {"confirmed": True})
        self.assertEqual((first[0], first[1].get("status")), (200, "waiting_peer"))
        second = b.call("POST", "/v1/pair/confirm", {"confirmed": True})
        self.assertEqual((second[0], second[1].get("status")), (200, "active"))
        pair_id = second[1]["pair_id"]
        retry = a.call("POST", "/v1/pair/confirm", {"confirmed": True})
        self.assertEqual((retry[0], retry[1].get("status")), (200, "active"))
        self.assertEqual(retry[1]["pair_id"], pair_id)
        state = a.call("GET", "/v1/pair/state")
        self.assertEqual((state[1]["status"], state[1]["pair_id"]), ("active", pair_id))
        cancel_after = b.call("POST", "/v1/pair/confirm", {"confirmed": False})
        self.assertEqual((cancel_after[1].get("status"), cancel_after[1]["pair_id"]), ("active", pair_id))

    def test_paired_account_cannot_enter_another_pair(self) -> None:
        a, b = self.accounts()
        c = self._account("c3")
        _, _, a_pub, b_pub = self.keys()
        code = self.create_code(a, a_pub)
        self.assertEqual(self.join(b, code, b_pub)[0], 200)
        self.assertEqual(a.call("POST", "/v1/pair/confirm", {"confirmed": True})[0], 200)
        self.assertEqual(b.call("POST", "/v1/pair/confirm", {"confirmed": True})[0], 200)
        c_pub = public_from_private(secrets.token_bytes(32))
        code_c = self.create_code(c, c_pub)
        status, body = self.join(a, code_c, a_pub)
        self.assertEqual((status, body.get("code")), (409, "already_paired"))
        status, body = a.call(
            "POST", "/v1/pair/code", {"device_id": "dev-a", "public_key": b64(a_pub)}
        )
        self.assertEqual((status, body.get("code")), (409, "already_paired"))
        self.assertEqual(self.sql("SELECT COUNT(*) FROM pairs WHERE status='active'")[0][0], 1)

    def test_long_self_ciphertext_accepted_and_big_body_rejected(self) -> None:
        a, b = self.accounts()
        _, _, a_pub, b_pub = self.keys()
        code = self.create_code(a, a_pub)
        self.assertEqual(self.join(b, code, b_pub)[0], 200)
        for client in (a, b):
            self.assertEqual(client.call("POST", "/v1/pair/confirm", {"confirmed": True})[0], 200)
        msg_id = "rules-msg-0002-0000-0000-000000000002"
        payload = envelope_payload(msg_id)
        payload["self_ciphertext"] = b64(b"x" * 20_000)
        status, body = a.call("POST", "/v1/envelopes", payload)
        self.assertEqual(status, 200, body)
        status, body = self._post_declared_length("/v1/envelopes", a.token, 9 * 1024 * 1024)
        self.assertEqual((status, body.get("code")), (413, "request_too_large"))

    def _post_declared_length(
        self, path: str, token: str, content_length: int
    ) -> tuple[int, dict]:
        port = int(self.base.rsplit(":", 1)[1])
        head = (
            f"POST {path} HTTP/1.1\r\n"
            "Host: 127.0.0.1\r\n"
            f"Authorization: Bearer {token}\r\n"
            "Content-Type: application/json\r\n"
            f"Content-Length: {content_length}\r\n"
            "Connection: close\r\n\r\n"
        ).encode("ascii")
        with socket.create_connection(("127.0.0.1", port), timeout=4) as sock:
            sock.sendall(head)
            chunks = []
            while True:
                try:
                    chunk = sock.recv(4096)
                except socket.timeout:
                    break
                if not chunk:
                    break
                chunks.append(chunk)
        raw = b"".join(chunks)
        header, _, body = raw.partition(b"\r\n\r\n")
        status = int(header.split(b" ")[1])
        return status, json.loads(body)


if __name__ == "__main__":
    unittest.main()
