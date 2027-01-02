# Copyright 2027 xiaoyu-hue
# SPDX-License-Identifier: Apache-2.0

"""位置状态通道测试：覆盖式最新密文、SSE 无内容提醒与清除范围。"""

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
from aerie.infrastructure.security import sha256_hex
from aerie.interfaces.rate_limit import RULES
from tests.envpatch import apply_env, restore_env
from tests.test_pair_rules import Client, b64, free_port
from tests.x25519 import public_from_private

TABLES = (
    "presence_states", "media_blobs", "envelopes", "recovery_backups", "pairs",
    "pair_codes", "device_keys", "pair_join_attempts", "sessions", "accounts",
)


class PresenceTest(unittest.TestCase):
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
        for table in TABLES:
            self.sql(f"DELETE FROM {table}")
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
        client.register(f"pres-{label}-{self.tag}@example.com", f"dev-{label}")
        return client

    def pair(self, a: Client, b: Client) -> None:
        a_pub = b64(public_from_private(secrets.token_bytes(32)))
        b_pub = b64(public_from_private(secrets.token_bytes(32)))
        _, body = a.call("POST", "/v1/pair/code", {"device_id": "dev-a", "public_key": a_pub})
        self.assertEqual(body.get("code") is not None, True)
        _, body = b.call(
            "POST", "/v1/pair/join",
            {"code": body["code"], "device_id": "dev-b", "public_key": b_pub},
        )
        a.call("POST", "/v1/pair/confirm", {"confirmed": True})
        status, body = b.call("POST", "/v1/pair/confirm", {"confirmed": True})
        self.assertEqual((status, body.get("status")), (200, "active"))

    def aad_of(self, client: Client, pair_id: str, sender_id: str | None = None) -> str:
        if sender_id is None:
            row = self.sql(
                "SELECT account_id FROM sessions WHERE token_hash=?", (sha256_hex(client.token),)
            )[0]
            sender_id = row["account_id"]
        return f"v1|{pair_id}|{sender_id}|presence|current"

    def put_presence(self, client: Client, cipher: bytes, aad: str | None = None) -> tuple[int, dict]:
        if aad is None:
            _, state = client.call("GET", "/v1/pair/state")
            aad = self.aad_of(client, state.get("pair_id", "unpaired"))
        return client.call("PUT", "/v1/presence", {"ciphertext": b64(cipher), "aad": aad})

    def listen(self, client: Client) -> tuple[list[dict], threading.Thread]:
        events: list[dict] = []
        req = urllib.request.Request(
            self.base + "/v1/events", headers={"Authorization": f"Bearer {client.token}"}
        )

        def run() -> None:
            with urllib.request.urlopen(req, timeout=6) as resp:
                for raw in resp:
                    line = raw.decode("utf-8").strip()
                    if line.startswith("data: "):
                        events.append(json.loads(line[6:]))
                        return

        thread = threading.Thread(target=run, daemon=True)
        thread.start()
        time.sleep(0.25)
        return events, thread

    def test_presence_overwrites_latest_and_stays_out_of_envelopes(self) -> None:
        a, b = self.account("a1"), self.account("b1")
        self.pair(a, b)
        first, second = secrets.token_bytes(64), secrets.token_bytes(72)
        self.assertEqual(self.put_presence(a, first)[0], 200)
        self.assertEqual(self.put_presence(a, second)[0], 200)
        status, body = b.call("GET", "/v1/presence")
        self.assertEqual(status, 200)
        self.assertEqual(body["ciphertext"], b64(second))
        self.assertEqual(self.sql("SELECT COUNT(*) FROM presence_states")[0][0], 1)
        self.assertEqual(self.sql("SELECT COUNT(*) FROM envelopes")[0][0], 0)
        _, own = a.call("GET", "/v1/presence")
        self.assertEqual(own["ciphertext"], "")

    def test_sse_notifies_peer_without_ciphertext(self) -> None:
        a, b = self.account("a2"), self.account("b2")
        self.pair(a, b)
        events, thread = self.listen(b)
        self.assertEqual(self.put_presence(a, secrets.token_bytes(64))[0], 200)
        thread.join(timeout=4)
        self.assertEqual(len(events), 1)
        self.assertEqual(events[0], {"type": "new_presence"})

    def test_presence_requires_pair_auth_and_valid_ciphertext(self) -> None:
        a, b = self.account("a3"), self.account("b3")
        self.assertEqual(self.put_presence(a, secrets.token_bytes(32))[0], 409)
        self.assertEqual(a.call("GET", "/v1/presence")[0], 409)
        self.pair(a, b)
        status, body = a.call("PUT", "/v1/presence", {"ciphertext": "!!!!", "aad": "v1|presence"})
        self.assertEqual((status, body["code"]), (400, "invalid_ciphertext"))
        anon = Client(self.base)
        self.assertEqual(
            anon.call("PUT", "/v1/presence", {"ciphertext": b64(secrets.token_bytes(32)), "aad": "v1|presence"})[0],
            401,
        )
        self.assertIn(("PUT", "/v1/presence", 60, 30, True), RULES)
        self.assertIn(("GET", "/v1/presence", 60, 120, True), RULES)

    def test_dissolve_and_wipe_clear_presence_states(self) -> None:
        a, b = self.account("a4"), self.account("b4")
        self.pair(a, b)
        self.assertEqual(self.put_presence(a, secrets.token_bytes(64))[0], 200)
        self.assertEqual(a.call("DELETE", "/v1/pair")[0], 200)
        self.assertEqual(self.sql("SELECT COUNT(*) FROM presence_states")[0][0], 0)
        self.pair(a, b)
        self.assertEqual(self.put_presence(a, secrets.token_bytes(64))[0], 200)
        _, state = b.call("GET", "/v1/pair/state")
        self.assertEqual(b.call("PUT", "/v1/presence", {
            "ciphertext": base64.b64encode(secrets.token_bytes(64)).decode("ascii"),
            "aad": self.aad_of(b, state["pair_id"]),
        })[0], 200)
        self.assertEqual(a.call("DELETE", "/v1/account/data")[0], 200)
        self.assertEqual(self.sql("SELECT COUNT(*) FROM presence_states")[0][0], 0)

    def test_presence_rejects_aad_outside_pair_context(self) -> None:
        a, b = self.account("a5"), self.account("b5")
        self.pair(a, b)
        _, state = a.call("GET", "/v1/pair/state")
        pair_id = state["pair_id"]
        forged = "v1|totally-forged-pair|totally-forged-sender|text|current"
        status, body = a.call(
            "PUT", "/v1/presence",
            {"ciphertext": b64(secrets.token_bytes(64)), "aad": forged},
        )
        self.assertEqual((status, body["code"]), (400, "invalid_aad"))
        # 用另一配对/另一发送方的上下文 AAD 也必须被拒
        other = self.aad_of(a, "other-pair")
        status, body = a.call(
            "PUT", "/v1/presence",
            {"ciphertext": b64(secrets.token_bytes(64)), "aad": other},
        )
        self.assertEqual((status, body["code"]), (400, "invalid_aad"))
        self.assertEqual(self.put_presence(a, secrets.token_bytes(64))[0], 200)
        _, fetched = b.call("GET", "/v1/presence")
        self.assertEqual(fetched["aad"], self.aad_of(a, pair_id))
