# Copyright 2027 xiaoyu-hue
# SPDX-License-Identifier: Apache-2.0

"""账号接口。"""

from __future__ import annotations

import sqlite3

from fastapi import APIRouter, Depends, Request
from pydantic import BaseModel, Field

from aerie.application import auth_service
from aerie.application.auth_service import AuthError
from aerie.infrastructure.security import constant_time_eq
from aerie.interfaces.deps import bearer_token, get_current_account, get_db

router = APIRouter(prefix="/v1/auth", tags=["auth"])


class RegisterIn(BaseModel):
    email: str
    password: str
    device_id: str = Field(min_length=4, max_length=64)
    invite_code: str | None = None
    altcha: str | None = None


class LoginIn(BaseModel):
    email: str
    password: str
    device_id: str = Field(min_length=4, max_length=64)
    altcha: str | None = None


class RefreshIn(BaseModel):
    device_id: str = Field(min_length=4, max_length=64)


def _guard_request(request: Request, invite_code: str | None, altcha_payload: str | None, is_register: bool) -> None:
    """认证围栏：PoW 人机验证（开关开启时）与注册门禁（关闭/邀请码）。"""
    settings = request.app.state.settings
    if settings.pow_enabled:
        guard = getattr(request.app.state, "pow_guard", None)
        if not altcha_payload:
            raise AuthError("pow_required", "需要完成人机验证", 403)
        if guard is None or not guard.verify_and_consume(altcha_payload):
            raise AuthError("pow_invalid", "人机验证未通过或已过期，请重试", 403)
    if is_register:
        if settings.registration_mode == "closed":
            raise AuthError("registration_closed", "注册已关闭", 403)
        if settings.registration_mode == "invite":
            provided = (invite_code or "").strip()
            if not provided or not constant_time_eq(provided, settings.invite_code):
                raise AuthError("invalid_invite", "邀请码无效", 403)


@router.get("/challenge")
def challenge(request: Request) -> dict:
    guard = getattr(request.app.state, "pow_guard", None)
    if guard is None:
        raise AuthError("pow_disabled", "未启用工作量证明", 404)
    return guard.new_challenge()


@router.post("/register")
def register(body: RegisterIn, request: Request, conn: sqlite3.Connection = Depends(get_db)) -> dict:
    _guard_request(request, body.invite_code, body.altcha, is_register=True)
    return auth_service.register(conn, body.email, body.password, body.device_id)


@router.post("/login")
def login(body: LoginIn, request: Request, conn: sqlite3.Connection = Depends(get_db)) -> dict:
    _guard_request(request, None, body.altcha, is_register=False)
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
