# Copyright 2027 xiaoyu-hue
# SPDX-License-Identifier: Apache-2.0

"""认证围栏测试：注册门禁（邀请码/关闭）与 PoW 人机验证。"""

from __future__ import annotations

import base64
import json
import os
import socket
import tempfile
import threading
import time
import unittest
import urllib.error
import urllib.request
from pathlib import Path

import altcha
import uvicorn

from aerie.main import create_app

POW_SECRET = "test-pow-secret-0123456789abcdef"
INVITE_CODE = "invite-2027-ok"


def _free_port() -> int:
    with socket.socket() as sock:
        sock.bind(("127.0.0.1", 0))
        return sock.getsockname()[1]


def _post(port: int, path: str, body: dict) -> tuple[int, dict]:
    req = urllib.request.Request(
        f"http://127.0.0.1:{port}{path}",
        data=json.dumps(body).encode(),
        headers={"Content-Type": "application/json"},
        method="POST",
    )
    try:
        with urllib.request.urlopen(req, timeout=15) as resp:
            return resp.status, json.loads(resp.read().decode())
    except urllib.error.HTTPError as e:
        return e.code, json.loads(e.read().decode())


def _get(port: int, path: str) -> tuple[int, dict]:
    try:
        with urllib.request.urlopen(f"http://127.0.0.1:{port}{path}", timeout=15) as resp:
            return resp.status, json.loads(resp.read().decode())
    except urllib.error.HTTPError as e:
        return e.code, json.loads(e.read().decode())


class _ServerCase(unittest.TestCase):
    env: dict[str, str] = {}
    _saved: dict[str, str | None] = {}

    @classmethod
    def setUpClass(cls) -> None:
        cls.tmp = tempfile.TemporaryDirectory()
        base = Path(cls.tmp.name)
        cls._saved = {}
        env = {
            "AERIE_DB": str(base / "aerie.db"),
            "AERIE_BLOB_DIR": str(base / "blob"),
            "AERIE_LOG_DIR": str(base / "logs"),
            "AERIE_RATE_LIMIT_ENABLED": "0",
            **cls.env,
        }
        for k, v in env.items():
            cls._saved[k] = os.environ.get(k)
            os.environ[k] = v
        cls.port = _free_port()
        cls.server = uvicorn.Server(
            uvicorn.Config(create_app(), host="127.0.0.1", port=cls.port, log_level="error")
        )
        cls.thread = threading.Thread(target=cls.server.run, daemon=True)
        cls.thread.start()
        deadline = time.time() + 15
        while time.time() < deadline:
            try:
                urllib.request.urlopen(f"http://127.0.0.1:{cls.port}/v1/health", timeout=1)
                break
            except Exception:
                time.sleep(0.2)

    @classmethod
    def tearDownClass(cls) -> None:
        cls.server.should_exit = True
        cls.thread.join(timeout=5)
        for k, v in cls._saved.items():
            if v is None:
                os.environ.pop(k, None)
            else:
                os.environ[k] = v
        cls.tmp.cleanup()


class InviteModeTests(_ServerCase):
    env = {"AERIE_REGISTRATION_MODE": "invite", "AERIE_INVITE_CODE": INVITE_CODE}

    def test_missing_invite_rejected(self) -> None:
        code, body = _post(self.port, "/v1/auth/register", {
            "email": "inv1@t.local", "password": "Pw#2027!inv", "device_id": "invdev01"})
        self.assertEqual(code, 403)
        self.assertEqual(body["code"], "invalid_invite")

    def test_wrong_invite_rejected(self) -> None:
        code, body = _post(self.port, "/v1/auth/register", {
            "email": "inv2@t.local", "password": "Pw#2027!inv", "device_id": "invdev02",
            "invite_code": "wrong-code-0000"})
        self.assertEqual(code, 403)
        self.assertEqual(body["code"], "invalid_invite")

    def test_correct_invite_accepted(self) -> None:
        code, body = _post(self.port, "/v1/auth/register", {
            "email": "inv3@t.local", "password": "Pw#2027!inv", "device_id": "invdev03",
            "invite_code": INVITE_CODE})
        self.assertEqual(code, 200, body)
        self.assertIn("token", body)


class ClosedModeTests(_ServerCase):
    env = {"AERIE_REGISTRATION_MODE": "closed"}

    def test_registration_closed(self) -> None:
        code, body = _post(self.port, "/v1/auth/register", {
            "email": "cl1@t.local", "password": "Pw#2027!clo", "device_id": "clodev01"})
        self.assertEqual(code, 403)
        self.assertEqual(body["code"], "registration_closed")


class PowModeTests(_ServerCase):
    env = {"AERIE_POW_ENABLED": "1", "AERIE_POW_SECRET": POW_SECRET}

    def _solve(self) -> str:
        code, challenge = _get(self.port, "/v1/auth/challenge")
        self.assertEqual(code, 200, challenge)
        ch = altcha.Challenge.from_dict(challenge)
        solution = altcha.solve_challenge(ch)
        self.assertIsNotNone(solution)
        return altcha.Payload(ch, solution).to_base64()

    def test_challenge_issued(self) -> None:
        code, challenge = _get(self.port, "/v1/auth/challenge")
        self.assertEqual(code, 200)
        self.assertIn("parameters", challenge)
        self.assertIn("signature", challenge)
        self.assertEqual(challenge["parameters"]["algorithm"], "SHA-256")
        self.assertIn("nonce", challenge["parameters"])

    def test_register_without_pow_rejected(self) -> None:
        code, body = _post(self.port, "/v1/auth/register", {
            "email": "pow1@t.local", "password": "Pw#2027!pow", "device_id": "powdev01"})
        self.assertEqual(code, 403)
        self.assertEqual(body["code"], "pow_required")

    def test_register_with_valid_pow_accepted(self) -> None:
        payload = self._solve()
        code, body = _post(self.port, "/v1/auth/register", {
            "email": "pow2@t.local", "password": "Pw#2027!pow", "device_id": "powdev02",
            "altcha": payload})
        self.assertEqual(code, 200, body)

    def test_replayed_payload_rejected(self) -> None:
        payload = self._solve()
        code, _ = _post(self.port, "/v1/auth/register", {
            "email": "pow3@t.local", "password": "Pw#2027!pow", "device_id": "powdev03",
            "altcha": payload})
        self.assertEqual(code, 200)
        code2, body2 = _post(self.port, "/v1/auth/login", {
            "email": "pow3@t.local", "password": "Pw#2027!pow", "device_id": "powdev03",
            "altcha": payload})
        self.assertEqual(code2, 403)
        self.assertEqual(body2["code"], "pow_invalid")

    def test_tampered_payload_rejected(self) -> None:
        payload = self._solve()
        raw = json.loads(base64.b64decode(payload))
        raw["challenge"]["signature"] = "0" * 64
        forged = base64.b64encode(json.dumps(raw).encode()).decode()
        code, body = _post(self.port, "/v1/auth/register", {
            "email": "pow4@t.local", "password": "Pw#2027!pow", "device_id": "powdev04",
            "altcha": forged})
        self.assertEqual(code, 403)
        self.assertEqual(body["code"], "pow_invalid")

    def test_login_requires_pow_too(self) -> None:
        code, body = _post(self.port, "/v1/auth/login", {
            "email": "nobody@t.local", "password": "Pw#2027!pow", "device_id": "powdev05"})
        self.assertEqual(code, 403)
        self.assertEqual(body["code"], "pow_required")


class DefaultModeTests(_ServerCase):
    env = {}

    def test_challenge_disabled_by_default(self) -> None:
        code, body = _get(self.port, "/v1/auth/challenge")
        self.assertEqual(code, 404)
        self.assertEqual(body["code"], "pow_disabled")

    def test_open_registration_still_works(self) -> None:
        code, body = _post(self.port, "/v1/auth/register", {
            "email": "open1@t.local", "password": "Pw#2027!opn", "device_id": "opndev01"})
        self.assertEqual(code, 200, body)


class ConfigValidationTests(unittest.TestCase):
    def test_invite_mode_requires_long_code(self) -> None:
        from aerie.config import Settings
        saved = os.environ.get("AERIE_REGISTRATION_MODE"), os.environ.get("AERIE_INVITE_CODE")
        try:
            os.environ["AERIE_REGISTRATION_MODE"] = "invite"
            os.environ["AERIE_INVITE_CODE"] = "short"
            with self.assertRaises(ValueError):
                Settings.from_env()
        finally:
            for k, v in zip(("AERIE_REGISTRATION_MODE", "AERIE_INVITE_CODE"), saved):
                if v is None:
                    os.environ.pop(k, None)
                else:
                    os.environ[k] = v

    def test_pow_requires_secret(self) -> None:
        from aerie.config import Settings
        saved = os.environ.get("AERIE_POW_ENABLED"), os.environ.get("AERIE_POW_SECRET")
        try:
            os.environ["AERIE_POW_ENABLED"] = "1"
            os.environ["AERIE_POW_SECRET"] = "short"
            with self.assertRaises(ValueError):
                Settings.from_env()
        finally:
            for k, v in zip(("AERIE_POW_ENABLED", "AERIE_POW_SECRET"), saved):
                if v is None:
                    os.environ.pop(k, None)
                else:
                    os.environ[k] = v


if __name__ == "__main__":
    unittest.main()
