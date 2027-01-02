# Copyright 2027 xiaoyu-hue
# SPDX-License-Identifier: Apache-2.0

"""位置状态持久层：每对配对仅保留最新一条密文，不保存轨迹历史。"""

from __future__ import annotations

import sqlite3


def upsert(
    conn: sqlite3.Connection,
    pair_id: str,
    sender_id: str,
    ciphertext: bytes,
    aad: str,
    updated_at: int,
) -> None:
    conn.execute(
        "INSERT INTO presence_states(pair_id, sender_id, ciphertext, aad, updated_at) "
        "VALUES(?, ?, ?, ?, ?) "
        "ON CONFLICT(pair_id) DO UPDATE SET "
        "sender_id=excluded.sender_id, ciphertext=excluded.ciphertext, "
        "aad=excluded.aad, updated_at=excluded.updated_at",
        (pair_id, sender_id, ciphertext, aad, updated_at),
    )


def get_for_peer(
    conn: sqlite3.Connection, pair_id: str, account_id: str
) -> sqlite3.Row | None:
    return conn.execute(
        "SELECT sender_id, ciphertext, aad, updated_at FROM presence_states "
        "WHERE pair_id=? AND sender_id!=?",
        (pair_id, account_id),
    ).fetchone()


def delete_for_account(conn: sqlite3.Connection, account_id: str) -> None:
    conn.execute(
        "DELETE FROM presence_states WHERE pair_id IN "
        "(SELECT id FROM pairs WHERE member_a_id=? OR member_b_id=?)",
        (account_id, account_id),
    )
