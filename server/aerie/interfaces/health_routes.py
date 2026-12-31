# Copyright 2027 xiaoyu-hue
# SPDX-License-Identifier: Apache-2.0

"""健康检查路由。"""

from __future__ import annotations

from fastapi import APIRouter

router = APIRouter(tags=["health"])


@router.get("/v1/health")
def health() -> dict:
    return {"ok": True}
