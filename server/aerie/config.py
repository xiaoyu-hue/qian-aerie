# Copyright 2027 xiaoyu-hue
# SPDX-License-Identifier: Apache-2.0

"""环境变量读取与启动校验。"""

from __future__ import annotations

import os
from dataclasses import dataclass
from pathlib import Path

REGISTRATION_MODES = ("open", "invite", "closed")


@dataclass(frozen=True)
class Settings:
    db_path: Path
    blob_dir: Path
    log_dir: Path
    endpoint: str
    rate_limit_enabled: bool = True
    version: str = "1.1.0"
    registration_mode: str = "open"
    invite_code: str = ""
    pow_enabled: bool = False
    pow_secret: str = ""

    @classmethod
    def from_env(cls) -> "Settings":
        mode = os.environ.get("AERIE_REGISTRATION_MODE", "open").strip().lower()
        if mode not in REGISTRATION_MODES:
            raise ValueError(f"AERIE_REGISTRATION_MODE 只能是 {'/'.join(REGISTRATION_MODES)}")
        invite_code = os.environ.get("AERIE_INVITE_CODE", "").strip()
        if mode == "invite" and len(invite_code) < 8:
            raise ValueError("AERIE_REGISTRATION_MODE=invite 时 AERIE_INVITE_CODE 至少 8 位")
        pow_enabled = os.environ.get("AERIE_POW_ENABLED", "0") == "1"
        pow_secret = os.environ.get("AERIE_POW_SECRET", "").strip()
        if pow_enabled and len(pow_secret) < 16:
            raise ValueError("AERIE_POW_ENABLED=1 时 AERIE_POW_SECRET 至少 16 位")
        return cls(
            db_path=Path(os.environ.get("AERIE_DB", "/data/aerie.db")),
            blob_dir=Path(os.environ.get("AERIE_BLOB_DIR", "/data/blob")),
            log_dir=Path(os.environ.get("AERIE_LOG_DIR", "/data/logs")),
            endpoint=os.environ.get("AERIE_ENDPOINT", "").strip(),
            rate_limit_enabled=os.environ.get("AERIE_RATE_LIMIT_ENABLED", "1") != "0",
            registration_mode=mode,
            invite_code=invite_code,
            pow_enabled=pow_enabled,
            pow_secret=pow_secret,
        )


def load_settings() -> Settings:
    return Settings.from_env()
