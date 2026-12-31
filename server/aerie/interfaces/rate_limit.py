# Copyright 2027 xiaoyu-hue
# SPDX-License-Identifier: Apache-2.0

"""按客户端 IP 的轻量内存限流：保护登录、注册与配对接口。"""

from __future__ import annotations

import json
import time
from collections import defaultdict, deque

# prefix -> (窗口秒数, 窗口内最大请求数)
RULES: tuple[tuple[str, int, int], ...] = (
    ("/v1/auth/login", 60, 10),
    ("/v1/auth/register", 60, 10),
    ("/v1/auth/refresh", 60, 30),
    ("/v1/pair/", 60, 30),
)


def _client_ip(scope) -> str:
    for name, value in scope.get("headers") or []:
        if name.lower() == b"x-forwarded-for":
            parts = [part.strip() for part in value.decode("latin-1").split(",") if part.strip()]
            if parts:
                return parts[-1]
    client = scope.get("client")
    return client[0] if client else "unknown"


class RateLimitMiddleware:
    def __init__(self, app) -> None:
        self.app = app
        self._hits: dict[tuple[str, str], deque[float]] = defaultdict(deque)

    def _limit_for(self, path: str) -> tuple[str, int, int] | None:
        for prefix, window, limit in RULES:
            if path.startswith(prefix):
                return prefix, window, limit
        return None

    async def __call__(self, scope, receive, send) -> None:
        if scope["type"] != "http" or scope.get("method") != "POST":
            await self.app(scope, receive, send)
            return
        rule = self._limit_for(scope.get("path", ""))
        if rule is None:
            await self.app(scope, receive, send)
            return
        prefix, window, limit = rule
        now = time.monotonic()
        key = (_client_ip(scope), prefix)
        hits = self._hits[key]
        while hits and hits[0] <= now - window:
            hits.popleft()
        if len(hits) >= limit:
            payload = json.dumps(
                {"code": "rate_limited", "message": "请求过于频繁，请稍后再试"},
                ensure_ascii=False,
            ).encode("utf-8")
            await send(
                {
                    "type": "http.response.start",
                    "status": 429,
                    "headers": [
                        (b"content-type", b"application/json; charset=utf-8"),
                        (b"content-length", str(len(payload)).encode("ascii")),
                        (b"retry-after", str(window).encode("ascii")),
                    ],
                }
            )
            await send({"type": "http.response.body", "body": payload})
            return
        hits.append(now)
        if len(self._hits) > 4096:
            self._prune(now)
        await self.app(scope, receive, send)

    def _prune(self, now: float) -> None:
        stale = [key for key, hits in self._hits.items() if not hits or hits[-1] <= now - 60]
        for key in stale:
            self._hits.pop(key, None)
