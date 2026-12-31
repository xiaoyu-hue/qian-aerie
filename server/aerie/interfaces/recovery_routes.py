# Copyright 2027 xiaoyu-hue and Aerie contributors
# SPDX-License-Identifier: Apache-2.0

"""恢复密钥封装副本接口：服务端只中转密文，不持有助记词。"""

from __future__ import annotations

import sqlite3

from fastapi import APIRouter, Depends
from pydantic import BaseModel, Field

from aerie.application import recovery_service
from aerie.interfaces.deps import get_current_account, get_db

router = APIRouter(prefix="/v1/keys", tags=["keys"])


class BackupIn(BaseModel):
    public_key: str = Field(min_length=4, max_length=128)
    wrapped_private_key: str = Field(min_length=4, max_length=2048)
    kdf_params: str = Field(default=recovery_service.KDF_PARAMS, max_length=64)
    schema_version: int = 1


@router.put("/backup")
def save_backup(
    body: BackupIn,
    conn: sqlite3.Connection = Depends(get_db),
    account: dict = Depends(get_current_account),
) -> dict:
    return recovery_service.save_backup(conn, account["id"], body.model_dump())


@router.get("/backup")
def load_backup(
    conn: sqlite3.Connection = Depends(get_db),
    account: dict = Depends(get_current_account),
) -> dict:
    return recovery_service.load_backup(conn, account["id"])
