# Copyright 2027 xiaoyu-hue and Aerie contributors
# SPDX-License-Identifier: Apache-2.0

"""业务规则与常量。"""

from __future__ import annotations

import re

PASSWORD_MIN_LENGTH = 8
ADMIN_PASSWORD_MIN_LENGTH = 16
PAIR_CODE_TTL_SECONDS = 900
PAIR_CODE_MAX_ATTEMPTS = 5
MAX_ENVELOPE_BYTES = 4 * 1024 * 1024
MAX_MEDIA_BYTES = 2 * 1024 * 1024
MAX_PAIR_MEDIA_BYTES = 2 * 1024 * 1024 * 1024
SESSION_TTL_SECONDS = 30 * 24 * 3600
SCHEMA_VERSION = 1

ENVELOPE_KINDS = frozenset(
    {"text", "media", "presence", "touch", "recall", "read"}
)
EMAIL_RE = re.compile(r"^[^@\s]+@[^@\s]+\.[^@\s]+$")


def validate_email(email: str) -> bool:
    return 3 <= len(email) <= 254 and EMAIL_RE.match(email) is not None


def validate_password(password: str) -> bool:
    return PASSWORD_MIN_LENGTH <= len(password) <= 128


def validate_kind(kind: str) -> bool:
    return kind in ENVELOPE_KINDS


def validate_aad(aad: str) -> bool:
    return 1 <= len(aad) <= 512 and "\n" not in aad
