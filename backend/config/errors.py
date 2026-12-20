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


def _first_codes(codes, prefix: str = "") -> dict[str, str]:
    """{"name": "max_length", "items.2": "blank"}: the first error code of every field, so the
    apps can say in their own words what is wrong (too long, empty, out of range)."""
    out: dict[str, str] = {}
    if isinstance(codes, dict):
        for key, value in codes.items():
            out.update(_first_codes(value, f"{prefix}.{key}" if prefix else str(key)))
    elif isinstance(codes, list):
        for index, value in enumerate(codes):
            if isinstance(value, (dict, list)):
                out.update(_first_codes(value, f"{prefix}.{index}" if prefix else str(index)))
            else:
                out.setdefault(prefix or "non_field_errors", str(value))
    else:
        out.setdefault(prefix or "non_field_errors", str(codes))
    return out


def exception_handler(exc, context):
    response = drf_exception_handler(exc, context)
    if response is None:
        return None
    if isinstance(exc, ValidationError):
        response.data = {
            "code": "validation_error",
            "detail": "Invalid input.",
            "fields": response.data,
            "problems": _first_codes(exc.get_codes()),
        }
    elif isinstance(exc, ApiError):
        response.data = {"code": exc.detail.code, "detail": str(exc.detail), **exc.extra}
    else:
        detail = response.data.get("detail", "") if isinstance(response.data, dict) else ""
        code = getattr(detail, "code", None) or getattr(exc, "default_code", "error")
        response.data = {"code": code, "detail": str(detail)}
    return response
