# Copyright 2027 xiaoyu-hue
# SPDX-License-Identifier: Apache-2.0

"""密文文件 HTTP 接口。只接收与返回二进制字节，不推断文件类型。"""

from __future__ import annotations

import sqlite3

from fastapi import APIRouter, Depends, Header, Request, Response
from starlette.concurrency import run_in_threadpool

from aerie.application import media_service
from aerie.config import Settings
from aerie.domain.rules import MAX_MEDIA_BYTES
from aerie.interfaces.deps import get_current_account, get_db, get_settings

router = APIRouter(prefix="/v1/media", tags=["media"])


@router.post("")
async def upload(
    request: Request,
    x_client_msg_id: str = Header(min_length=16, max_length=64),
    conn: sqlite3.Connection = Depends(get_db),
    account: dict = Depends(get_current_account),
    settings: Settings = Depends(get_settings),
) -> dict:
    chunks = bytearray()
    async for chunk in request.stream():
        chunks.extend(chunk)
        if len(chunks) > MAX_MEDIA_BYTES:
            raise media_service.MediaError("invalid_size", "密文文件为空或超过 2 MB 上限")
    return await run_in_threadpool(
        media_service.upload,
        conn,
        settings.blob_dir,
        account["id"],
        x_client_msg_id,
        bytes(chunks),
        settings.max_total_media_bytes,
    )


@router.get("/{media_id}")
def download(
    media_id: str,
    conn: sqlite3.Connection = Depends(get_db),
    account: dict = Depends(get_current_account),
    settings: Settings = Depends(get_settings),
) -> Response:
    data = media_service.download(conn, settings.blob_dir, account["id"], media_id)
    return Response(
        content=data,
        media_type="application/octet-stream",
        headers={"Cache-Control": "no-store"},
    )
