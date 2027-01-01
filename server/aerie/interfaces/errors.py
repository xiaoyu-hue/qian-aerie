# Copyright 2027 xiaoyu-hue
# SPDX-License-Identifier: Apache-2.0

"""统一错误响应格式。"""

from __future__ import annotations

from fastapi import FastAPI, Request
from fastapi.exceptions import RequestValidationError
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
    @app.exception_handler(RequestValidationError)
    async def handle_validation_error(_request: Request, _exc: RequestValidationError) -> JSONResponse:
        # 不回显原始 input：默认 handler 会把完整请求体嵌进错误详情，
        # 深嵌套 JSON 会触发 jsonable_encoder 递归溢出（500），且泄露内部校验结构。
        return JSONResponse(
            status_code=422,
            content={"code": "invalid_request", "message": "请求字段校验失败"},
        )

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
