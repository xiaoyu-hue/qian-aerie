# Copyright 2027 xiaoyu-hue
# SPDX-License-Identifier: Apache-2.0

"""内存限流中间件的直接单元测试。"""

from __future__ import annotations

import asyncio
import json
import unittest

from aerie.interfaces.rate_limit import RateLimitMiddleware


class RateLimitTest(unittest.TestCase):
    def _call(
        self, middleware: RateLimitMiddleware, path: str, ip: str, times: int
    ) -> tuple[int, list[dict]]:
        called: list[str] = []
        sent: list[dict] = []

        async def app(scope, receive, send) -> None:
            called.append(scope["path"])
            await send({"type": "http.response.start", "status": 200, "headers": []})
            await send({"type": "http.response.body", "body": b"{}"})

        middleware.app = app

        async def receive():
            return {"type": "http.request", "body": b"", "more_body": False}

        async def send(message) -> None:
            sent.append(message)

        scope = {
            "type": "http",
            "method": "POST",
            "path": path,
            "headers": [(b"x-forwarded-for", b"10.9.9.9")],  # 伪造头应被忽略
            "client": (ip, 1234),
        }

        async def run() -> None:
            for _ in range(times):
                await middleware(scope, receive, send)

        asyncio.run(run())
        starts = [message for message in sent if message["type"] == "http.response.start"]
        return len(called), starts

    def test_login_is_limited_after_ten_attempts(self) -> None:
        middleware = RateLimitMiddleware(None)
        passed, sent = self._call(middleware, "/v1/auth/login", "203.0.113.9", 11)
        self.assertEqual(passed, 10)
        self.assertEqual(sent[-1]["status"], 429)
        bodies = self._call(middleware, "/v1/auth/login", "203.0.113.9", 1)
        self.assertEqual(bodies[0], 0)
        other = self._call(middleware, "/v1/auth/login", "203.0.113.10", 1)
        self.assertEqual(other[0], 1)

    def test_rate_limited_response_body_is_json(self) -> None:
        middleware = RateLimitMiddleware(None)
        called: list[str] = []
        sent: list[dict] = []

        async def app(scope, receive, send) -> None:
            called.append(scope["path"])

        middleware.app = app

        async def receive():
            return {"type": "http.request", "body": b"", "more_body": False}

        async def send(message) -> None:
            sent.append(message)

        scope = {
            "type": "http",
            "method": "POST",
            "path": "/v1/pair/join",
            "headers": [(b"x-forwarded-for", b"198.51.100.99")],
            "client": ("198.51.100.7", 1234),
        }

        async def run() -> None:
            for _ in range(31):
                await middleware(scope, receive, send)

        asyncio.run(run())
        self.assertEqual(len(called), 30)
        rejected = [m for m in sent if m["type"] == "http.response.body"]
        self.assertEqual(len(rejected), 1)
        body = json.loads(rejected[0]["body"].decode("utf-8"))
        self.assertEqual(body["code"], "rate_limited")

    def test_forged_x_forwarded_for_cannot_bypass(self) -> None:
        """同一真实 IP 不断伪造代理头，仍必须触发 429。"""
        middleware = RateLimitMiddleware(None)
        called = 0
        statuses: list[int] = []

        async def app(scope, receive, send) -> None:
            nonlocal called
            called += 1
            await send({"type": "http.response.start", "status": 200, "headers": []})
            await send({"type": "http.response.body", "body": b"{}"})

        middleware.app = app

        async def receive():
            return {"type": "http.request", "body": b"", "more_body": False}

        async def send(message) -> None:
            if message["type"] == "http.response.start":
                statuses.append(message["status"])

        async def run() -> None:
            for i in range(12):
                scope = {
                    "type": "http",
                    "method": "POST",
                    "path": "/v1/auth/login",
                    "headers": [(b"x-forwarded-for", f"10.9.9.{i}".encode("ascii"))],
                    "client": ("203.0.113.55", 4321),
                }
                await middleware(scope, receive, send)

        asyncio.run(run())
        self.assertEqual(called, 10)
        self.assertEqual(statuses[-1], 429)

    def test_write_endpoints_are_limited_per_account(self) -> None:
        middleware = RateLimitMiddleware(None)
        code, statuses = self._raw_call(
            middleware, "POST", "/v1/envelopes", "203.0.113.20", "token-a", 121,
        )
        self.assertEqual(code, 120)
        self.assertEqual(statuses[-1], 429)
        # 同一 IP 的另一账号不受影响
        code_b, _ = self._raw_call(
            middleware, "POST", "/v1/envelopes", "203.0.113.20", "token-b", 1,
        )
        self.assertEqual(code_b, 1)

    def test_challenge_get_is_limited(self) -> None:
        middleware = RateLimitMiddleware(None)
        code, statuses = self._raw_call(
            middleware, "GET", "/v1/auth/challenge", "203.0.113.21", None, 61,
        )
        self.assertEqual(code, 60)
        self.assertEqual(statuses[-1], 429)

    def _raw_call(
        self, middleware: RateLimitMiddleware, method: str, path: str,
        ip: str, token: str | None, times: int,
    ) -> tuple[int, list[int]]:
        called = 0
        statuses: list[int] = []
        headers = [(b"authorization", f"Bearer {token}".encode("ascii"))] if token else []

        async def app(scope, receive, send) -> None:
            nonlocal called
            called += 1
            await send({"type": "http.response.start", "status": 200, "headers": []})
            await send({"type": "http.response.body", "body": b"{}"})

        middleware.app = app

        async def receive():
            return {"type": "http.request", "body": b"", "more_body": False}

        async def send(message) -> None:
            if message["type"] == "http.response.start":
                statuses.append(message["status"])

        scope = {
            "type": "http", "method": method, "path": path,
            "headers": headers, "client": (ip, 1234),
        }

        async def run() -> None:
            for _ in range(times):
                await middleware(scope, receive, send)

        asyncio.run(run())
        return called, statuses


if __name__ == "__main__":
    unittest.main()
