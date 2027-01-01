# Copyright 2027 xiaoyu-hue
# SPDX-License-Identifier: Apache-2.0

"""统一错误响应格式：所有错误均为 {"code","message"}。"""

from __future__ import annotations

from fastapi import FastAPI, Request
from fastapi.exceptions import RequestValidationError
from fastapi.responses import JSONResponse
from starlette.exceptions import HTTPException as StarletteHTTPException

from aerie.application.auth_service import AuthError
from aerie.application.envelope_service import EnvelopeError
from aerie.application.media_service import MediaError
from aerie.application.pair_service import PairError
from aerie.application.recovery_service import RecoveryError

STATUS_CODES = {
    400: "bad_request",
    401: "unauthorized",
    403: "forbidden",
    404: "not_found",
    405: "method_not_allowed",
    409: "conflict",
    413: "payload_too_large",
    422: "invalid_request",
    429: "rate_limited",
}


def _http_error_response(exc: StarletteHTTPException) -> JSONResponse:
    detail = exc.detail
    code = STATUS_CODES.get(exc.status_code, f"http_{exc.status_code}")
    if isinstance(detail, dict) and "code" in detail and "message" in detail:
        code, message = str(detail["code"]), str(detail["message"])
    elif isinstance(detail, str) and detail:
        message = detail
    else:
        message = "请求失败"
    return JSONResponse(
        status_code=exc.status_code,
        content={"code": code, "message": message},
        headers=getattr(exc, "headers", None),
    )


def register_error_handlers(app: FastAPI) -> None:
    @app.exception_handler(RequestValidationError)
    async def handle_validation_error(_request: Request, _exc: RequestValidationError) -> JSONResponse:
        # 不回显原始 input：默认 handler 会把完整请求体嵌进错误详情，
        # 深嵌套 JSON 会触发 jsonable_encoder 递归溢出（500），且泄露内部校验结构。
        return JSONResponse(
            status_code=422,
            content={"code": "invalid_request", "message": "请求字段校验失败"},
        )

    @app.exception_handler(StarletteHTTPException)
    async def handle_http_error(_request: Request, exc: StarletteHTTPException) -> JSONResponse:
        # 框架层 401/404/405 等（含依赖里的 HTTPException）也统一为 {code,message}
        return _http_error_response(exc)

    for error_type in (AuthError, PairError, EnvelopeError, RecoveryError, MediaError):
        app.add_exception_handler(
            error_type,
            lambda _request, exc: JSONResponse(
                status_code=exc.status,
                content={"code": exc.code, "message": exc.message},
            ),
        )
