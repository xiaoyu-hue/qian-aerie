# Copyright 2027 xiaoyu-hue
# SPDX-License-Identifier: Apache-2.0

"""账号数据接口：彻底清除该账号的云端密文（账号保留）。"""

from __future__ import annotations

import sqlite3

from fastapi import APIRouter, Depends

from aerie.application import account_service
from aerie.config import Settings
from aerie.interfaces.deps import get_current_account, get_db, get_settings

router = APIRouter(prefix="/v1/account", tags=["account"])


@router.delete("/data")
def wipe_data(
    conn: sqlite3.Connection = Depends(get_db),
    account: dict = Depends(get_current_account),
    settings: Settings = Depends(get_settings),
) -> dict:
    return account_service.wipe_account_data(conn, settings.blob_dir, account["id"])
