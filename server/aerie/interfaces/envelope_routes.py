# Copyright 2027 xiaoyu-hue
# SPDX-License-Identifier: Apache-2.0

"""密文信封接口。"""

from __future__ import annotations

import base64
import binascii
import sqlite3

from fastapi import APIRouter, Depends, Query
from pydantic import BaseModel, Field

from aerie.application import envelope_service
from aerie.domain.rules import MAX_ENVELOPE_B64_CHARS
from aerie.interfaces.deps import get_bus, get_current_account, get_db

router = APIRouter(prefix="/v1/envelopes", tags=["envelopes"])


class EnvelopeIn(BaseModel):
    client_msg_id: str = Field(min_length=16, max_length=64)
    kind: str = Field(min_length=1, max_length=16)
    schema_version: int = 1
    ciphertext: str = Field(min_length=4, max_length=MAX_ENVELOPE_B64_CHARS)
    self_ciphertext: str | None = Field(
        default=None, max_length=MAX_ENVELOPE_B64_CHARS
    )
    aad: str = Field(min_length=1, max_length=512)


@router.post("")
def submit(
    body: EnvelopeIn,
    conn: sqlite3.Connection = Depends(get_db),
    bus=Depends(get_bus),
    account: dict = Depends(get_current_account),
) -> dict:
    try:
        raw = base64.b64decode(body.ciphertext, validate=True)
        self_raw = (
            base64.b64decode(body.self_ciphertext, validate=True)
            if body.self_ciphertext is not None
            else None
        )
    except (binascii.Error, ValueError) as exc:
        raise envelope_service.EnvelopeError("invalid_ciphertext", "密文不是合法 Base64") from exc
    return envelope_service.submit(
        conn,
        bus,
        account["id"],
        {
            "client_msg_id": body.client_msg_id,
            "kind": body.kind,
            "schema_version": body.schema_version,
            "ciphertext": raw,
            "self_ciphertext": self_raw,
            "aad": body.aad,
        },
    )


@router.get("")
def pull(
    since: int = Query(default=0, ge=0),
    limit: int = Query(default=100, ge=1, le=200),
    conn: sqlite3.Connection = Depends(get_db),
    account: dict = Depends(get_current_account),
) -> dict:
    result = envelope_service.pull(conn, account["id"], since, limit)
    items = result["envelopes"]
    for item in items:
        item["ciphertext"] = base64.b64encode(item["ciphertext"]).decode("ascii")
        own = item.get("self_ciphertext")
        item["self_ciphertext"] = base64.b64encode(own).decode("ascii") if own else ""
    return result
