# Copyright 2027 xiaoyu-hue
# SPDX-License-Identifier: Apache-2.0

"""环境变量读取与启动校验。"""

from __future__ import annotations

import os
from dataclasses import dataclass
from pathlib import Path


@dataclass(frozen=True)
class Settings:
    db_path: Path
    blob_dir: Path
    log_dir: Path
    endpoint: str
    rate_limit_enabled: bool = True
    version: str = "1.0.1"

    @classmethod
    def from_env(cls) -> "Settings":
        return cls(
            db_path=Path(os.environ.get("AERIE_DB", "/data/aerie.db")),
            blob_dir=Path(os.environ.get("AERIE_BLOB_DIR", "/data/blob")),
            log_dir=Path(os.environ.get("AERIE_LOG_DIR", "/data/logs")),
            endpoint=os.environ.get("AERIE_ENDPOINT", "").strip(),
            rate_limit_enabled=os.environ.get("AERIE_RATE_LIMIT_ENABLED", "1") != "0",
        )


def load_settings() -> Settings:
    return Settings.from_env()
