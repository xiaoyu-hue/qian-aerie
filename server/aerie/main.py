"""应用装配入口。"""

from __future__ import annotations

from contextlib import asynccontextmanager

from fastapi import FastAPI

from aerie import __version__
from aerie.config import load_settings
from aerie.infrastructure.sqlite.connection import Database
from aerie.interfaces.health_routes import router as health_router


@asynccontextmanager
async def lifespan(app: FastAPI):
    settings = load_settings()
    for path in (settings.db_path.parent, settings.blob_dir, settings.log_dir):
        path.mkdir(parents=True, exist_ok=True)
    db = Database(settings.db_path)
    db.initialize()
    app.state.settings = settings
    app.state.db = db
    yield


def create_app() -> FastAPI:
    app = FastAPI(title="栖安 · Aerie", version=__version__, lifespan=lifespan)
    app.include_router(health_router)
    return app


app = create_app()
