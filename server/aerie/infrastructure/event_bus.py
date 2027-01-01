# Copyright 2027 xiaoyu-hue
# SPDX-License-Identifier: Apache-2.0

"""单进程内存事件总线，供 SSE 推送信封 ID。"""

from __future__ import annotations

import asyncio
from collections import defaultdict

MAX_SSE_CONNECTIONS_PER_ACCOUNT = 3
EVICT = object()


class EventBus:
    def __init__(self, max_per_account: int = MAX_SSE_CONNECTIONS_PER_ACCOUNT) -> None:
        self._subscribers: dict[
            str, list[tuple[asyncio.Queue, asyncio.AbstractEventLoop]]
        ] = defaultdict(list)
        self._max_per_account = max_per_account

    def subscribe(self, account_id: str) -> tuple[asyncio.Queue, asyncio.AbstractEventLoop]:
        queue: asyncio.Queue = asyncio.Queue(maxsize=64)
        loop = asyncio.get_running_loop()
        entries = self._subscribers[account_id]
        # 单账号并发连接超限时断开最旧的连接，防止长连接无限堆积
        while len(entries) >= self._max_per_account:
            old_queue, old_loop = entries.pop(0)
            if not old_loop.is_closed():
                old_loop.call_soon_threadsafe(self._put, old_queue, EVICT)
        entries.append((queue, loop))
        return queue, loop

    def unsubscribe(self, account_id: str, entry: tuple[asyncio.Queue, asyncio.AbstractEventLoop]) -> None:
        entries = self._subscribers.get(account_id)
        if entries is None:
            return
        if entry in entries:
            entries.remove(entry)
        if not entries:
            self._subscribers.pop(account_id, None)

    def publish(self, account_id: str, event: dict) -> None:
        kept = []
        for queue, loop in list(self._subscribers.get(account_id, ())):
            if loop.is_closed():
                continue
            kept.append((queue, loop))
            loop.call_soon_threadsafe(self._put, queue, event)
        if kept:
            self._subscribers[account_id] = kept
        elif account_id in self._subscribers:
            self._subscribers.pop(account_id, None)

    @staticmethod
    def _put(queue: asyncio.Queue, event) -> None:
        if queue.full():
            queue.get_nowait()
        queue.put_nowait(event)
