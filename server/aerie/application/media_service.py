# Copyright 2027 xiaoyu-hue
# SPDX-License-Identifier: Apache-2.0

"""密文文件存取用例：只读写字节，不解析文件内容。"""

from __future__ import annotations

import secrets
import sqlite3
import uuid
from pathlib import Path

from aerie.domain.rules import MAX_MEDIA_BYTES, MAX_PAIR_MEDIA_BYTES
from aerie.infrastructure.sqlite import envelopes, media_blobs


class MediaError(Exception):
    def __init__(self, code: str, message: str, status: int = 400) -> None:
        super().__init__(message)
        self.code = code
        self.message = message
        self.status = status


def upload(
    conn: sqlite3.Connection,
    blob_dir: Path,
    account_id: str,
    client_msg_id: str,
    data: bytes,
) -> dict:
    pair_id = envelopes.get_pair_id_for_account(conn, account_id)
    if pair_id is None:
        raise MediaError("not_paired", "尚未配对，无法上传密文文件", 409)
    if not (16 <= len(client_msg_id) <= 64):
        raise MediaError("invalid_msg_id", "幂等标识格式不正确")
    existing = media_blobs.find_by_client(conn, account_id, client_msg_id)
    if existing is not None:
        if existing["pair_id"] != pair_id:
            raise MediaError("id_conflict", "幂等标识已用于其他配对", 409)
        return {"id": existing["id"]}
    if not (1 <= len(data) <= MAX_MEDIA_BYTES):
        raise MediaError("invalid_size", "密文文件为空或超过 2 MB 上限")
    if not conn.in_transaction:
        conn.execute("BEGIN IMMEDIATE")
    path: Path | None = None
    try:
        existing = media_blobs.find_by_client(conn, account_id, client_msg_id)
        if existing is not None:
            conn.rollback()
            if existing["pair_id"] != pair_id:
                raise MediaError("id_conflict", "幂等标识已用于其他配对", 409)
            return {"id": existing["id"]}
        if media_blobs.sum_pair_bytes(conn, pair_id) + len(data) > MAX_PAIR_MEDIA_BYTES:
            raise MediaError("quota_exceeded", "共享存储空间已满", 413)

        media_id = uuid.uuid4().hex
        name = secrets.token_hex(16) + ".bin"
        blob_dir.mkdir(parents=True, exist_ok=True)
        path = blob_dir / name
        path.write_bytes(data)
        media_blobs.insert(conn, media_id, pair_id, account_id, client_msg_id, name, len(data))
        conn.commit()
        return {"id": media_id}
    except sqlite3.IntegrityError:
        conn.rollback()
        if path is not None:
            path.unlink(missing_ok=True)
        again = media_blobs.find_by_client(conn, account_id, client_msg_id)
        if again is not None:
            if again["pair_id"] != pair_id:
                raise MediaError("id_conflict", "幂等标识已用于其他配对", 409)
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
