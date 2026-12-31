# Copyright 2027 xiaoyu-hue
# SPDX-License-Identifier: Apache-2.0

"""账号与会话数据访问。"""

from __future__ import annotations

import sqlite3
import time

from aerie.domain.rules import MAX_SESSIONS_PER_ACCOUNT, SESSION_TTL_SECONDS
from aerie.infrastructure.security import hash_password, new_id, new_token, sha256_hex


def create_account(conn: sqlite3.Connection, email: str, password: str) -> dict:
    now = int(time.time())
    account_id = new_id()
    conn.execute(
        "INSERT INTO accounts(id, email, password_hash, status, created_at) "
        "VALUES(?,?,?,?,?)",
        (account_id, email, hash_password(password), "active", now),
    )
    return {"id": account_id, "email": email, "status": "active", "created_at": now}


def find_account(conn: sqlite3.Connection, email: str) -> sqlite3.Row | None:
    return conn.execute(
        "SELECT * FROM accounts WHERE email=?", (email,)
    ).fetchone()


def find_account_by_id(conn: sqlite3.Connection, account_id: str) -> sqlite3.Row | None:
    return conn.execute(
        "SELECT * FROM accounts WHERE id=?", (account_id,)
    ).fetchone()


def create_session(conn: sqlite3.Connection, account_id: str, device_id: str) -> str:
    token = new_token()
    now = int(time.time())
    conn.execute(
        "INSERT INTO sessions(token_hash, account_id, device_id, expires_at, created_at) "
        "VALUES(?,?,?,?,?)",
        (sha256_hex(token), account_id, device_id, now + SESSION_TTL_SECONDS, now),
    )
    conn.execute(
        "DELETE FROM sessions WHERE account_id=? AND token_hash NOT IN ("
        "SELECT token_hash FROM sessions WHERE account_id=? "
        "ORDER BY created_at DESC, rowid DESC LIMIT ?)",
        (account_id, account_id, MAX_SESSIONS_PER_ACCOUNT),
    )
    return token


def find_session(conn: sqlite3.Connection, token: str) -> sqlite3.Row | None:
    return conn.execute(
        "SELECT * FROM sessions WHERE token_hash=? AND expires_at > ?",
        (sha256_hex(token), int(time.time())),
    ).fetchone()


def delete_session(conn: sqlite3.Connection, token: str) -> None:
    conn.execute("DELETE FROM sessions WHERE token_hash=?", (sha256_hex(token),))
