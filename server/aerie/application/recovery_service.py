# Copyright 2027 xiaoyu-hue
# SPDX-License-Identifier: Apache-2.0

"""恢复密钥封装副本的存取用例。服务端只保存密文，不掌握助记词。"""

from __future__ import annotations

import base64
import binascii
import sqlite3
import time

from aerie.domain.rules import SCHEMA_VERSION
from aerie.infrastructure.sqlite import recovery_backups


class RecoveryError(Exception):
    def __init__(self, code: str, message: str, status: int = 400) -> None:
        super().__init__(message)
        self.code = code
        self.message = message
        self.status = status


KDF_PARAMS = "bip39-pbkdf2-hmac-sha512-2048"
MAX_WRAPPED_BYTES = 1024


def _decode_base64(value: str, field: str) -> bytes:
    try:
        return base64.b64decode(value, validate=True)
    except (binascii.Error, ValueError) as exc:
        raise RecoveryError("invalid_base64", f"{field} 不是合法 Base64") from exc


def save_backup(conn: sqlite3.Connection, account_id: str, payload: dict) -> dict:
    if payload.get("schema_version") != SCHEMA_VERSION:
        raise RecoveryError("unsupported_schema", "不支持的备份版本")
    if payload.get("kdf_params", KDF_PARAMS) != KDF_PARAMS:
        raise RecoveryError("unsupported_kdf", "不支持的密钥派生参数")
    public_key = _decode_base64(payload.get("public_key", ""), "public_key")
    if len(public_key) != 32:
        raise RecoveryError("invalid_public_key", "公钥必须为 32 字节")
    wrapped = _decode_base64(payload.get("wrapped_private_key", ""), "wrapped_private_key")
    if not (32 <= len(wrapped) <= MAX_WRAPPED_BYTES):
        raise RecoveryError("invalid_backup", "封装副本大小不正确")
    now = int(time.time())
    existing = recovery_backups.get_backup(conn, account_id)
    if existing is not None:
        try:
            same_key = base64.b64decode(existing["public_key"], validate=True) == public_key
        except (binascii.Error, ValueError):
            same_key = False
        if not same_key:
            raise RecoveryError(
                "backup_conflict",
                "云端已有另一身份的恢复副本，请先在新设备恢复旧密钥",
                409,
            )
    recovery_backups.save_backup(
        conn, account_id, payload["public_key"], wrapped, KDF_PARAMS, now
    )
    conn.commit()
    return {"status": "saved", "public_key": payload["public_key"], "updated_at": now}


def load_backup(conn: sqlite3.Connection, account_id: str) -> dict:
    row = recovery_backups.get_backup(conn, account_id)
    if row is None:
        raise RecoveryError("no_backup", "云端没有恢复密钥封装副本", 404)
    return {
        "wrapped_private_key": base64.b64encode(row["wrapped_private_key"]).decode("ascii"),
        "public_key": row["public_key"],
        "kdf_params": row["kdf_params"],
        "schema_version": row["schema_version"],
        "updated_at": row["updated_at"],
    }
