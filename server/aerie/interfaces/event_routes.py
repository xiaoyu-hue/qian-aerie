# Copyright 2027 xiaoyu-hue and Aerie contributors
# SPDX-License-Identifier: Apache-2.0

"""SSE 实时提醒：只推送信封 ID，不含内容；长连接期间不占用数据库连接。"""

from __future__ import annotations

import asyncio
import json

from fastapi import APIRouter, Depends, HTTPException, Request
from fastapi.responses import StreamingResponse

from aerie.infrastructure.sqlite import accounts
from aerie.interfaces.deps import bearer_token, get_bus

router = APIRouter(prefix="/v1", tags=["events"])


def _authenticate(request: Request, token: str) -> str:
    with request.app.state.db.connect() as conn:
        session = accounts.find_session(conn, token)
        if session is None:
            raise HTTPException(status_code=401, detail="会话无效或已过期")
        account = accounts.find_account_by_id(conn, session["account_id"])
        if account is None or account["status"] != "active":
            raise HTTPException(status_code=401, detail="账号不可用")
        return account["id"]


@router.get("/events")
async def events(
    request: Request,
    bus=Depends(get_bus),
    token: str = Depends(bearer_token),
) -> StreamingResponse:
    account_id = _authenticate(request, token)
    entry = bus.subscribe(account_id)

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
            bus.unsubscribe(account_id, entry)

    return StreamingResponse(
        stream(),
        media_type="text/event-stream",
        headers={"Cache-Control": "no-cache", "X-Accel-Buffering": "no"},
    )
