# Copyright 2027 xiaoyu-hue and Aerie contributors
# SPDX-License-Identifier: Apache-2.0

"""接口层共享依赖。"""

from __future__ import annotations

import sqlite3
from collections.abc import Iterator

from fastapi import Depends, Header, HTTPException, Request

from aerie.config import Settings
from aerie.infrastructure.event_bus import EventBus
from aerie.infrastructure.sqlite import accounts


def get_settings(request: Request) -> Settings:
    return request.app.state.settings


def get_bus(request: Request) -> EventBus:
    return request.app.state.bus


def get_db(request: Request) -> Iterator[sqlite3.Connection]:
    conn = request.app.state.db.open()
    try:
        yield conn
    except Exception:
        conn.rollback()
        raise
    finally:
        conn.close()


def bearer_token(authorization: str | None = Header(default=None)) -> str:
    if not authorization or not authorization.startswith("Bearer "):
        raise HTTPException(status_code=401, detail="需要 Bearer 令牌")
    return authorization[7:].strip()


def get_current_account(
    conn: sqlite3.Connection = Depends(get_db),
    token: str = Depends(bearer_token),
) -> dict:
    session = accounts.find_session(conn, token)
    if session is None:
        raise HTTPException(status_code=401, detail="会话无效或已过期")
    account = accounts.find_account_by_id(conn, session["account_id"])
    if account is None or account["status"] != "active":
        raise HTTPException(status_code=401, detail="账号不可用")
    return {"id": account["id"], "email": account["email"], "device_id": session["device_id"]}
