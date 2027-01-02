# Copyright 2027 xiaoyu-hue
# SPDX-License-Identifier: Apache-2.0

"""解除配对与彻底清除云端密文的用例。服务端只按密文与文件字节处理，不解析内容。"""

from __future__ import annotations

import sqlite3
from pathlib import Path

from aerie.infrastructure.sqlite import envelopes, media_blobs, pairs, presence, recovery_backups


def _begin_immediate(conn: sqlite3.Connection) -> None:
    if not conn.in_transaction:
        conn.execute("BEGIN IMMEDIATE")


def dissolve_pair(conn: sqlite3.Connection, account_id: str) -> dict:
    """解除当前账号的配对：配对关系标记为已解除，待确认的配对码一并取消。"""
    _begin_immediate(conn)
    try:
        pair = pairs.get_active_pair(conn, account_id)
        if pair is not None:
            pairs.set_pair_status(conn, pair["id"], "dissolved")
        pairs.delete_codes_for(conn, account_id)
        presence.delete_for_account(conn, account_id)
        conn.commit()
    except Exception:
        conn.rollback()
        raise
    return {"status": "unpaired", "dissolved": pair is not None}


def _remove_blob_files(blob_dir: Path, names: list[str]) -> int:
    """删除磁盘上的密文文件；只接受 blob 目录内的 .bin 文件名，拒绝路径穿越。"""
    removed = 0
    for name in names:
        if name != Path(name).name or not name.endswith(".bin"):
            continue
        (blob_dir / name).unlink(missing_ok=True)
        removed += 1
    return removed


def wipe_account_data(conn: sqlite3.Connection, blob_dir: Path, account_id: str) -> dict:
    """彻底清除该账号的云端密文：信封、媒体、配对关系、待确认码与恢复密钥备份。

    账号本身保留（可重新登录并配对）；对方账号的登录不受影响，但其配对关系与
    共享空间密文一并为空，符合「彻底清除本机与云端密文」的产品口径。
    """
    _begin_immediate(conn)
    try:
        files = media_blobs.list_file_paths_for_account(conn, account_id)
        envelopes.delete_for_account(conn, account_id)
        media_blobs.delete_for_account(conn, account_id)
        presence.delete_for_account(conn, account_id)
        pairs.delete_for_account(conn, account_id)
        pairs.delete_codes_for(conn, account_id)
        pairs.clear_join_attempts(conn, account_id)
        pairs.delete_device_keys(conn, account_id)
        recovery_backups.delete_for_account(conn, account_id)
        conn.commit()
    except Exception:
        conn.rollback()
        raise
    _remove_blob_files(blob_dir, files)
    return {"ok": True}
