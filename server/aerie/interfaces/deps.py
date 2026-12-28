"""接口层共享依赖。"""

from __future__ import annotations

from collections.abc import Iterator

from fastapi import Request

from aerie.infrastructure.sqlite.connection import Connection


def get_settings(request: Request):
    return request.app.state.settings


def get_db(request: Request) -> Iterator[Connection]:
    with request.app.state.db.connect() as conn:
        yield conn
