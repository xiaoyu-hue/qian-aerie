# Copyright 2027 xiaoyu-hue
# SPDX-License-Identifier: Apache-2.0

"""应用装配入口。"""

from __future__ import annotations

from contextlib import asynccontextmanager

from fastapi import FastAPI

from aerie import __version__
from aerie.config import Settings, load_settings
from aerie.application.pow_service import PowGuard
from aerie.domain.rules import MAX_REQUEST_BODY_BYTES
from aerie.infrastructure.event_bus import EventBus
from aerie.infrastructure.sqlite.connection import Database
from aerie.interfaces import (
    account_routes,
    auth_routes,
    envelope_routes,
    event_routes,
    media_routes,
    pair_routes,
    presence_routes,
    recovery_routes,
)
from aerie.interfaces.body_limit import MaxBodySizeMiddleware
from aerie.interfaces.errors import register_error_handlers
from aerie.interfaces.health_routes import router as health_router
from aerie.interfaces.rate_limit import RateLimitMiddleware

ROUTERS = (
    health_router,
    auth_routes.router,
    pair_routes.router,
    recovery_routes.router,
    envelope_routes.router,
    media_routes.router,
    presence_routes.router,
    event_routes.router,
    account_routes.router,
)


def create_app(settings: Settings | None = None) -> FastAPI:
    # 配置只在创建应用时解析一次；测试或部署需要不同配置时直接传入 Settings
    resolved = settings if settings is not None else load_settings()

    @asynccontextmanager
    async def lifespan(app: FastAPI):
        for path in (resolved.db_path.parent, resolved.blob_dir, resolved.log_dir):
            path.mkdir(parents=True, exist_ok=True)
        db = Database(resolved.db_path)
        db.initialize()
        app.state.settings = resolved
        app.state.db = db
        app.state.bus = EventBus()
        if resolved.pow_enabled:
            app.state.pow_guard = PowGuard(resolved.pow_secret)
        yield

    app = FastAPI(title="栖安 · Aerie", version=__version__, lifespan=lifespan)
    app.add_middleware(MaxBodySizeMiddleware, max_bytes=MAX_REQUEST_BODY_BYTES)
    if resolved.rate_limit_enabled:
        app.add_middleware(RateLimitMiddleware)
    register_error_handlers(app)
    for router in ROUTERS:
        app.include_router(router)
    return app


app = create_app()
