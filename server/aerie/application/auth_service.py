# Copyright 2027 xiaoyu-hue
# SPDX-License-Identifier: Apache-2.0

"""注册、登录、刷新与退出用例。"""

from __future__ import annotations

import secrets
import sqlite3

from aerie.domain.rules import validate_email, validate_password
from aerie.infrastructure.security import hash_password, verify_password
from aerie.infrastructure.sqlite import accounts

# 未知账号也跑一次完整 PBKDF2，避免"邮箱不存在"因短路而明显更快（时序枚举）
_DUMMY_HASH = hash_password(secrets.token_hex(16))


class AuthError(Exception):
    def __init__(self, code: str, message: str, status: int = 400) -> None:
        super().__init__(message)
        self.code = code
        self.message = message
        self.status = status


def register(conn: sqlite3.Connection, email: str, password: str, device_id: str) -> dict:
    email = email.strip().lower()
    if not validate_email(email):
        raise AuthError("invalid_email", "邮箱格式不正确")
    if not validate_password(password):
        raise AuthError("weak_password", "密码长度需在 8 到 128 位之间")
    if accounts.find_account(conn, email) is not None:
        raise AuthError("email_taken", "该邮箱已注册", 409)
    try:
        account = accounts.create_account(conn, email, password)
    except sqlite3.IntegrityError as exc:
        conn.rollback()
        raise AuthError("email_taken", "该邮箱已注册", 409) from exc
    token = accounts.create_session(conn, account["id"], device_id)
    conn.commit()
    return {"token": token, "account": account}


def login(conn: sqlite3.Connection, email: str, password: str, device_id: str) -> dict:
    email = email.strip().lower()
    row = accounts.find_account(conn, email)
    if row is None:
        verify_password(password, _DUMMY_HASH)
        raise AuthError("invalid_credentials", "邮箱或密码错误", 401)
    if not verify_password(password, row["password_hash"]):
        raise AuthError("invalid_credentials", "邮箱或密码错误", 401)
    if row["status"] != "active":
        raise AuthError("account_disabled", "账号已被停用", 403)
    token = accounts.create_session(conn, row["id"], device_id)
    conn.commit()
    return {
        "token": token,
        "account": {"id": row["id"], "email": row["email"], "status": row["status"]},
    }


def logout(conn: sqlite3.Connection, token: str) -> None:
    accounts.delete_session(conn, token)
    conn.commit()


def refresh(conn: sqlite3.Connection, account_id: str, device_id: str, old_token: str) -> dict:
    accounts.delete_session(conn, old_token)
    token = accounts.create_session(conn, account_id, device_id)
    conn.commit()
    return {"token": token}
