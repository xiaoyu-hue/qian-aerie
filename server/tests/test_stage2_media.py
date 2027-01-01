# Copyright 2027 xiaoyu-hue
# SPDX-License-Identifier: Apache-2.0

"""阶段 2 HTTP 层验收：密文文件上传下载、越权、幂等与新信封类型。"""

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
import uuid
from pathlib import Path

import uvicorn

from aerie.infrastructure.sqlite import pairs
from aerie.main import create_app
from tests.envpatch import apply_env, restore_env


def free_port() -> int:
    with socket.socket() as sock:
        sock.bind(("127.0.0.1", 0))
        return sock.getsockname()[1]


def request(base: str, method: str, path: str, body: bytes | None = None,
            token: str = "", headers: dict | None = None) -> tuple[int, dict | bytes]:
    all_headers = dict(headers or {})
    if token:
        all_headers["Authorization"] = f"Bearer {token}"
    req = urllib.request.Request(base + path, data=body, headers=all_headers, method=method)
    try:
        with urllib.request.urlopen(req, timeout=4) as resp:
            raw = resp.read()
            try:
                return resp.status, json.loads(raw)
            except ValueError:
                return resp.status, raw
    except urllib.error.HTTPError as err:
        raw = err.read()
        try:
            return err.code, json.loads(raw)
        except ValueError:
            return err.code, raw


class Stage2MediaTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls) -> None:
        cls.tmp = tempfile.TemporaryDirectory()
        base = Path(cls.tmp.name)
        cls.db_path = base / "aerie.db"
        cls.blob_dir = base / "blob"
        cls._env = apply_env({
            "AERIE_DB": str(cls.db_path),
            "AERIE_BLOB_DIR": str(cls.blob_dir),
            "AERIE_LOG_DIR": str(base / "logs"),
            "AERIE_RATE_LIMIT_ENABLED": "0",
        })
        cls.port = free_port()
        cls.base = f"http://127.0.0.1:{cls.port}"
        cls.server = uvicorn.Server(uvicorn.Config(create_app(), host="127.0.0.1", port=cls.port, log_level="error"))
        cls.thread = threading.Thread(target=cls.server.run, daemon=True)
        cls.thread.start()
        for _ in range(50):
            try:
                request(cls.base, "GET", "/v1/health")
                break
            except Exception:
                time.sleep(0.1)
        else:
            raise RuntimeError("服务未就绪")

    @classmethod
    def tearDownClass(cls) -> None:
        cls.server.should_exit = True
        cls.thread.join(timeout=5)
        cls.tmp.cleanup()
        restore_env(cls._env)

    def setUp(self) -> None:
        self.tokens: dict[str, str] = {}
        self.ids: dict[str, str] = {}
        for name in ("a", "b", "c"):
            status, body = request(
                self.base, "POST", "/v1/auth/register",
                json.dumps({"email": f"{name}@e.com", "password": "password-1234", "device_id": f"dev-{name}"}).encode(),
                headers={"Content-Type": "application/json"},
            )
            self.assertEqual(status, 200, body)
            self.tokens[name] = body["token"]
            self.ids[name] = body["account"]["id"]
        from aerie.infrastructure.sqlite.connection import Database
        with Database(self.db_path).connect() as conn:
            pairs.create_pair(conn, self.ids["a"], self.ids["b"])

    def test_media_upload_download_and_new_envelope_kinds(self) -> None:
        cipher = os.urandom(256)
        msg_id = str(uuid.uuid4())
        status, body = request(
            self.base, "POST", "/v1/media", cipher, self.tokens["a"],
            {"Content-Type": "application/octet-stream", "X-Client-Msg-Id": msg_id},
        )
        self.assertEqual(status, 200, body)
        media_id = body["id"]
        status, body2 = request(
            self.base, "POST", "/v1/media", cipher, self.tokens["a"],
            {"Content-Type": "application/octet-stream", "X-Client-Msg-Id": msg_id},
        )
        self.assertEqual(status, 200)
        self.assertEqual(body2["id"], media_id)

        for name in ("a", "b"):
            status, raw = request(self.base, "GET", f"/v1/media/{media_id}", token=self.tokens[name])
            self.assertEqual(status, 200)
            self.assertEqual(raw, cipher)
        status, err = request(self.base, "GET", f"/v1/media/{media_id}", token=self.tokens["c"])
        self.assertEqual(status, 403)
        self.assertEqual(err["code"], "forbidden")

        for path in self.blob_dir.iterdir():
            self.assertNotIn(b"\xff\xd8\xff", path.read_bytes())

        for kind in ("media", "recall", "read"):
            status, result = request(
                self.base, "POST", "/v1/envelopes",
                json.dumps({
                    "client_msg_id": str(uuid.uuid4()),
                    "kind": kind,
                    "schema_version": 1,
                    "ciphertext": "AAAAAAAAAAAAAAAAAAAAAA==",
                    "aad": "v1|pair|sender|" + kind + "|test",
                }).encode(),
                self.tokens["a"],
                {"Content-Type": "application/json"},
            )
            self.assertEqual(status, 200, result)
        status, pulled = request(self.base, "GET", "/v1/envelopes?since=0", token=self.tokens["b"])
        self.assertEqual(status, 200)
        self.assertEqual({item["kind"] for item in pulled["envelopes"]}, {"media", "recall", "read"})


if __name__ == "__main__":
    unittest.main()
