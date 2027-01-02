# Copyright 2027 xiaoyu-hue
# SPDX-License-Identifier: Apache-2.0

"""密文文件元数据访问层。服务端不解析文件内容，也不保存文件名或 MIME。"""

from __future__ import annotations

import sqlite3
import time


def insert(
    conn: sqlite3.Connection,
    media_id: str,
    pair_id: str,
    owner_id: str,
    client_msg_id: str,
    file_path: str,
    size_bytes: int,
) -> None:
    conn.execute(
        "INSERT INTO media_blobs(id, pair_id, owner_id, client_msg_id, file_path, size_bytes, created_at) "
        "VALUES(?,?,?,?,?,?,?)",
        (media_id, pair_id, owner_id, client_msg_id, file_path, size_bytes, int(time.time())),
    )


def find_by_client(
    conn: sqlite3.Connection, owner_id: str, client_msg_id: str
) -> sqlite3.Row | None:
    return conn.execute(
        "SELECT id, pair_id, owner_id, file_path, size_bytes FROM media_blobs "
        "WHERE owner_id=? AND client_msg_id=?",
        (owner_id, client_msg_id),
    ).fetchone()


def find_by_id(conn: sqlite3.Connection, media_id: str) -> sqlite3.Row | None:
    return conn.execute(
        "SELECT id, pair_id, owner_id, file_path, size_bytes FROM media_blobs WHERE id=?",
        (media_id,),
    ).fetchone()


def sum_pair_bytes(conn: sqlite3.Connection, pair_id: str) -> int:
    row = conn.execute(
        "SELECT COALESCE(SUM(size_bytes), 0) FROM media_blobs WHERE pair_id=?",
        (pair_id,),
    ).fetchone()
    return int(row[0])


def sum_all_bytes(conn: sqlite3.Connection) -> int:
    row = conn.execute("SELECT COALESCE(SUM(size_bytes), 0) FROM media_blobs").fetchone()
    return int(row[0])


def list_file_paths_for_account(conn: sqlite3.Connection, account_id: str) -> list[str]:
    rows = conn.execute(
        "SELECT file_path FROM media_blobs WHERE pair_id IN ("
        "SELECT id FROM pairs WHERE member_a_id=? OR member_b_id=?)",
        (account_id, account_id),
    ).fetchall()
    return [row["file_path"] for row in rows]


def delete_for_account(conn: sqlite3.Connection, account_id: str) -> None:
    """删除该账号参与的全部配对（含历史）下的密文文件记录；须在删除 pairs 行之前调用。"""
    conn.execute(
        "DELETE FROM media_blobs WHERE pair_id IN ("
        "SELECT id FROM pairs WHERE member_a_id=? OR member_b_id=?)",
        (account_id, account_id),
    )
