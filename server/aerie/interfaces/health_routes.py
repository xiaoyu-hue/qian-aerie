# Copyright 2027 xiaoyu-hue and Aerie contributors
# SPDX-License-Identifier: Apache-2.0

"""健康检查路由。"""

from __future__ import annotations

from fastapi import APIRouter, Request

from aerie import __version__

router = APIRouter(tags=["health"])


@router.get("/v1/health")
def health(request: Request) -> dict:
    with request.app.state.db.connect() as conn:
        migrations = conn.execute("SELECT COUNT(*) FROM schema_migrations").fetchone()[0]
    return {"ok": True, "version": __version__, "schema_migrations": migrations}


@router.get("/admin/health")
def admin_health() -> dict:
    return {"ok": True, "scope": "admin"}
