# Copyright 2027 xiaoyu-hue
# SPDX-License-Identifier: Apache-2.0

"""配对接口。"""

from __future__ import annotations

import sqlite3

from fastapi import APIRouter, Depends
from pydantic import BaseModel, Field

from aerie.application import account_service, pair_service
from aerie.interfaces.deps import get_current_account, get_db

router = APIRouter(prefix="/v1/pair", tags=["pair"])


class CodeIn(BaseModel):
    device_id: str = Field(min_length=4, max_length=64)
    public_key: str = Field(min_length=40, max_length=64)


class JoinIn(CodeIn):
    code: str = Field(min_length=6, max_length=6)


class ConfirmIn(BaseModel):
    confirmed: bool


@router.post("/code")
def create_code(
    body: CodeIn,
    conn: sqlite3.Connection = Depends(get_db),
    account: dict = Depends(get_current_account),
) -> dict:
    return pair_service.create_code(conn, account["id"], body.device_id, body.public_key)


@router.post("/join")
def join_code(
    body: JoinIn,
    conn: sqlite3.Connection = Depends(get_db),
    account: dict = Depends(get_current_account),
) -> dict:
    return pair_service.join_code(
        conn, account["id"], body.code, body.device_id, body.public_key
    )


@router.get("/peer-key")
def peer_key(
    conn: sqlite3.Connection = Depends(get_db),
    account: dict = Depends(get_current_account),
) -> dict:
    return pair_service.peer_public_key(conn, account["id"])


@router.post("/confirm")
def confirm(
    body: ConfirmIn,
    conn: sqlite3.Connection = Depends(get_db),
    account: dict = Depends(get_current_account),
) -> dict:
    return pair_service.confirm(conn, account["id"], body.confirmed)


@router.get("/state")
def state(
    conn: sqlite3.Connection = Depends(get_db),
    account: dict = Depends(get_current_account),
) -> dict:
    return pair_service.state(conn, account["id"])


@router.delete("")
def dissolve(
    conn: sqlite3.Connection = Depends(get_db),
    account: dict = Depends(get_current_account),
) -> dict:
    """解除当前账号的配对关系；待确认的配对码一并取消，对方同时回到未配对。"""
    return account_service.dissolve_pair(conn, account["id"])
