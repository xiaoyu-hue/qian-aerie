# Copyright 2027 xiaoyu-hue and Aerie contributors
# SPDX-License-Identifier: Apache-2.0

"""统一错误响应格式。"""

from __future__ import annotations

from fastapi import FastAPI, Request
from fastapi.responses import JSONResponse

from aerie.application.auth_service import AuthError
from aerie.application.envelope_service import EnvelopeError
from aerie.application.media_service import MediaError
from aerie.application.pair_service import PairError
from aerie.application.recovery_service import RecoveryError


class AppError(Exception):
    def __init__(self, code: str, message: str, status: int = 400) -> None:
        super().__init__(message)
        self.code = code
        self.message = message
        self.status = status


def register_error_handlers(app: FastAPI) -> None:
    @app.exception_handler(AppError)
    async def handle_app_error(_request: Request, exc: AppError) -> JSONResponse:
        return JSONResponse(
            status_code=exc.status,
            content={"code": exc.code, "message": exc.message},
        )

    for error_type in (AuthError, PairError, EnvelopeError, RecoveryError, MediaError):
        app.add_exception_handler(
            error_type,
            lambda _request, exc: JSONResponse(
                status_code=exc.status,
                content={"code": exc.code, "message": exc.message},
            ),
        )
