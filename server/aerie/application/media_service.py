# Copyright 2027 xiaoyu-hue
# SPDX-License-Identifier: Apache-2.0

"""密文文件存取用例：只读写字节，不解析文件内容。"""

from __future__ import annotations

import secrets
import shutil
import sqlite3
import uuid
from pathlib import Path

from aerie.domain.rules import (
    MAX_MEDIA_BYTES,
    MAX_PAIR_MEDIA_BYTES,
    MAX_TOTAL_MEDIA_BYTES,
    MIN_FREE_DISK_BYTES,
)
from aerie.infrastructure.sqlite import envelopes, media_blobs


class MediaError(Exception):
    def __init__(self, code: str, message: str, status: int = 400) -> None:
        super().__init__(message)
        self.code = code
        self.message = message
        self.status = status


def _existing_or_none(
    conn: sqlite3.Connection,
    account_id: str,
    client_msg_id: str,
    pair_id: str,
) -> sqlite3.Row | None:
    existing = media_blobs.find_by_client(conn, account_id, client_msg_id)
    if existing is not None and existing["pair_id"] != pair_id:
        raise MediaError("id_conflict", "幂等标识已用于其他配对", 409)
    return existing


def _ensure_quota(
    conn: sqlite3.Connection,
    blob_dir: Path,
    pair_id: str,
    size: int,
    max_total_bytes: int,
) -> None:
    if media_blobs.sum_pair_bytes(conn, pair_id) + size > MAX_PAIR_MEDIA_BYTES:
        raise MediaError("quota_exceeded", "共享存储空间已满", 413)
    if max_total_bytes > 0 and media_blobs.sum_all_bytes(conn) + size > max_total_bytes:
        raise MediaError("storage_full", "服务端存储空间已满，暂时无法上传", 507)
    blob_dir.mkdir(parents=True, exist_ok=True)
    try:
        free = shutil.disk_usage(blob_dir).free
    except OSError:
        free = None
    if free is not None and free < MIN_FREE_DISK_BYTES:
        raise MediaError("storage_full", "服务端磁盘空间不足，暂时无法上传", 507)


def upload(
    conn: sqlite3.Connection,
    blob_dir: Path,
    account_id: str,
    client_msg_id: str,
    data: bytes,
    max_total_bytes: int = MAX_TOTAL_MEDIA_BYTES,
) -> dict:
    pair_id = envelopes.get_pair_id_for_account(conn, account_id)
    if pair_id is None:
        raise MediaError("not_paired", "尚未配对，无法上传密文文件", 409)
    if not (16 <= len(client_msg_id) <= 64):
        raise MediaError("invalid_msg_id", "幂等标识格式不正确")
    existing = _existing_or_none(conn, account_id, client_msg_id, pair_id)
    if existing is not None:
        return {"id": existing["id"]}
    if not (1 <= len(data) <= MAX_MEDIA_BYTES):
        raise MediaError("invalid_size", "密文文件为空或超过 2 MB 上限")
    if not conn.in_transaction:
        conn.execute("BEGIN IMMEDIATE")
    path: Path | None = None
    try:
        existing = _existing_or_none(conn, account_id, client_msg_id, pair_id)
        if existing is not None:
            conn.rollback()
            return {"id": existing["id"]}
        _ensure_quota(conn, blob_dir, pair_id, len(data), max_total_bytes)
        media_id = uuid.uuid4().hex
        path = blob_dir / (secrets.token_hex(16) + ".bin")
        path.write_bytes(data)
        media_blobs.insert(conn, media_id, pair_id, account_id, client_msg_id, path.name, len(data))
        conn.commit()
        return {"id": media_id}
    except sqlite3.IntegrityError:
        conn.rollback()
        if path is not None:
            path.unlink(missing_ok=True)
        again = _existing_or_none(conn, account_id, client_msg_id, pair_id)
        if again is not None:
            return {"id": again["id"]}
        raise
    except Exception:
        conn.rollback()
        if path is not None:
            path.unlink(missing_ok=True)
        raise


def download(
    conn: sqlite3.Connection,
    blob_dir: Path,
    account_id: str,
    media_id: str,
) -> bytes:
    row = media_blobs.find_by_id(conn, media_id)
    if row is None:
        raise MediaError("not_found", "密文文件不存在", 404)
    pair_id = envelopes.get_pair_id_for_account(conn, account_id)
    if pair_id is None or row["pair_id"] != pair_id:
        raise MediaError("forbidden", "无权访问该密文文件", 403)

    name = row["file_path"]
    if name != Path(name).name or not name.endswith(".bin"):
        raise MediaError("invalid_path", "文件路径异常", 500)
    path = blob_dir / name
    if not path.is_file():
        raise MediaError("not_found", "密文文件缺失", 404)
    return path.read_bytes()
