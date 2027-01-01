# Copyright 2027 xiaoyu-hue
# SPDX-License-Identifier: Apache-2.0

"""请求体上限中间件的流式单元测试（覆盖 chunked 与谎报 Content-Length）。"""

from __future__ import annotations

import asyncio
import json
import unittest

from aerie.interfaces.body_limit import MaxBodySizeMiddleware


class BodyLimitTest(unittest.TestCase):
    def _run(self, headers: list[tuple[bytes, bytes]], chunks: list[bytes], max_bytes: int = 16):
        called = []
        sent = []

        async def app(scope, receive, send):
            called.append(True)
            body = bytearray()
            while True:
                message = await receive()
                body.extend(message.get("body", b""))
                if not message.get("more_body", False):
                    break
            await send({"type": "http.response.start", "status": 200, "headers": []})
            await send({"type": "http.response.body", "body": b"{}"})

        middleware = MaxBodySizeMiddleware(app, max_bytes=max_bytes)
        scope = {"type": "http", "method": "POST", "path": "/v1/auth/login", "headers": headers}
        it = iter(chunks)

        async def receive():
            data = next(it, None)
            if data is None:
                return {"type": "http.request", "body": b"", "more_body": False}
            return {"type": "http.request", "body": data, "more_body": True}

        async def send(message):
            sent.append(message)

        asyncio.run(middleware(scope, receive, send))
        starts = [m for m in sent if m["type"] == "http.response.start"]
        bodies = [m for m in sent if m["type"] == "http.response.body"]
        return len(called), starts, bodies

    def test_content_length_precheck(self) -> None:
        called, starts, bodies = self._run([(b"content-length", b"100")], [b"x" * 100])
        self.assertEqual(called, 0)
        self.assertEqual(starts[0]["status"], 413)
        self.assertEqual(json.loads(bodies[0]["body"])["code"], "request_too_large")

    def test_chunked_without_content_length_is_capped(self) -> None:
        _called, starts, bodies = self._run([], [b"x" * 10, b"y" * 10, b"z" * 10])
        self.assertEqual(len(starts), 1)
        self.assertEqual(starts[0]["status"], 413)
        self.assertEqual(json.loads(bodies[0]["body"])["code"], "request_too_large")

    def test_lying_content_length_is_capped(self) -> None:
        _called, starts, bodies = self._run([(b"content-length", b"4")], [b"x" * 10, b"y" * 10])
        self.assertEqual(len(starts), 1)
        self.assertEqual(starts[0]["status"], 413)

    def test_normal_body_passes(self) -> None:
        called, starts, bodies = self._run([], [b"hello ", b"world"])
        self.assertEqual(called, 1)
        self.assertEqual(starts[0]["status"], 200)


if __name__ == "__main__":
    unittest.main()
