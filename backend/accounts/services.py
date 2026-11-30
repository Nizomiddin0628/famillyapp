import secrets
import uuid
from datetime import timedelta

from django.conf import settings
from django.db import transaction
from django.db.models import F
from django.utils import timezone
from django.utils.crypto import constant_time_compare, salted_hmac
from rest_framework import status
from rest_framework_simplejwt.exceptions import TokenError
from rest_framework_simplejwt.settings import api_settings as jwt_settings
from rest_framework_simplejwt.tokens import RefreshToken

from config.errors import ApiError

from .models import AuthSession, PhoneCode, User
from .sms import get_sms_backend

SESSION_TOUCH_SECONDS = 3600  # how often a refresh may write last_used_at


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
    get_sms_backend().send(phone, settings.SMS_CODE_TEXT.format(code=code))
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


# --- Sessions and tokens ----------------------------------------------------------------


def start_session(user: User, user_agent: str = "") -> dict:
    """Open a session and return its tokens. Both tokens carry the session id as "sid"."""
    session = AuthSession.objects.create(user=user, user_agent=user_agent[:200])
    refresh = RefreshToken.for_user(user)
    refresh["sid"] = str(session.id)
    return {"access": str(refresh.access_token), "refresh": str(refresh)}


def _session_ended() -> ApiError:
    return ApiError("session_ended", "This sign-in has ended. Sign in again.", status.HTTP_401_UNAUTHORIZED)


def refresh_access(raw_refresh: str) -> str:
    """New access token for a refresh token whose session is still open and whose user is active."""
    try:
        refresh = RefreshToken(raw_refresh)
        session_id = uuid.UUID(str(refresh.get("sid")))
    except (TokenError, ValueError) as exc:
        raise _session_ended() from exc
    session = AuthSession.objects.select_related("user").filter(pk=session_id).first()
    if (
        session is None
        or session.revoked_at is not None
        or not session.user.is_active
        or str(session.user_id) != str(refresh.get(jwt_settings.USER_ID_CLAIM))
    ):
        raise _session_ended()
    now = timezone.now()
    if now - session.last_used_at > timedelta(seconds=SESSION_TOUCH_SECONDS):
        AuthSession.objects.filter(pk=session.pk).update(last_used_at=now)
    return str(refresh.access_token)


def end_session(session_id) -> None:
    AuthSession.objects.filter(pk=session_id, revoked_at__isnull=True).update(revoked_at=timezone.now(), fcm_token="")


def set_push_token(session_id, token: str) -> None:
    """Remember where to send this phone's notifications. A token moves with the phone, so it is
    taken away from any older sign-in that still had it (no double notifications)."""
    if token:
        AuthSession.objects.filter(fcm_token=token).exclude(pk=session_id).update(fcm_token="")
    AuthSession.objects.filter(pk=session_id).update(fcm_token=token)


@transaction.atomic
def delete_account(user: User) -> None:
    """Delete an account (the stores require this to be possible from the app).

    A family where this adult is the only parent is deleted with everything in it: children,
    phones, tasks, photos, locations. In a family with another parent, only the membership goes.
    The user row stays as an empty, disabled record because tasks and rewards elsewhere name their
    author; the phone number is freed, so the person can sign up again later.
    """
    from families.models import Family, Membership
    from tasks import photos
    from tasks.models import TaskSubmission

    doomed = []
    for membership in Membership.objects.filter(user=user):
        others = Membership.objects.filter(family_id=membership.family_id, role=Membership.Role.PARENT).exclude(user=user)
        if membership.role == Membership.Role.PARENT and not others.exists():
            doomed.append(membership.family_id)
        else:
            membership.delete()
    keys = list(
        TaskSubmission.objects.filter(task__family_id__in=doomed).exclude(photo_key="").values_list("photo_key", flat=True)
    )
    Family.objects.filter(pk__in=doomed).delete()
    transaction.on_commit(lambda: [photos.delete(key) for key in keys])

    from tgbot.models import TelegramLink

    TelegramLink.objects.filter(user=user).delete()
    PhoneCode.objects.filter(phone=user.phone).delete()
    AuthSession.objects.filter(user=user).update(revoked_at=timezone.now(), fcm_token="")
    user.phone = f"x{user.pk.hex[:15]}"  # not a phone number: nobody can sign in with it
    user.full_name = ""
    user.is_active = False
    user.set_unusable_password()
    user.save()


def end_all_sessions(user: User) -> int:
    return AuthSession.objects.filter(user=user, revoked_at__isnull=True).update(revoked_at=timezone.now())
