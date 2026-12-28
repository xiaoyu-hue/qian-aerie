"""SSE 实时提醒：只推送信封 ID，不含内容。"""

from __future__ import annotations

import asyncio
import json

from fastapi import APIRouter, Depends, Request
from fastapi.responses import StreamingResponse

from aerie.interfaces.deps import get_bus, get_current_account

router = APIRouter(prefix="/v1", tags=["events"])


@router.get("/events")
async def events(
    request: Request,
    bus=Depends(get_bus),
    account: dict = Depends(get_current_account),
) -> StreamingResponse:
    entry = bus.subscribe(account["id"])

    async def stream():
        queue, _loop = entry
        try:
            yield ": connected\n\n"
            while True:
                if await request.is_disconnected():
                    break
                try:
                    event = await asyncio.wait_for(queue.get(), timeout=20)
                    yield f"data: {json.dumps(event)}\n\n"
                except asyncio.TimeoutError:
                    yield ": keepalive\n\n"
        finally:
            bus.unsubscribe(account["id"], entry)

    return StreamingResponse(
        stream(),
        media_type="text/event-stream",
        headers={"Cache-Control": "no-cache", "X-Accel-Buffering": "no"},
    )
