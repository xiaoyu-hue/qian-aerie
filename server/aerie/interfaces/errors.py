"""统一错误响应格式。"""

from __future__ import annotations

from fastapi.responses import JSONResponse


def error_response(code: str, message: str, status: int = 400) -> JSONResponse:
    return JSONResponse(
        status_code=status,
        content={"code": code, "message": message},
    )
