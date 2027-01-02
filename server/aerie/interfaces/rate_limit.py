# Copyright 2027 xiaoyu-hue
# SPDX-License-Identifier: Apache-2.0

"""轻量内存限流：登录/注册/配对按 IP，已认证读写接口按账号（无令牌回退 IP）。"""

from __future__ import annotations

import hashlib
import json
import time
from collections import defaultdict, deque

# (方法, 路径前缀, 窗口秒数, 窗口内最大请求数, 是否按账号)
RULES: tuple[tuple[str, str, int, int, bool], ...] = (
    ("POST", "/v1/auth/login", 60, 10, False),
    ("POST", "/v1/auth/register", 60, 10, False),
    ("POST", "/v1/auth/refresh", 60, 30, False),
    ("POST", "/v1/auth/logout", 60, 30, True),
    ("GET", "/v1/auth/challenge", 60, 60, False),
    ("POST", "/v1/pair/", 60, 30, False),
    ("DELETE", "/v1/pair", 60, 30, True),
    ("DELETE", "/v1/account/data", 60, 10, True),
    ("POST", "/v1/envelopes", 60, 120, True),
    ("GET", "/v1/envelopes", 60, 120, True),
    ("POST", "/v1/media", 60, 60, True),
    ("GET", "/v1/media", 60, 180, True),
    ("GET", "/v1/events", 60, 30, True),
    ("PUT", "/v1/presence", 60, 30, True),
    ("GET", "/v1/presence", 60, 120, True),
)


def _client_ip(scope) -> str:
    """只用连接层客户端地址，绝不自行解析 X-Forwarded-For。

    uvicorn 在 --proxy-headers 且来源命中 --forwarded-allow-ips（默认 127.0.0.1）
    时才会按受信任代理链重写 scope["client"]；直连请求里的伪造代理头会被忽略，
    因此客户端无法伪造 IP 绕过限流。
    """
    client = scope.get("client")
    return client[0] if client else "unknown"


def _account_key(scope) -> str | None:
    """从 Authorization 头取令牌哈希作为账号维度限流键（不落原文）。"""
    for name, value in scope.get("headers", ()):
        if name.lower() != b"authorization":
            continue
        text = value.decode("latin-1", "ignore").strip()
        if not text.startswith("Bearer "):
            return None
        token = text[7:].strip()
        if not token:
            return None
        return hashlib.sha256(token.encode("utf-8")).hexdigest()
    return None


class RateLimitMiddleware:
    def __init__(self, app) -> None:
        self.app = app
        self._hits: dict[tuple[str, str], deque[float]] = defaultdict(deque)

    def _limit_for(self, method: str, path: str) -> tuple[str, int, int, bool] | None:
        for rule_method, prefix, window, limit, by_account in RULES:
            if method == rule_method and path.startswith(prefix):
                return prefix, window, limit, by_account
        return None

    async def __call__(self, scope, receive, send) -> None:
        if scope["type"] != "http":
            await self.app(scope, receive, send)
            return
        rule = self._limit_for(scope.get("method", ""), scope.get("path", ""))
        if rule is None:
            await self.app(scope, receive, send)
            return
        prefix, window, limit, by_account = rule
        account = _account_key(scope) if by_account else None
        bucket = f"acct:{account}" if account else f"ip:{_client_ip(scope)}"
        now = time.monotonic()
        key = (bucket, prefix)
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
