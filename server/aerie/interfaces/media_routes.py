# Copyright 2027 xiaoyu-hue and Aerie contributors
# SPDX-License-Identifier: Apache-2.0

"""密文文件 HTTP 接口。只接收与返回二进制字节，不推断文件类型。"""

from __future__ import annotations

import sqlite3

from fastapi import APIRouter, Depends, Header, Request, Response

from aerie.application import media_service
from aerie.config import Settings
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
    data = await request.body()
    return media_service.upload(conn, settings.blob_dir, account["id"], x_client_msg_id, data)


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
