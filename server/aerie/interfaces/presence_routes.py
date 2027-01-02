# Copyright 2027 xiaoyu-hue
# SPDX-License-Identifier: Apache-2.0

"""位置状态接口：只传递密文，服务端不解析坐标。"""

from __future__ import annotations

import base64
import binascii
import sqlite3

from fastapi import APIRouter, Depends
from pydantic import BaseModel, Field

from aerie.application import presence_service
from aerie.application.envelope_service import EnvelopeError
from aerie.infrastructure.event_bus import EventBus
from aerie.interfaces.deps import get_bus, get_current_account, get_db

router = APIRouter(prefix="/v1/presence", tags=["presence"])


class PresenceIn(BaseModel):
    ciphertext: str = Field(min_length=4, max_length=4 * ((presence_service.MAX_PRESENCE_BYTES + 2) // 3))
    aad: str = Field(min_length=1, max_length=512)


@router.put("")
def submit(
    body: PresenceIn,
    conn: sqlite3.Connection = Depends(get_db),
    bus: EventBus = Depends(get_bus),
    account: dict = Depends(get_current_account),
) -> dict:
    try:
        raw = base64.b64decode(body.ciphertext, validate=True)
    except (binascii.Error, ValueError) as exc:
        raise EnvelopeError("invalid_ciphertext", "密文不是合法 Base64") from exc
    return presence_service.submit(conn, bus, account["id"], raw, body.aad)


@router.get("")
def latest(
    conn: sqlite3.Connection = Depends(get_db),
    account: dict = Depends(get_current_account),
) -> dict:
    return presence_service.latest(conn, account["id"])
