# Copyright 2027 xiaoyu-hue
# SPDX-License-Identifier: Apache-2.0

"""配对规则、信封版本与响应字段的补充验收测试。"""

from __future__ import annotations

import base64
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
from tests.x25519 import derive_emojis, public_from_private

SECRET = "今晚吃面"
EXPECTED_FIELDS = {
    "id", "client_msg_id", "sender_id", "kind", "schema_version",
    "ciphertext", "self_ciphertext", "aad", "size_bytes", "created_at",
}


def b64(data: bytes) -> str:
    return base64.b64encode(data).decode("ascii")


def free_port() -> int:
    with socket.socket() as sock:
        sock.bind(("127.0.0.1", 0))
        return sock.getsockname()[1]


class Client:
    def __init__(self, base: str) -> None:
        self.base = base
        self.token = ""

    def call(self, method: str, path: str, body: dict | None = None) -> tuple[int, dict]:
        data = json.dumps(body).encode("utf-8") if body is not None else None
        headers = {"Content-Type": "application/json"}
        if self.token:
            headers["Authorization"] = f"Bearer {self.token}"
        req = urllib.request.Request(self.base + path, data=data, headers=headers, method=method)
        try:
            with urllib.request.urlopen(req, timeout=4) as resp:
                return resp.status, json.load(resp)
        except urllib.error.HTTPError as err:
            raw = err.read()
            try:
                return err.code, json.loads(raw)
            except ValueError:
                return err.code, {"raw": raw.decode("utf-8", "replace")[:120]}

    def register(self, email: str, device: str) -> None:
        status, body = self.call(
            "POST", "/v1/auth/register",
            {"email": email, "password": "password-1234", "device_id": device},
        )
        assert status == 200, body
        self.token = body["token"]


def envelope_payload(msg_id: str, version: int = 1) -> dict:
    return {
        "client_msg_id": msg_id,
        "kind": "text",
        "schema_version": version,
        "ciphertext": b64(secrets.token_bytes(96)),
        "aad": f"v1|pair-a|sender|text|{msg_id}",
    }


class PairRulesTest(unittest.TestCase):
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
        self.sql("DELETE FROM pair_join_attempts")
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
        a.register(f"rules-a-{self.tag}@example.com", "dev-a")
        b.register(f"rules-b-{self.tag}@example.com", "dev-b")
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

    def test_pair_code_expires_after_ttl(self) -> None:
        a, b = self.accounts()
        _, _, a_pub, b_pub = self.keys()
        code = self.create_code(a, a_pub)
        self.sql("UPDATE pair_codes SET expires_at=?", (int(time.time()) - 1,))
        status, body = self.join(b, code, b_pub)
        self.assertEqual((status, body.get("code")), (400, "invalid_code"))

    def test_five_wrong_codes_lock_attacker_not_victim_code(self) -> None:
        a, b = self.accounts()
        c = Client(self.base)
        c.register(f"rules-c-{self.tag}@example.com", "dev-c")
        _, _, a_pub, b_pub = self.keys()
        c_pub = public_from_private(secrets.token_bytes(32))
        code = self.create_code(a, a_pub)
        base = int(code)
        wrongs = [f"{(base + step) % 1000000:06d}" for step in range(1, 6)]
        self.assertNotIn(code, wrongs)
        for wrong in wrongs:
            status, body = self.join(b, wrong, b_pub)
            self.assertEqual((status, body.get("code")), (400, "invalid_code"))
        # 攻击账号被短时锁定（即使随后提交正确码）
        status, body = self.join(b, code, b_pub)
        self.assertEqual((status, body.get("code")), (429, "too_many_attempts"))
        # 受害者的待用码不受他人错误影响，仍未被删除且可正常加入
        self.assertEqual(self.sql("SELECT COUNT(*) FROM pair_codes")[0][0], 1)
        status, body = self.join(c, code, c_pub)
        self.assertEqual(status, 200, body)

    def test_pair_created_only_after_both_confirm(self) -> None:
        a, b = self.accounts()
        _, _, a_pub, b_pub = self.keys()
        code = self.create_code(a, a_pub)
        self.assertEqual(self.join(b, code, b_pub)[0], 200)
        status, body = a.call("POST", "/v1/pair/confirm", {"confirmed": True})
        self.assertEqual((status, body.get("status")), (200, "waiting_peer"))
        self.assertEqual(self.sql("SELECT COUNT(*) FROM pairs")[0][0], 0)
        status, body = b.call("POST", "/v1/pair/confirm", {"confirmed": True})
        self.assertEqual((status, body.get("status")), (200, "active"))
        self.assertEqual(self.sql("SELECT COUNT(*) FROM pairs")[0][0], 1)

    def test_unknown_schema_version_rejected_and_response_fields_bounded(self) -> None:
        a, b = self.accounts()
        _, _, a_pub, b_pub = self.keys()
        code = self.create_code(a, a_pub)
        self.assertEqual(self.join(b, code, b_pub)[0], 200)
        for client in (a, b):
            self.assertEqual(client.call("POST", "/v1/pair/confirm", {"confirmed": True})[0], 200)
        bad = envelope_payload("rules-msg-0001-0000-0000-000000000001", version=2)
        status, body = a.call("POST", "/v1/envelopes", bad)
        self.assertEqual((status, body.get("code")), (400, "unsupported_schema"))
        good = envelope_payload("rules-msg-0001-0000-0000-000000000002")
        status, body = a.call("POST", "/v1/envelopes", good)
        self.assertEqual(status, 200, body)
        _, pulled = b.call("GET", "/v1/envelopes?since=0")
        item = pulled["envelopes"][0]
        self.assertEqual(set(item.keys()), EXPECTED_FIELDS)
        raw = json.dumps(pulled)
        self.assertNotIn(SECRET, raw)
        self.assertEqual(item["ciphertext"], good["ciphertext"])

    def test_tampered_peer_key_breaks_emoji_agreement(self) -> None:
        a, b = self.accounts()
        a_priv, b_priv, a_pub, b_pub = self.keys()
        code = self.create_code(a, a_pub)
        self.assertEqual(self.join(b, code, b_pub)[0], 200)
        self.assertEqual(derive_emojis(a_priv, b_pub), derive_emojis(b_priv, a_pub))
        evil = public_from_private(secrets.token_bytes(32))
        self.sql("UPDATE pair_codes SET applicant_public_key=?", (b64(evil),))
        _, peer = a.call("GET", "/v1/pair/peer-key")
        self.assertEqual(peer["public_key"], b64(evil))
        self.assertNotEqual(derive_emojis(a_priv, evil), derive_emojis(b_priv, a_pub))
        self.assertEqual(self.sql("SELECT COUNT(*) FROM pairs")[0][0], 0)


if __name__ == "__main__":
    unittest.main()
