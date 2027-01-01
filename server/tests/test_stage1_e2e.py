# Copyright 2027 xiaoyu-hue
# SPDX-License-Identifier: Apache-2.0

"""阶段 1 双设备端到端验收：配对、表情确认、SSE、密文、自留副本、恢复备份与幂等。"""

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

SECRET_PHRASE = "今晚吃面"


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
            "POST",
            "/v1/auth/register",
            {"email": email, "password": "password-1234", "device_id": device},
        )
        assert status == 200, body
        self.token = body["token"]


def free_port() -> int:
    with socket.socket() as sock:
        sock.bind(("127.0.0.1", 0))
        return sock.getsockname()[1]


def b64(data: bytes) -> str:
    return base64.b64encode(data).decode("ascii")


class Stage1E2ETest(unittest.TestCase):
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
        cls.port = free_port()
        cls.server = uvicorn.Server(
            uvicorn.Config(create_app(), host="127.0.0.1", port=cls.port, log_level="error")
        )
        cls.thread = threading.Thread(target=cls.server.run, daemon=True)
        cls.thread.start()
        cls.base = f"http://127.0.0.1:{cls.port}"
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

    def _pair(self, tag: str) -> tuple[Client, Client, bytes, bytes, bytes, bytes]:
        a_priv, b_priv = secrets.token_bytes(32), secrets.token_bytes(32)
        a_pub, b_pub = public_from_private(a_priv), public_from_private(b_priv)
        a, b = Client(self.base), Client(self.base)
        a.register(f"e2e-a-{tag}@example.com", f"dev-a-{tag}")
        b.register(f"e2e-b-{tag}@example.com", f"dev-b-{tag}")
        status, body = a.call(
            "POST", "/v1/pair/code", {"device_id": f"dev-a-{tag}", "public_key": b64(a_pub)}
        )
        self.assertEqual(status, 200, body)
        status, _ = b.call(
            "POST",
            "/v1/pair/join",
            {"code": body["code"], "device_id": f"dev-b-{tag}", "public_key": b64(b_pub)},
        )
        self.assertEqual(status, 200)
        _, pa = a.call("GET", "/v1/pair/peer-key")
        _, pb = b.call("GET", "/v1/pair/peer-key")
        self.assertEqual(pa["public_key"], b64(b_pub))
        self.assertEqual(pb["public_key"], b64(a_pub))
        self.assertEqual(derive_emojis(a_priv, b_pub), derive_emojis(b_priv, a_pub))
        for client in (a, b):
            status, _ = client.call("POST", "/v1/pair/confirm", {"confirmed": True})
            self.assertEqual(status, 200)
        return a, b, a_priv, b_priv, a_pub, b_pub

    def test_pairing_emoji_and_substitution(self) -> None:
        a, b, a_priv, b_priv, a_pub, b_pub = self._pair("emoji")
        self.assertEqual(a.call("GET", "/v1/pair/state")[1]["status"], "active")
        self.assertEqual(b.call("GET", "/v1/pair/state")[1]["status"], "active")
        self.assertEqual(derive_emojis(a_priv, b_pub), derive_emojis(b_priv, a_pub))
        evil = public_from_private(secrets.token_bytes(32))
        self.assertNotEqual(derive_emojis(a_priv, b_pub), derive_emojis(a_priv, evil))

    def _listen_event(self, client: Client) -> tuple[list[dict], threading.Thread]:
        events: list[dict] = []
        ready = threading.Event()

        def listen() -> None:
            req = urllib.request.Request(
                f"{self.base}/v1/events", headers={"Authorization": f"Bearer {client.token}"}
            )
            with urllib.request.urlopen(req, timeout=8) as resp:
                ready.set()
                for line in resp:
                    text = line.decode("utf-8").strip()
                    if text.startswith("data: "):
                        events.append(json.loads(text[6:]))
                        return

        thread = threading.Thread(target=listen, daemon=True)
        thread.start()
        self.assertTrue(ready.wait(3), "SSE 未连接")
        return events, thread

    def _assert_no_plaintext_storage(self) -> None:
        conn = sqlite3.connect(self.db_path)
        try:
            for table in (
                "accounts", "sessions", "pairs", "pair_codes", "device_keys",
                "envelopes", "media_blobs", "sync_cursors", "push_tokens", "audit_log",
                "recovery_backups",
            ):
                rows = conn.execute(f"SELECT * FROM {table}").fetchall()
                blob = b" ".join(
                    item.encode("utf-8") if isinstance(item, str)
                    else bytes(item) if isinstance(item, (bytes, bytearray, memoryview))
                    else str(item).encode("utf-8")
                    for row in rows
                    for item in row
                )
                self.assertNotIn(SECRET_PHRASE.encode("utf-8"), blob, f"表 {table} 中出现明文")
        finally:
            conn.close()
        for path in self.blob_dir.rglob("*"):
            if path.is_file():
                self.assertNotIn(SECRET_PHRASE.encode("utf-8"), path.read_bytes())

    def test_envelopes_sse_self_copy_and_no_plaintext(self) -> None:
        a, b, *_ = self._pair("envelope")
        events, thread = self._listen_event(b)
        msg_id = "e2e-1111-2222-3333-444444444444"
        payload = {
            "client_msg_id": msg_id,
            "kind": "text",
            "schema_version": 1,
            "ciphertext": b64(secrets.token_bytes(96)),
            "self_ciphertext": b64(secrets.token_bytes(96)),
            "aad": f"v1|pair|sender|text|{msg_id}",
        }
        status, first = a.call("POST", "/v1/envelopes", payload)
        self.assertEqual(status, 200, first)
        thread.join(timeout=3)
        self.assertEqual(len(events), 1)
        self.assertEqual(events[0]["type"], "new_envelope")
        self.assertEqual(set(events[0].keys()), {"type", "id"})
        self.assertEqual(events[0]["id"], first["id"])

        _, from_a = a.call("GET", "/v1/envelopes?since=0")
        _, from_b = b.call("GET", "/v1/envelopes?since=0")
        self.assertEqual(len(from_a["envelopes"]), 1)
        self.assertEqual(len(from_b["envelopes"]), 1)
        self.assertNotEqual(from_a["envelopes"][0]["self_ciphertext"], "")
        self.assertEqual(from_b["envelopes"][0]["self_ciphertext"], "")
        self._assert_no_plaintext_storage()

    def test_retry_idempotent(self) -> None:
        a, *_ = self._pair("retry")
        msg_id = "e2e-aaaa-bbbb-cccc-555555555555"
        payload = {
            "client_msg_id": msg_id,
            "kind": "text",
            "schema_version": 1,
            "ciphertext": b64(secrets.token_bytes(80)),
            "aad": f"v1|pair|sender|text|{msg_id}",
        }
        _, first = a.call("POST", "/v1/envelopes", payload)
        _, second = a.call("POST", "/v1/envelopes", payload)
        self.assertEqual(first["id"], second["id"])
        _, pulled = a.call("GET", "/v1/envelopes?since=0")
        self.assertEqual(len([e for e in pulled["envelopes"] if e["client_msg_id"] == msg_id]), 1)

    def test_recovery_backup_and_conflict(self) -> None:
        a, b, _, _, a_pub, _ = self._pair("recovery")
        wrapped = b64(secrets.token_bytes(48))
        status, body = a.call(
            "PUT",
            "/v1/keys/backup",
            {
                "public_key": b64(a_pub),
                "wrapped_private_key": wrapped,
                "kdf_params": "bip39-pbkdf2-hmac-sha512-2048",
                "schema_version": 1,
            },
        )
        self.assertEqual(status, 200, body)
        status, loaded = a.call("GET", "/v1/keys/backup")
        self.assertEqual((status, loaded["wrapped_private_key"]), (200, wrapped))
        status, conflict = a.call(
            "PUT",
            "/v1/keys/backup",
            {
                "public_key": b64(public_from_private(secrets.token_bytes(32))),
                "wrapped_private_key": wrapped,
                "schema_version": 1,
            },
        )
        self.assertEqual((status, conflict["code"]), (409, "backup_conflict"))
        status, missing = b.call("GET", "/v1/keys/backup")
        self.assertEqual((status, missing["code"]), (404, "no_backup"))

    def test_sse_does_not_exhaust_connections(self) -> None:
        a, *_ = self._pair("sse")
        for _ in range(3):
            req = urllib.request.Request(
                f"{self.base}/v1/events", headers={"Authorization": f"Bearer {a.token}"}
            )
            with urllib.request.urlopen(req, timeout=2) as resp:
                self.assertTrue(resp.readline().startswith(b": connected"))
        status, _ = a.call("GET", "/v1/envelopes?since=0")
        self.assertEqual(status, 200)


if __name__ == "__main__":
    unittest.main()
