# Copyright 2027 xiaoyu-hue
# SPDX-License-Identifier: Apache-2.0

"""SSE 长连接会话复查测试：登出后应主动断流且不再推送事件。"""

from __future__ import annotations

import base64
import http.client
import json
import os
import socket
import tempfile
import threading
import time
import unittest
import urllib.request
from pathlib import Path

import uvicorn

from aerie.main import create_app


def _free_port() -> int:
    with socket.socket() as sock:
        sock.bind(("127.0.0.1", 0))
        return sock.getsockname()[1]


def _req(port: int, method: str, path: str, body: dict | None = None, token: str | None = None) -> tuple[int, dict]:
    data = json.dumps(body).encode() if body is not None else None
    headers = {"Content-Type": "application/json"}
    if token:
        headers["Authorization"] = f"Bearer {token}"
    req = urllib.request.Request(f"http://127.0.0.1:{port}{path}", data=data, headers=headers, method=method)
    try:
        with urllib.request.urlopen(req, timeout=15) as resp:
            return resp.status, json.loads(resp.read().decode())
    except urllib.error.HTTPError as e:
        return e.code, json.loads(e.read().decode())


class _SseReader(threading.Thread):
    def __init__(self, port: int, token: str) -> None:
        super().__init__(daemon=True)
        self.port, self.token = port, token
        self.events: list[str] = []
        self.connected = threading.Event()
        self.finished = threading.Event()
        self.error: Exception | None = None

    def run(self) -> None:
        conn = http.client.HTTPConnection("127.0.0.1", self.port, timeout=15)
        try:
            conn.request("GET", "/v1/events", headers={"Authorization": f"Bearer {self.token}"})
            resp = conn.getresponse()
            try:
                while True:
                    line = resp.readline()
                    if not line:
                        break
                    text = line.decode("utf-8", "replace").strip()
                    if text:
                        self.connected.set()
                    if text.startswith("data:"):
                        self.events.append(text)
            finally:
                resp.close()
        except Exception as exc:  # noqa: BLE001 - 记录到断言里
            self.error = exc
        finally:
            conn.close()
            self.finished.set()


class SseSessionTests(unittest.TestCase):
    def setUp(self) -> None:
        self.tmp = tempfile.TemporaryDirectory()
        base = Path(self.tmp.name)
        self._saved = {}
        for k, v in {
            "AERIE_DB": str(base / "aerie.db"),
            "AERIE_BLOB_DIR": str(base / "blob"),
            "AERIE_LOG_DIR": str(base / "logs"),
            "AERIE_RATE_LIMIT_ENABLED": "0",
            "AERIE_REGISTRATION_MODE": "open",
            "AERIE_POW_ENABLED": "0",
        }.items():
            self._saved[k] = os.environ.get(k)
            os.environ[k] = v
        self.port = _free_port()
        self.server = uvicorn.Server(
            uvicorn.Config(create_app(), host="127.0.0.1", port=self.port, log_level="error")
        )
        self.thread = threading.Thread(target=self.server.run, daemon=True)
        self.thread.start()
        deadline = time.time() + 15
        while time.time() < deadline:
            try:
                urllib.request.urlopen(f"http://127.0.0.1:{self.port}/v1/health", timeout=1)
                break
            except Exception:
                time.sleep(0.2)

    def tearDown(self) -> None:
        self.server.should_exit = True
        self.thread.join(timeout=5)
        for k, v in self._saved.items():
            if v is None:
                os.environ.pop(k, None)
            else:
                os.environ[k] = v
        self.tmp.cleanup()

    def _register(self, tag: str) -> tuple[str, str]:
        code, body = _req(self.port, "POST", "/v1/auth/register", {
            "email": f"sse-{tag}-{os.urandom(2).hex()}@t.local",
            "password": "Sse#2027!test", "device_id": os.urandom(8).hex()})
        self.assertEqual(code, 200, body)
        return body["token"], body["account"]["id"]

    def _pair(self, ta: str, tb: str) -> None:
        pk = base64.b64encode(os.urandom(32)).decode()
        code, created = _req(self.port, "POST", "/v1/pair/code",
                             {"device_id": "sse_dev_a", "public_key": pk}, ta)
        self.assertEqual(code, 200, created)
        code, joined = _req(self.port, "POST", "/v1/pair/join",
                            {"code": created["code"], "device_id": "sse_dev_b", "public_key": pk}, tb)
        self.assertEqual(code, 200, joined)
        _req(self.port, "POST", "/v1/pair/confirm", {"confirmed": True}, ta)
        code, state = _req(self.port, "POST", "/v1/pair/confirm", {"confirmed": True}, tb)
        self.assertEqual(code, 200, state)
        code, st = _req(self.port, "GET", "/v1/pair/state", None, ta)
        self.assertEqual(st.get("status"), "active", st)

    def _send(self, token: str) -> None:
        code, body = _req(self.port, "POST", "/v1/envelopes", {
            "client_msg_id": os.urandom(16).hex(), "kind": "text", "schema_version": 1,
            "ciphertext": base64.b64encode(os.urandom(120)).decode(), "aad": "v1|x|y|text|z"}, token)
        self.assertEqual(code, 200, body)

    def test_logout_closes_stream_and_stops_events(self) -> None:
        ta, _ = self._register("a")
        tb, _ = self._register("b")
        self._pair(ta, tb)

        reader = _SseReader(self.port, ta)
        reader.start()
        self.assertTrue(reader.connected.wait(5), "SSE 连接未建立")

        # 基线：在线时能收到事件
        self._send(tb)
        deadline = time.time() + 5
        while time.time() < deadline and not reader.events:
            time.sleep(0.05)
        self.assertEqual(len(reader.events), 1, f"在线时应收到 1 条事件: {reader.events}")

        # 登出后：服务端应断开长连接，且后续事件不再推送
        code, _ = _req(self.port, "POST", "/v1/auth/logout", None, ta)
        self.assertEqual(code, 200)
        self._send(tb)
        self.assertTrue(reader.finished.wait(5), "登出后 SSE 连接未断开")
        self.assertEqual(len(reader.events), 1, f"登出后不应再收到事件: {reader.events}")
        self.assertIsNone(reader.error, f"读取异常: {reader.error!r}")


if __name__ == "__main__":
    unittest.main()
