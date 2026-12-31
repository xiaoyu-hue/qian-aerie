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
            "headers": [(b"x-forwarded-for", ip.encode("ascii"))],
            "client": ("127.0.0.1", 1234),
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
            "headers": [(b"x-forwarded-for", b"198.51.100.7")],
            "client": ("127.0.0.1", 1234),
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


if __name__ == "__main__":
    unittest.main()
