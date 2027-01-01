# Copyright 2027 xiaoyu-hue
# SPDX-License-Identifier: Apache-2.0

"""请求体大小上限中间件：按 Content-Length 预检，并按实际接收字节流式兜底。"""

from __future__ import annotations

import json


class BodyTooLarge(Exception):
    """接收流累计字节超过上限时由 limited_receive 抛出。"""


class MaxBodySizeMiddleware:
    def __init__(self, app, max_bytes: int) -> None:
        self.app = app
        self.max_bytes = max_bytes

    async def _reject(self, send) -> None:
        payload = json.dumps(
            {"code": "request_too_large", "message": "请求体过大"}, ensure_ascii=False
        ).encode("utf-8")
        await send(
            {
                "type": "http.response.start",
                "status": 413,
                "headers": [
                    (b"content-type", b"application/json; charset=utf-8"),
                    (b"content-length", str(len(payload)).encode("ascii")),
                ],
            }
        )
        await send({"type": "http.response.body", "body": payload})

    async def __call__(self, scope, receive, send) -> None:
        if scope["type"] != "http":
            await self.app(scope, receive, send)
            return
        length = None
        for name, value in scope.get("headers") or []:
            if name.lower() == b"content-length":
                try:
                    length = int(value.decode("ascii"))
                except (UnicodeDecodeError, ValueError):
                    length = None
                break
        if length is not None and length > self.max_bytes:
            await self._reject(send)
            return

        received = 0
        rejected = False

        async def limited_receive():
            nonlocal received, rejected
            message = await receive()
            if message["type"] == "http.request":
                received += len(message.get("body", b""))
                if received > self.max_bytes:
                    # FastAPI 会把 body 解析期抛出的 Exception 转成 400，
                    # 因此必须由中间件直接回 413，再抛异常终止读取，并屏蔽应用后续响应。
                    rejected = True
                    await self._reject(send)
                    raise BodyTooLarge()
            return message

        async def guarded_send(message) -> None:
            if not rejected:
                await send(message)

        try:
            await self.app(scope, limited_receive, guarded_send)
        except BodyTooLarge:
            if not rejected:
                await self._reject(send)
