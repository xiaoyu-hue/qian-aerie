# Copyright 2027 xiaoyu-hue and Aerie contributors
# SPDX-License-Identifier: Apache-2.0

"""密文信封提交与增量拉取用例。"""

from __future__ import annotations

import sqlite3

from aerie.domain.rules import (
    MAX_ENVELOPE_BYTES,
    SCHEMA_VERSION,
    validate_aad,
    validate_kind,
)
from aerie.infrastructure.event_bus import EventBus
from aerie.infrastructure.sqlite import envelopes


class EnvelopeError(Exception):
    def __init__(self, code: str, message: str, status: int = 400) -> None:
        super().__init__(message)
        self.code = code
        self.message = message
        self.status = status


def submit(
    conn: sqlite3.Connection,
    bus: EventBus,
    sender_id: str,
    payload: dict,
) -> dict:
    pair_id = envelopes.get_pair_id_for_account(conn, sender_id)
    if pair_id is None:
        raise EnvelopeError("not_paired", "尚未配对，无法发送信封", 409)
    if payload.get("schema_version") != SCHEMA_VERSION:
        raise EnvelopeError("unsupported_schema", "不支持的信封版本")
    if not validate_kind(payload.get("kind", "")):
        raise EnvelopeError("invalid_kind", "不支持的信封类型")
    if not validate_aad(payload.get("aad", "")):
        raise EnvelopeError("invalid_aad", "关联数据格式不正确")
    client_msg_id = payload.get("client_msg_id", "")
    if not (16 <= len(client_msg_id) <= 64):
        raise EnvelopeError("invalid_msg_id", "幂等标识格式不正确")
    ciphertext = payload.get("ciphertext")
    if not isinstance(ciphertext, (bytes, bytearray)) or not (1 <= len(ciphertext) <= MAX_ENVELOPE_BYTES):
        raise EnvelopeError("invalid_ciphertext", "密文为空或超过大小上限")
    self_ciphertext = payload.get("self_ciphertext")
    if self_ciphertext is not None and not (
        isinstance(self_ciphertext, (bytes, bytearray))
        and 1 <= len(self_ciphertext) <= MAX_ENVELOPE_BYTES
    ):
        raise EnvelopeError("invalid_self_ciphertext", "自留密文为空或超过大小上限")

    envelope_id = envelopes.insert_envelope(conn, sender_id, pair_id, payload)
    conn.commit()
    peer_id = envelopes.get_peer_id(conn, pair_id, sender_id)
    if peer_id:
        bus.publish(peer_id, {"type": "new_envelope", "id": envelope_id})
    return {"id": envelope_id, "client_msg_id": client_msg_id}


def pull(
    conn: sqlite3.Connection,
    account_id: str,
    since: int,
    limit: int = 100,
) -> dict:
    pair_id = envelopes.get_pair_id_for_account(conn, account_id)
    if pair_id is None:
        raise EnvelopeError("not_paired", "尚未配对", 409)
    clamped = max(1, min(limit, 200))
    rows = envelopes.list_envelopes(conn, pair_id, max(0, since), clamped, account_id)
    return {
        "envelopes": rows,
        "next_cursor": rows[-1]["id"] if rows else max(0, since),
    }
