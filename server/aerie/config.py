# Copyright 2027 xiaoyu-hue and Aerie contributors
# SPDX-License-Identifier: Apache-2.0

"""环境变量读取与启动校验。"""

from __future__ import annotations

import os
from dataclasses import dataclass
from pathlib import Path


@dataclass(frozen=True)
class Settings:
    admin_user: str
    admin_password: str
    db_path: Path
    blob_dir: Path
    log_dir: Path
    endpoint: str
    version: str = "1.0.0"

    @classmethod
    def from_env(cls) -> "Settings":
        password = os.environ.get("AERIE_ADMIN_PASSWORD", "").strip()
        if len(password) < 16:
            raise ValueError(
                "AERIE_ADMIN_PASSWORD 必填且不少于 16 位，请参考 .env.example 配置"
            )
        return cls(
            admin_user=os.environ.get("AERIE_ADMIN_USER", "admin").strip() or "admin",
            admin_password=password,
            db_path=Path(os.environ.get("AERIE_DB", "/data/aerie.db")),
            blob_dir=Path(os.environ.get("AERIE_BLOB_DIR", "/data/blob")),
            log_dir=Path(os.environ.get("AERIE_LOG_DIR", "/data/logs")),
            endpoint=os.environ.get("AERIE_ENDPOINT", "").strip(),
        )


def load_settings() -> Settings:
    return Settings.from_env()
