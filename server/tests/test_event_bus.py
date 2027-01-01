# Copyright 2027 xiaoyu-hue
# SPDX-License-Identifier: Apache-2.0

"""事件总线单元测试：订阅、发布、退订、满载与跨账号隔离。

注意：EventBus.publish 通过订阅时捕获的事件循环投递事件（call_soon_threadsafe），
事件只在那个循环运行时才真正入队。因此订阅、发布与消费必须在同一个运行中的
loop 内完成，否则 queue.get() 会永久阻塞。
"""

from __future__ import annotations

import asyncio
import unittest

from aerie.infrastructure.event_bus import EventBus


class EventBusTests(unittest.TestCase):
    def _run(self, coro):
        return asyncio.new_event_loop().run_until_complete(coro)

    def test_publish_reaches_subscriber(self) -> None:
        bus = EventBus()

        async def scenario():
            queue, loop = bus.subscribe("a")
            bus.publish("a", {"id": "e1"})
            return loop, await asyncio.wait_for(queue.get(), timeout=2)

        _, event = self._run(scenario())
        self.assertEqual(event, {"id": "e1"})

    def test_cross_account_isolation(self) -> None:
        bus = EventBus()

        async def scenario():
            qa, _ = bus.subscribe("a")
            qb, _ = bus.subscribe("b")
            bus.publish("a", {"id": "only-a"})
            first = await asyncio.wait_for(qa.get(), timeout=2)
            try:
                leaked = await asyncio.wait_for(qb.get(), timeout=0.3)
            except asyncio.TimeoutError:
                leaked = None
            return first, leaked

        first, leaked = self._run(scenario())
        self.assertEqual(first, {"id": "only-a"})
        self.assertIsNone(leaked)

    def test_multiple_subscribers_all_receive(self) -> None:
        bus = EventBus()

        async def scenario():
            q1, _ = bus.subscribe("a")
            q2, _ = bus.subscribe("a")
            bus.publish("a", {"id": "fanout"})
            return (
                await asyncio.wait_for(q1.get(), timeout=2),
                await asyncio.wait_for(q2.get(), timeout=2),
            )

        e1, e2 = self._run(scenario())
        self.assertEqual(e1, {"id": "fanout"})
        self.assertEqual(e2, {"id": "fanout"})

    def test_unsubscribe_stops_delivery(self) -> None:
        bus = EventBus()

        async def scenario():
            queue, loop = bus.subscribe("a")
            bus.unsubscribe("a", (queue, loop))
            self.assertNotIn("a", bus._subscribers)
            bus.publish("a", {"id": "dropped"})
            try:
                return await asyncio.wait_for(queue.get(), timeout=0.3)
            except asyncio.TimeoutError:
                return None

        self.assertIsNone(self._run(scenario()))

    def test_full_queue_drops_oldest_not_block(self) -> None:
        bus = EventBus()

        async def scenario():
            queue, _ = bus.subscribe("a")  # maxsize=64
            for i in range(70):
                bus.publish("a", {"i": i})
            # 等待所有 call_soon_threadsafe 排空
            await asyncio.sleep(0.1)
            results = []
            while not queue.empty():
                results.append(await asyncio.wait_for(queue.get(), timeout=2))
            return results, queue.qsize()

        results, _ = self._run(scenario())
        self.assertEqual(len(results), 64)
        self.assertEqual(results[0], {"i": 6})  # 最旧的 6 条被丢弃

    def test_closed_loop_subscriber_pruned(self) -> None:
        bus = EventBus()
        # 手工塞入一个已关闭 loop 的订阅者，验证发布时静默清理
        dead_loop = asyncio.new_event_loop()
        dead_loop.close()
        bus._subscribers["a"].add((asyncio.Queue(maxsize=64), dead_loop))
        bus.publish("a", {"id": "x"})  # 不应抛异常
        self.assertEqual(bus._subscribers.get("a", set()), set())  # 闭 loop 订阅条目已清理

    def test_publish_without_subscribers_is_noop(self) -> None:
        bus = EventBus()
        bus.publish("nobody", {"id": "x"})  # 不应抛异常


if __name__ == "__main__":
    unittest.main()
