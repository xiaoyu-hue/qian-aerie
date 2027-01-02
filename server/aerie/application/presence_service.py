# Copyright 2027 xiaoyu-hue
# SPDX-License-Identifier: Apache-2.0

"""位置状态用例：覆盖式写入最新密文，只向对方推送无内容提醒。"""

from __future__ import annotations

import base64
import sqlite3
import time

from aerie.application.envelope_service import EnvelopeError
from aerie.domain.rules import validate_aad
from aerie.infrastructure.event_bus import EventBus
from aerie.infrastructure.sqlite import envelopes, presence

MAX_PRESENCE_BYTES = 4096


def submit(
    conn: sqlite3.Connection,
    bus: EventBus,
    sender_id: str,
    ciphertext: bytes,
    aad: str,
) -> dict:
    pair_id = envelopes.get_pair_id_for_account(conn, sender_id)
    if pair_id is None:
        raise EnvelopeError("not_paired", "尚未配对，无法上报位置", 409)
    if not (1 <= len(ciphertext) <= MAX_PRESENCE_BYTES):
        raise EnvelopeError("invalid_ciphertext", "位置密文为空或超过大小上限")
    if not validate_aad(aad):
        raise EnvelopeError("invalid_aad", "关联数据格式不正确")
    expected_aad = f"v1|{pair_id}|{sender_id}|presence|current"
    if aad != expected_aad:
        raise EnvelopeError("invalid_aad", "关联数据与当前配对上下文不匹配")
    updated_at = int(time.time())
    presence.upsert(conn, pair_id, sender_id, ciphertext, aad, updated_at)
    conn.commit()
    peer_id = envelopes.get_peer_id(conn, pair_id, sender_id)
    if peer_id:
        bus.publish(peer_id, {"type": "new_presence"})
    return {"ok": True, "updated_at": updated_at}


def latest(conn: sqlite3.Connection, account_id: str) -> dict:
    pair_id = envelopes.get_pair_id_for_account(conn, account_id)
    if pair_id is None:
        raise EnvelopeError("not_paired", "尚未配对", 409)
    row = presence.get_for_peer(conn, pair_id, account_id)
    if row is None:
        return {"ciphertext": "", "aad": "", "updated_at": 0}
    return {
        "ciphertext": base64.b64encode(row["ciphertext"]).decode("ascii"),
        "aad": row["aad"],
        "updated_at": row["updated_at"],
    }
