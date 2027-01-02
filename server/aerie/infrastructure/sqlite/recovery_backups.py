# Copyright 2027 xiaoyu-hue
# SPDX-License-Identifier: Apache-2.0

"""恢复密钥封装副本数据访问。"""

from __future__ import annotations

import sqlite3


def get_backup(conn: sqlite3.Connection, account_id: str) -> sqlite3.Row | None:
    return conn.execute(
        "SELECT public_key, wrapped_private_key, kdf_params, schema_version, updated_at "
        "FROM recovery_backups WHERE account_id=?",
        (account_id,),
    ).fetchone()


def save_backup(
    conn: sqlite3.Connection,
    account_id: str,
    public_key: str,
    wrapped: bytes,
    kdf_params: str,
    updated_at: int,
) -> None:
    conn.execute(
        "INSERT INTO recovery_backups("
        "account_id, public_key, wrapped_private_key, kdf_params, schema_version, updated_at) "
        "VALUES(?,?,?,?,1,?) ON CONFLICT(account_id) DO UPDATE SET "
        "wrapped_private_key=excluded.wrapped_private_key, updated_at=excluded.updated_at",
        (account_id, public_key, wrapped, kdf_params, updated_at),
    )


def delete_for_account(conn: sqlite3.Connection, account_id: str) -> None:
    conn.execute("DELETE FROM recovery_backups WHERE account_id=?", (account_id,))
