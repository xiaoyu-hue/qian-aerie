# Copyright 2027 xiaoyu-hue
# SPDX-License-Identifier: Apache-2.0

"""阶段 1 后端契约测试：账号、配对、密文信封与幂等。"""

from __future__ import annotations

import base64
import json
import os
import socket
import tempfile
import threading
import unittest
import urllib.error
import urllib.request
from pathlib import Path

import uvicorn

from aerie.main import create_app
from tests.envpatch import apply_env, restore_env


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
            with urllib.request.urlopen(req, timeout=3) as resp:
                return resp.status, json.load(resp)
        except urllib.error.HTTPError as err:
            return err.code, json.load(err)


def free_port() -> int:
    with socket.socket() as sock:
        sock.bind(("127.0.0.1", 0))
        return sock.getsockname()[1]


def pubkey(seed: int) -> str:
    return base64.b64encode(bytes([seed]) * 32).decode("ascii")


class ContractTest(unittest.TestCase):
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
        cls.port = free_port()
        cls.server = uvicorn.Server(
            uvicorn.Config(create_app(), host="127.0.0.1", port=cls.port, log_level="error")
        )
        cls.thread = threading.Thread(target=cls.server.run, daemon=True)
        cls.thread.start()
        cls.base = f"http://127.0.0.1:{cls.port}"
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
        restore_env(cls._env)

    def register(self, email: str, device: str) -> Client:
        client = Client(self.base)
        status, body = client.call(
            "POST",
            "/v1/auth/register",
            {"email": email, "password": "password-1234", "device_id": device},
        )
        self.assertEqual(status, 200, body)
        client.token = body["token"]
        return client

    def test_auth_flow(self) -> None:
        c = Client(self.base)
        status, body = c.call(
            "POST",
            "/v1/auth/register",
            {"email": "auth@example.com", "password": "short", "device_id": "dev-auth-1"},
        )
        self.assertEqual(status, 400)
        self.assertEqual(body["code"], "weak_password")

        c = self.register("auth@example.com", "dev-auth-1")
        status, _ = c.call(
            "POST",
            "/v1/auth/register",
            {"email": "auth@example.com", "password": "password-1234", "device_id": "dev-auth-2"},
        )
        self.assertEqual(status, 409)

        other = Client(self.base)
        status, _ = other.call(
            "POST",
            "/v1/auth/login",
            {"email": "auth@example.com", "password": "wrong-password", "device_id": "dev-auth-1"},
        )
        self.assertEqual(status, 401)

        status, body = other.call(
            "POST",
            "/v1/auth/login",
            {"email": "auth@example.com", "password": "password-1234", "device_id": "dev-auth-1"},
        )
        self.assertEqual(status, 200)
        other.token = body["token"]
        status, _ = other.call("POST", "/v1/auth/logout")
        self.assertEqual(status, 200)
        status, _ = other.call("GET", "/v1/pair/state")
        self.assertEqual(status, 401)

    def _pair(self, tag: str) -> tuple[Client, Client]:
        a = self.register(f"a-{tag}@example.com", f"dev-a-{tag}")
        b = self.register(f"b-{tag}@example.com", f"dev-b-{tag}")
        status, body = a.call(
            "POST", "/v1/pair/code", {"device_id": f"dev-a-{tag}", "public_key": pubkey(1)}
        )
        self.assertEqual(status, 200, body)
        status, body = b.call(
            "POST",
            "/v1/pair/join",
            {"code": body["code"], "device_id": f"dev-b-{tag}", "public_key": pubkey(2)},
        )
        self.assertEqual(status, 200, body)
        for client in (a, b):
            status, keys = client.call("GET", "/v1/pair/peer-key")
            self.assertEqual(status, 200, keys)
            status, _ = client.call("POST", "/v1/pair/confirm", {"confirmed": True})
            self.assertEqual(status, 200)
        return a, b

    def test_pair_and_envelopes(self) -> None:
        a, b = self._pair("main")
        status, state = a.call("GET", "/v1/pair/state")
        self.assertEqual((status, state["status"]), (200, "active"))

        payload = {
            "client_msg_id": "11111111-2222-3333-4444-555555555555",
            "kind": "text",
            "schema_version": 1,
            "ciphertext": base64.b64encode(b"opaque-cipher-bytes").decode("ascii"),
            "aad": "v1|pair|sender|text|11111111-2222-3333-4444-555555555555",
        }
        status, first = a.call("POST", "/v1/envelopes", payload)
        self.assertEqual(status, 200, first)
        status, second = a.call("POST", "/v1/envelopes", payload)
        self.assertEqual(status, 200, second)
        self.assertEqual(first["id"], second["id"])

        status, pulled = b.call("GET", "/v1/envelopes?since=0")
        self.assertEqual(status, 200)
        self.assertEqual(len(pulled["envelopes"]), 1)
        self.assertEqual(
            base64.b64decode(pulled["envelopes"][0]["ciphertext"]), b"opaque-cipher-bytes"
        )

        c = self.register("outsider@example.com", "dev-outsider")
        status, _ = c.call("POST", "/v1/envelopes", payload)
        self.assertEqual(status, 409)

    def test_pair_mismatch_aborts(self) -> None:
        a = self.register("ma@example.com", "dev-ma")
        b = self.register("mb@example.com", "dev-mb")
        _, body = a.call(
            "POST", "/v1/pair/code", {"device_id": "dev-ma", "public_key": pubkey(7)}
        )
        status, _ = b.call(
            "POST",
            "/v1/pair/join",
            {"code": body["code"], "device_id": "dev-mb", "public_key": pubkey(8)},
        )
        self.assertEqual(status, 200)
        status, res = b.call("POST", "/v1/pair/confirm", {"confirmed": False})
        self.assertEqual(status, 200)
        self.assertEqual(res["status"], "cancelled")
        _, state = a.call("GET", "/v1/pair/state")
        self.assertEqual(state["status"], "unpaired")


if __name__ == "__main__":
    unittest.main()
