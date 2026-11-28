import secrets
from datetime import timedelta

from django.conf import settings
from django.db.models import F
from django.utils import timezone
from django.utils.crypto import constant_time_compare, salted_hmac
from rest_framework import status

from config.errors import ApiError

from .models import PhoneCode, User
from .sms import get_sms_backend


def _hash(phone: str, code: str) -> str:
    return salted_hmac("accounts.phone_code", f"{phone}:{code}", algorithm="sha256").hexdigest()


def request_code(phone: str) -> str:
    """Create and send a sign-in code. Returns the code so the caller can echo it in development."""
    now = timezone.now()
    recent = PhoneCode.objects.filter(phone=phone, created_at__gte=now - timedelta(hours=1))
    last = recent.order_by("-created_at").first()
    if last is not None:
        wait = settings.OTP_RESEND_SECONDS - int((now - last.created_at).total_seconds())
        if wait > 0:
            raise ApiError("code_requested_too_soon", "Wait before asking for another code.",
                           status.HTTP_429_TOO_MANY_REQUESTS, retry_after=wait)
    if recent.count() >= settings.OTP_MAX_PER_HOUR:
        raise ApiError("too_many_codes", "Too many codes requested for this number. Try again in an hour.",
                       status.HTTP_429_TOO_MANY_REQUESTS, retry_after=3600)

    code = "".join(secrets.choice("0123456789") for _ in range(settings.OTP_LENGTH))
    PhoneCode.objects.create(
        phone=phone,
        code_hash=_hash(phone, code),
        expires_at=now + timedelta(seconds=settings.OTP_TTL_SECONDS),
    )
    get_sms_backend().send(phone, f"Tasdiqlash kodi: {code}")
    return code


def verify_code(phone: str, code: str) -> None:
    """Consume the latest live code for this phone, or raise ApiError."""
    now = timezone.now()
    entry = (
        PhoneCode.objects.filter(phone=phone, consumed_at__isnull=True, expires_at__gt=now)
        .order_by("-created_at")
        .first()
    )
    if entry is None:
        raise ApiError("code_expired", "The code has expired. Request a new one.")
    if entry.attempts >= settings.OTP_MAX_ATTEMPTS:
        raise ApiError("too_many_attempts", "Too many wrong attempts. Request a new code.")
    if not constant_time_compare(entry.code_hash, _hash(phone, code)):
        PhoneCode.objects.filter(pk=entry.pk).update(attempts=F("attempts") + 1)
        raise ApiError("invalid_code", "The code is incorrect.")
    entry.consumed_at = now
    entry.save(update_fields=["consumed_at"])


def get_or_create_user(phone: str, full_name: str = "", language: str = "") -> tuple[User, bool]:
    user = User.objects.filter(phone=phone).first()
    if user is not None:
        return user, False
    extra = {"full_name": full_name}
    if language:
        extra["language"] = language
    return User.objects.create_user(phone, **extra), True
