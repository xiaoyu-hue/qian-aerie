# Copyright 2027 xiaoyu-hue and Aerie contributors
# SPDX-License-Identifier: Apache-2.0

"""单进程内存事件总线，供 SSE 推送信封 ID。"""

from __future__ import annotations

import asyncio
from collections import defaultdict


class EventBus:
    def __init__(self) -> None:
        self._subscribers: dict[str, set[tuple[asyncio.Queue, asyncio.AbstractEventLoop]]] = defaultdict(set)

    def subscribe(self, account_id: str) -> tuple[asyncio.Queue, asyncio.AbstractEventLoop]:
        queue: asyncio.Queue = asyncio.Queue(maxsize=64)
        loop = asyncio.get_running_loop()
        self._subscribers[account_id].add((queue, loop))
        return queue, loop

    def unsubscribe(self, account_id: str, entry: tuple[asyncio.Queue, asyncio.AbstractEventLoop]) -> None:
        self._subscribers[account_id].discard(entry)
        if not self._subscribers[account_id]:
            self._subscribers.pop(account_id, None)

    def publish(self, account_id: str, event: dict) -> None:
        for queue, loop in list(self._subscribers.get(account_id, ())):
            if loop.is_closed():
                self._subscribers[account_id].discard((queue, loop))
                continue
            loop.call_soon_threadsafe(self._put, queue, event)

    @staticmethod
    def _put(queue: asyncio.Queue, event: dict) -> None:
        if queue.full():
            queue.get_nowait()
        queue.put_nowait(event)
