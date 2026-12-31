# Copyright 2027 xiaoyu-hue and Aerie contributors
# SPDX-License-Identifier: Apache-2.0

"""账号接口。"""

from __future__ import annotations

import sqlite3

from fastapi import APIRouter, Depends
from pydantic import BaseModel, Field

from aerie.application import auth_service
from aerie.interfaces.deps import bearer_token, get_current_account, get_db

router = APIRouter(prefix="/v1/auth", tags=["auth"])


class RegisterIn(BaseModel):
    email: str
    password: str
    device_id: str = Field(min_length=4, max_length=64)


class LoginIn(BaseModel):
    email: str
    password: str
    device_id: str = Field(min_length=4, max_length=64)


class RefreshIn(BaseModel):
    device_id: str = Field(min_length=4, max_length=64)


@router.post("/register")
def register(body: RegisterIn, conn: sqlite3.Connection = Depends(get_db)) -> dict:
    return auth_service.register(conn, body.email, body.password, body.device_id)


@router.post("/login")
def login(body: LoginIn, conn: sqlite3.Connection = Depends(get_db)) -> dict:
    return auth_service.login(conn, body.email, body.password, body.device_id)


@router.post("/refresh")
def refresh(
    body: RefreshIn,
    conn: sqlite3.Connection = Depends(get_db),
    token: str = Depends(bearer_token),
    account: dict = Depends(get_current_account),
) -> dict:
    return auth_service.refresh(conn, account["id"], body.device_id, token)


@router.post("/logout")
def logout(
    conn: sqlite3.Connection = Depends(get_db),
    token: str = Depends(bearer_token),
) -> dict:
    auth_service.logout(conn, token)
    return {"ok": True}
