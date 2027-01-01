# Copyright 2027 xiaoyu-hue
# SPDX-License-Identifier: Apache-2.0

"""工作量证明人机验证（ALTCHA v2 协议，MIT 生态，无第三方追踪）。

协议（与 altcha-org/altcha-lib-py 对齐）：
- 服务端用 HMAC 签名发放挑战（algorithm/cost/salt/nonce/keyPrefix/expiry）；
- 客户端穷举 counter，使派生密钥前缀符合 keyPrefix，回传 base64 JSON payload；
- 服务端验证签名、过期与解，并按 nonce 单次消费防重放。
"""

from __future__ import annotations

import base64
import datetime
import json
import threading
import time
from collections import OrderedDict

import altcha

CHALLENGE_TTL_SECONDS = 300
ALGORITHM = "SHA-256"
DEFAULT_COST = 5000
MAX_USED_NONCES = 4096


class PowGuard:
    def __init__(self, secret: str, cost: int = DEFAULT_COST, ttl: int = CHALLENGE_TTL_SECONDS) -> None:
        if len(secret) < 16:
            raise ValueError("PoW 密钥长度至少 16 位")
        self._secret = secret
        self._cost = cost
        self._ttl = ttl
        self._used: OrderedDict[str, float] = OrderedDict()
        self._lock = threading.Lock()

    def new_challenge(self) -> dict:
        challenge = altcha.create_challenge(
            algorithm=ALGORITHM,
            cost=self._cost,
            expires_at=datetime.datetime.now(datetime.timezone.utc)
            + datetime.timedelta(seconds=self._ttl),
            hmac_secret=self._secret,
        )
        return challenge.to_dict()

    def verify_and_consume(self, payload: str) -> bool:
        if not isinstance(payload, str) or not payload or len(payload) > 16_384:
            return False
        try:
            result = altcha.verify_solution(payload, self._secret)
        except Exception:
            return False
        if not result.verified or result.expired:
            return False
        nonce = self._nonce_of(payload)
        if not nonce:
            return False
        now = time.time()
        with self._lock:
            self._prune(now)
            if nonce in self._used:
                return False
            self._used[nonce] = now + self._ttl
            if len(self._used) > MAX_USED_NONCES:
                self._used.popitem(last=False)
        return True

    def _prune(self, now: float) -> None:
        while self._used:
            oldest_key, expire_at = next(iter(self._used.items()))
            if expire_at <= now:
                self._used.popitem(last=False)
            else:
                break

    @staticmethod
    def _nonce_of(payload: str) -> str | None:
        try:
            data = json.loads(base64.b64decode(payload).decode("utf-8"))
            nonce = data["challenge"]["parameters"]["nonce"]
            return nonce if isinstance(nonce, str) and nonce else None
        except Exception:
            return None
