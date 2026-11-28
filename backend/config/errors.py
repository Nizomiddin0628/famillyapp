"""One error shape for every API response: {"code": "...", "detail": "...", ...}.

The mobile apps switch on `code` and show their own localized text, so codes are stable
and `detail` is only a developer-facing English message.
"""
from rest_framework import status
from rest_framework.exceptions import APIException, ValidationError
from rest_framework.views import exception_handler as drf_exception_handler


class ApiError(APIException):
    status_code = status.HTTP_400_BAD_REQUEST

    def __init__(self, code: str, detail: str, status_code: int | None = None, **extra):
        super().__init__(detail=detail, code=code)
        if status_code is not None:
            self.status_code = status_code
        self.extra = extra


def exception_handler(exc, context):
    response = drf_exception_handler(exc, context)
    if response is None:
        return None
    if isinstance(exc, ValidationError):
        response.data = {"code": "validation_error", "detail": "Invalid input.", "fields": response.data}
    elif isinstance(exc, ApiError):
        response.data = {"code": exc.detail.code, "detail": str(exc.detail), **exc.extra}
    else:
        detail = response.data.get("detail", "") if isinstance(response.data, dict) else ""
        code = getattr(detail, "code", None) or getattr(exc, "default_code", "error")
        response.data = {"code": code, "detail": str(detail)}
    return response
