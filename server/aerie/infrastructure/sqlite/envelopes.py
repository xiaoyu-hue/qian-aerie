# Copyright 2027 xiaoyu-hue
# SPDX-License-Identifier: Apache-2.0

"""密文信封数据访问。"""

from __future__ import annotations

import sqlite3
import time


def insert_envelope(
    conn: sqlite3.Connection,
    sender_id: str,
    pair_id: str,
    payload: dict,
) -> int:
    now = int(time.time())
    ciphertext = payload["ciphertext"]
    self_ciphertext = payload.get("self_ciphertext")
    cursor = conn.execute(
        "INSERT OR IGNORE INTO envelopes("
        "client_msg_id, pair_id, sender_id, kind, schema_version, "
        "ciphertext, self_ciphertext, aad, size_bytes, created_at) "
        "VALUES(?,?,?,?,?,?,?,?,?,?)",
        (
            payload["client_msg_id"],
            pair_id,
            sender_id,
            payload["kind"],
            payload["schema_version"],
            ciphertext,
            self_ciphertext,
            payload["aad"],
            len(ciphertext),
            now,
        ),
    )
    if cursor.rowcount == 1:
        return int(cursor.lastrowid)
    row = conn.execute(
        "SELECT id FROM envelopes WHERE sender_id=? AND client_msg_id=?",
        (sender_id, payload["client_msg_id"]),
    ).fetchone()
    return int(row["id"])


def list_envelopes(
    conn: sqlite3.Connection, pair_id: str, since: int, limit: int, viewer_id: str
) -> list[dict]:
    rows = conn.execute(
        "SELECT id, client_msg_id, sender_id, kind, schema_version, ciphertext, "
        "CASE WHEN sender_id=? THEN self_ciphertext ELSE NULL END AS self_ciphertext, "
        "aad, size_bytes, created_at FROM envelopes "
        "WHERE pair_id=? AND id>? ORDER BY id ASC LIMIT ?",
        (viewer_id, pair_id, since, limit),
    ).fetchall()
    return [dict(row) for row in rows]


def get_pair_id_for_account(conn: sqlite3.Connection, account_id: str) -> str | None:
    row = conn.execute(
        "SELECT id FROM pairs WHERE status='active' AND (member_a_id=? OR member_b_id=?)",
        (account_id, account_id),
    ).fetchone()
    return row["id"] if row else None


def get_peer_id(conn: sqlite3.Connection, pair_id: str, account_id: str) -> str | None:
    row = conn.execute(
        "SELECT member_a_id, member_b_id FROM pairs WHERE id=?", (pair_id,)
    ).fetchone()
    if row is None:
        return None
    return row["member_b_id"] if row["member_a_id"] == account_id else row["member_a_id"]


def delete_for_account(conn: sqlite3.Connection, account_id: str) -> None:
    """删除该账号参与的全部配对（含历史）下的信封；须在删除 pairs 行之前调用。"""
    conn.execute(
        "DELETE FROM envelopes WHERE pair_id IN ("
        "SELECT id FROM pairs WHERE member_a_id=? OR member_b_id=?)",
        (account_id, account_id),
    )
