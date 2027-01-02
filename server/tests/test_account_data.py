# Copyright 2027 xiaoyu-hue
# SPDX-License-Identifier: Apache-2.0

"""解除配对与彻底清除云端密文的接口测试。"""

from __future__ import annotations

import base64
import json
import secrets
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

TABLES = (
    "media_blobs", "envelopes", "recovery_backups", "pairs",
    "pair_codes", "device_keys", "pair_join_attempts", "sessions", "accounts",
)


class AccountDataTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls) -> None:
        cls.tmp = tempfile.TemporaryDirectory()
        base = Path(cls.tmp.name)
        cls.db_path = base / "aerie.db"
        cls.blob_dir = base / "blob"
        cls._env = apply_env(
            {
                "AERIE_DB": str(cls.db_path),
                "AERIE_BLOB_DIR": str(cls.blob_dir),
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
        for table in TABLES:
            self.sql(f"DELETE FROM {table}")
        if self.blob_dir.exists():
            for path in self.blob_dir.iterdir():
                path.unlink()
        self.tag = secrets.token_hex(3)

    def sql(self, statement: str, params: tuple = ()) -> list[sqlite3.Row]:
        conn = sqlite3.connect(self.db_path, timeout=5)
        conn.row_factory = sqlite3.Row
        try:
            rows = conn.execute(statement, params).fetchall()
            conn.commit()
            return rows
        finally:
            conn.close()

    def account(self, label: str) -> Client:
        client = Client(self.base)
        client.register(f"acct-{label}-{self.tag}@example.com", f"dev-{label}")
        return client

    def pair(self, a: Client, b: Client) -> None:
        a_pub = b64(public_from_private(secrets.token_bytes(32)))
        b_pub = b64(public_from_private(secrets.token_bytes(32)))
        status, body = a.call(
            "POST", "/v1/pair/code", {"device_id": "dev-a", "public_key": a_pub}
        )
        self.assertEqual(status, 200, body)
        status, body = b.call(
            "POST", "/v1/pair/join",
            {"code": body["code"], "device_id": "dev-b", "public_key": b_pub},
        )
        self.assertEqual(status, 200, body)
        a.call("POST", "/v1/pair/confirm", {"confirmed": True})
        status, body = b.call("POST", "/v1/pair/confirm", {"confirmed": True})
        self.assertEqual((status, body.get("status")), (200, "active"))

    def send(self, client: Client) -> str:
        msg_id = secrets.token_hex(16)
        status, body = client.call("POST", "/v1/envelopes", envelope_payload(msg_id))
        self.assertEqual(status, 200, body)
        return msg_id

    def upload(self, client: Client, data: bytes = b"cipher-bytes") -> str:
        msg_id = secrets.token_hex(16)
        req = urllib.request.Request(
            self.base + "/v1/media", data=data, method="POST",
            headers={"Authorization": f"Bearer {client.token}", "X-Client-Msg-Id": msg_id},
        )
        with urllib.request.urlopen(req, timeout=3) as resp:
            return json.load(resp)["id"]

    def backup(self, client: Client) -> None:
        status, body = client.call(
            "PUT", "/v1/keys/backup",
            {
                "public_key": b64(secrets.token_bytes(32)),
                "wrapped_private_key": b64(secrets.token_bytes(48)),
            },
        )
        self.assertEqual(status, 200, body)

    def test_dissolve_unbinds_both_and_keeps_cloud_ciphertext(self) -> None:
        a, b = self.account("a1"), self.account("b1")
        self.pair(a, b)
        self.send(a)
        self.upload(a)
        status, body = a.call("DELETE", "/v1/pair")
        self.assertEqual((status, body), (200, {"status": "unpaired", "dissolved": True}))
        self.assertEqual(a.call("GET", "/v1/pair/state")[1]["status"], "unpaired")
        self.assertEqual(b.call("GET", "/v1/pair/state")[1]["status"], "unpaired")
        self.assertEqual(a.call("POST", "/v1/envelopes", envelope_payload(secrets.token_hex(16)))[0], 409)
        self.assertEqual(b.call("GET", "/v1/envelopes?since=0")[0], 409)
        status, again = a.call("DELETE", "/v1/pair")
        self.assertEqual((status, again["dissolved"]), (200, False))
        self.assertEqual(self.sql("SELECT status FROM pairs")[0][0], "dissolved")
        self.assertEqual(self.sql("SELECT COUNT(*) FROM envelopes")[0][0], 1)
        self.assertEqual(self.sql("SELECT COUNT(*) FROM media_blobs")[0][0], 1)
        self.pair(a, b)

    def test_dissolve_cancels_pending_codes_both_sides(self) -> None:
        a, b = self.account("a2"), self.account("b2")
        status, body = a.call(
            "POST", "/v1/pair/code",
            {"device_id": "dev-a", "public_key": b64(public_from_private(secrets.token_bytes(32)))},
        )
        self.assertEqual(status, 200, body)
        b.call(
            "POST", "/v1/pair/join",
            {
                "code": body["code"],
                "device_id": "dev-b",
                "public_key": b64(public_from_private(secrets.token_bytes(32))),
            },
        )
        self.assertEqual(self.sql("SELECT COUNT(*) FROM pair_codes")[0][0], 1)
        status, body = b.call("DELETE", "/v1/pair")
        self.assertEqual((status, body["dissolved"]), (200, False))
        self.assertEqual(self.sql("SELECT COUNT(*) FROM pair_codes")[0][0], 0)
        self.assertEqual(a.call("GET", "/v1/pair/state")[1]["status"], "unpaired")

    def test_wipe_clears_ciphertext_files_and_pair_but_keeps_account(self) -> None:
        a, b = self.account("a3"), self.account("b3")
        self.pair(a, b)
        self.send(a)
        self.send(b)
        self.upload(a)
        self.upload(b)
        self.backup(a)
        status, body = a.call("DELETE", "/v1/account/data")
        self.assertEqual((status, body), (200, {"ok": True}))
        for table in ("envelopes", "media_blobs", "pairs", "pair_codes", "recovery_backups"):
            self.assertEqual(self.sql(f"SELECT COUNT(*) FROM {table}")[0][0], 0, table)
        self.assertEqual(
            self.sql(
                "SELECT COUNT(*) FROM device_keys WHERE account_id="
                "(SELECT id FROM accounts WHERE email=?)",
                (f"acct-a3-{self.tag}@example.com",),
            )[0][0],
            0,
        )
        self.assertEqual(list(self.blob_dir.iterdir()), [])
        again = Client(self.base)
        status, body = again.call(
            "POST", "/v1/auth/login",
            {"email": f"acct-a3-{self.tag}@example.com", "password": "password-1234", "device_id": "dev-a"},
        )
        self.assertEqual(status, 200, body)
        again.token = body["token"]
        self.assertEqual(again.call("GET", "/v1/pair/state")[1]["status"], "unpaired")
        self.assertEqual(b.call("GET", "/v1/pair/state")[1]["status"], "unpaired")
        self.pair(a, b)

    def test_wipe_is_scoped_to_account_pairs_and_requires_auth(self) -> None:
        a, b = self.account("a4"), self.account("b4")
        c, d = self.account("c4"), self.account("d4")
        self.pair(a, b)
        self.pair(c, d)
        self.send(a)
        self.send(c)
        self.upload(a)
        self.upload(c)
        status, _ = a.call("DELETE", "/v1/account/data")
        self.assertEqual(status, 200)
        self.assertEqual(self.sql("SELECT COUNT(*) FROM envelopes")[0][0], 1)
        self.assertEqual(self.sql("SELECT COUNT(*) FROM media_blobs")[0][0], 1)
        self.assertEqual(self.sql("SELECT COUNT(*) FROM pairs")[0][0], 1)
        self.assertEqual(len(list(self.blob_dir.iterdir())), 1)
        status, pulled = c.call("GET", "/v1/envelopes?since=0")
        self.assertEqual((status, len(pulled["envelopes"])), (200, 1))
        anon = Client(self.base)
        status, body = anon.call("DELETE", "/v1/account/data")
        self.assertEqual((status, body.get("code")), (401, "unauthorized"))
        status, body = a.call("GET", "/v1/account/data")
        self.assertEqual((status, body.get("code")), (405, "method_not_allowed"))


if __name__ == "__main__":
    unittest.main()
