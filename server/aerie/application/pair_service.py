# Copyright 2027 xiaoyu-hue
# SPDX-License-Identifier: Apache-2.0

"""配对码申请、公钥交换与双方确认用例。"""

from __future__ import annotations

import base64
import sqlite3
import time

from aerie.domain.rules import PAIR_CODE_LOCK_SECONDS, PAIR_CODE_MAX_ATTEMPTS, PAIR_CODE_TTL_SECONDS
from aerie.infrastructure.security import new_pair_code, sha256_hex
from aerie.infrastructure.sqlite import pairs


class PairError(Exception):
    def __init__(self, code: str, message: str, status: int = 400) -> None:
        super().__init__(message)
        self.code = code
        self.message = message
        self.status = status


def _begin_immediate(conn: sqlite3.Connection) -> None:
    if not conn.in_transaction:
        conn.execute("BEGIN IMMEDIATE")


def _ensure_unpaired(conn: sqlite3.Connection, account_id: str) -> None:
    if pairs.get_active_pair(conn, account_id) is not None:
        raise PairError("already_paired", "当前已处于配对状态", 409)


def _valid_public_key(value: str) -> bool:
    try:
        return len(base64.b64decode(value, validate=True)) == 32
    except (ValueError, TypeError):
        return False


def _active_result(pair: sqlite3.Row) -> dict:
    return {"status": "active", "paired": True, "pair_id": pair["id"]}


def create_code(
    conn: sqlite3.Connection, account_id: str, device_id: str, public_key: str
) -> dict:
    _begin_immediate(conn)
    try:
        _ensure_unpaired(conn, account_id)
        pending = pairs.get_pending_code(conn, account_id)
        if pending is not None and pending["creator_id"] != account_id:
            raise PairError("pending_exists", "已有待确认的配对，请先完成或取消", 409)
        if not _valid_public_key(public_key):
            raise PairError("invalid_public_key", "公钥格式不正确")
        code = new_pair_code()
        expires_at = int(time.time()) + PAIR_CODE_TTL_SECONDS
        pairs.create_pair_code(conn, account_id, sha256_hex(code), expires_at)
        _save_device_key(conn, account_id, device_id, public_key)
        conn.commit()
        return {"code": code, "expires_at": expires_at}
    except Exception:
        conn.rollback()
        raise


def _ensure_not_locked(conn: sqlite3.Connection, account_id: str) -> None:
    """错误尝试按请求账号计数并短时锁定，不操作任何人的待用码。"""
    row = pairs.get_join_attempts(conn, account_id)
    if row is None:
        return
    now = int(time.time())
    if row["locked_until"] > now:
        raise PairError("too_many_attempts", "尝试次数过多，请稍后再试", 429)
    if row["locked_until"] and row["locked_until"] <= now:
        pairs.clear_join_attempts(conn, account_id)
        conn.commit()


def _record_join_failure(conn: sqlite3.Connection, account_id: str) -> None:
    row = pairs.get_join_attempts(conn, account_id)
    failures = (row["failures"] if row else 0) + 1
    locked_until = row["locked_until"] if row else 0
    if failures >= PAIR_CODE_MAX_ATTEMPTS:
        failures = 0
        locked_until = int(time.time()) + PAIR_CODE_LOCK_SECONDS
    pairs.save_join_attempts(conn, account_id, failures, locked_until)
    conn.commit()


def _resolve_code(conn: sqlite3.Connection, account_id: str, code: str) -> sqlite3.Row:
    _ensure_not_locked(conn, account_id)
    row = pairs.find_pair_code(conn, sha256_hex(code.strip()))
    if row is None or row["expires_at"] < int(time.time()):
        _record_join_failure(conn, account_id)
        raise PairError("invalid_code", "配对码无效或已过期")
    pairs.clear_join_attempts(conn, account_id)
    conn.commit()
    return row


def join_code(
    conn: sqlite3.Connection,
    account_id: str,
    code: str,
    device_id: str,
    public_key: str,
) -> dict:
    _begin_immediate(conn)
    try:
        _ensure_unpaired(conn, account_id)
        if not _valid_public_key(public_key):
            raise PairError("invalid_public_key", "公钥格式不正确")
        row = _resolve_code(conn, account_id, code)
        if row["creator_id"] == account_id:
            raise PairError("self_pair", "不能与自己配对")
        if row["applicant_id"] is not None and row["applicant_id"] != account_id:
            raise PairError("code_used", "该配对码已被使用")
        pending = pairs.get_pending_code(conn, account_id)
        if pending is not None and pending["code_hash"] != row["code_hash"]:
            raise PairError("pending_exists", "已有待确认的配对，请先完成或取消", 409)
        pairs.bind_applicant(conn, row["code_hash"], account_id, public_key)
        _save_device_key(conn, account_id, device_id, public_key)
        conn.commit()
        return {"status": "awaiting_confirmation"}
    except Exception:
        conn.rollback()
        raise


def _save_device_key(conn: sqlite3.Connection, account_id: str, device_id: str, public_key: str) -> None:
    conn.execute(
        "INSERT INTO device_keys(account_id, device_id, public_key, created_at) "
        "VALUES(?,?,?,?) ON CONFLICT(account_id, device_id) "
        "DO UPDATE SET public_key=excluded.public_key",
        (account_id, device_id, public_key, int(time.time())),
    )


def pending_code(conn: sqlite3.Connection, account_id: str) -> sqlite3.Row | None:
    return pairs.get_pending_code(conn, account_id)


def peer_public_key(conn: sqlite3.Connection, account_id: str) -> dict:
    row = pairs.get_pending_code(conn, account_id)
    if row is None:
        raise PairError("no_pending_pair", "没有待确认的配对")
    if row["creator_id"] == account_id:
        key = row["applicant_public_key"]
    else:
        key = None
        if row["creator_id"]:
            found = conn.execute(
                "SELECT public_key FROM device_keys WHERE account_id=? ORDER BY created_at DESC LIMIT 1",
                (row["creator_id"],),
            ).fetchone()
            key = found["public_key"] if found else None
    if not key:
        raise PairError("peer_key_missing", "对方公钥尚未就绪")
    return {"public_key": key, "expires_at": row["expires_at"]}


def confirm(conn: sqlite3.Connection, account_id: str, confirmed: bool) -> dict:
    _begin_immediate(conn)
    try:
        row = pairs.get_pending_code(conn, account_id)
        active = pairs.get_active_pair(conn, account_id)
        if row is None:
            if active is not None:
                conn.rollback()
                return _active_result(active)
            raise PairError("no_pending_pair", "没有待确认的配对")
        if not confirmed:
            pairs.delete_pair_code(conn, row["code_hash"])
            conn.commit()
            if active is not None:
                return _active_result(active)
            return {"status": "cancelled", "paired": False}
        if active is not None:
            pairs.delete_pair_code(conn, row["code_hash"])
            conn.commit()
            return _active_result(active)
        side = "creator" if row["creator_id"] == account_id else "applicant"
        pairs.set_confirmation(conn, row["code_hash"], side)
        updated = pairs.find_pair_code(conn, row["code_hash"])
        if not (updated["confirmed_creator"] and updated["confirmed_applicant"]):
            conn.commit()
            return {"status": "waiting_peer", "paired": False}
        creator_id = updated["creator_id"]
        applicant_id = updated["applicant_id"]
        if applicant_id is None:
            raise PairError("no_applicant", "尚未有人加入配对码", 409)
        other_active = pairs.get_active_pair(conn, creator_id) or pairs.get_active_pair(
            conn, applicant_id
        )
        if other_active is not None:
            pairs.delete_pair_code(conn, updated["code_hash"])
            conn.commit()
            mine = active or pairs.get_active_pair(conn, account_id)
            if mine is not None:
                return _active_result(mine)
            raise PairError("already_paired", "当前已处于配对状态", 409)
        pair_id = pairs.create_pair(conn, creator_id, applicant_id)
        pairs.delete_pair_code(conn, updated["code_hash"])
        conn.commit()
        return {"status": "active", "paired": True, "pair_id": pair_id}
    except sqlite3.IntegrityError as exc:
        conn.rollback()
        mine = pairs.get_active_pair(conn, account_id)
        if mine is not None:
            return _active_result(mine)
        raise PairError("already_paired", "当前已处于配对状态", 409) from exc
    except Exception:
        conn.rollback()
        raise


def state(conn: sqlite3.Connection, account_id: str) -> dict:
    pair = pairs.get_active_pair(conn, account_id)
    if pair is not None:
        peer_id = pair["member_b_id"] if pair["member_a_id"] == account_id else pair["member_a_id"]
        key = conn.execute(
            "SELECT public_key FROM device_keys WHERE account_id=? ORDER BY created_at DESC LIMIT 1",
            (peer_id,),
        ).fetchone()
        result = {"status": "active", "pair_id": pair["id"]}
        if key is not None:
            result["peer_public_key"] = key["public_key"]
        return result
    pending = pairs.get_pending_code(conn, account_id)
    if pending is not None:
        return {"status": "pending", "expires_at": pending["expires_at"]}
    return {"status": "unpaired"}
