# Copyright 2027 xiaoyu-hue
# SPDX-License-Identifier: Apache-2.0

"""配对码、公钥槽与配对关系数据访问。"""

from __future__ import annotations

import sqlite3
import time

from aerie.infrastructure.security import new_id


def create_pair_code(conn: sqlite3.Connection, creator_id: str, code_hash: str, expires_at: int) -> None:
    conn.execute(
        "DELETE FROM pair_codes WHERE creator_id=?",
        (creator_id,),
    )
    conn.execute(
        "INSERT INTO pair_codes(code_hash, creator_id, expires_at, attempts) "
        "VALUES(?,?,?,0)",
        (code_hash, creator_id, expires_at),
    )


def find_pair_code(conn: sqlite3.Connection, code_hash: str) -> sqlite3.Row | None:
    return conn.execute(
        "SELECT * FROM pair_codes WHERE code_hash=?", (code_hash,)
    ).fetchone()


def latest_open_code(conn: sqlite3.Connection) -> sqlite3.Row | None:
    """最新一条尚未被申请人占用的配对码（用于把错误尝试计入对应码）。"""
    return conn.execute(
        "SELECT * FROM pair_codes WHERE applicant_id IS NULL ORDER BY expires_at DESC LIMIT 1"
    ).fetchone()


def bump_attempts(conn: sqlite3.Connection, code_hash: str) -> None:
    conn.execute(
        "UPDATE pair_codes SET attempts=attempts+1 WHERE code_hash=?", (code_hash,)
    )


def bind_applicant(
    conn: sqlite3.Connection, code_hash: str, applicant_id: str, public_key: str
) -> None:
    conn.execute(
        "UPDATE pair_codes SET applicant_id=?, applicant_public_key=? WHERE code_hash=?",
        (applicant_id, public_key, code_hash),
    )


def set_confirmation(conn: sqlite3.Connection, code_hash: str, side: str) -> None:
    column = "confirmed_creator" if side == "creator" else "confirmed_applicant"
    conn.execute(f"UPDATE pair_codes SET {column}=1 WHERE code_hash=?", (code_hash,))


def create_pair(conn: sqlite3.Connection, member_a_id: str, member_b_id: str) -> str:
    pair_id = new_id()
    conn.execute(
        "INSERT INTO pairs(id, member_a_id, member_b_id, status, created_at) "
        "VALUES(?,?,?,?,?)",
        (pair_id, member_a_id, member_b_id, "active", int(time.time())),
    )
    return pair_id


def delete_pair_code(conn: sqlite3.Connection, code_hash: str) -> None:
    conn.execute("DELETE FROM pair_codes WHERE code_hash=?", (code_hash,))


def get_active_pair(conn: sqlite3.Connection, account_id: str) -> sqlite3.Row | None:
    return conn.execute(
        "SELECT * FROM pairs WHERE status='active' AND (member_a_id=? OR member_b_id=?) "
        "ORDER BY created_at DESC, id DESC LIMIT 1",
        (account_id, account_id),
    ).fetchone()


def get_pending_code(conn: sqlite3.Connection, account_id: str) -> sqlite3.Row | None:
    return conn.execute(
        "SELECT * FROM pair_codes WHERE applicant_id=? OR creator_id=? "
        "ORDER BY expires_at DESC LIMIT 1",
        (account_id, account_id),
    ).fetchone()
