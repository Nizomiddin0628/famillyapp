import logging
import re
import secrets
import uuid
import zoneinfo
from datetime import timedelta

from django.conf import settings
from django.core.cache import cache
from django.db import IntegrityError, transaction
from django.utils import timezone
from django.utils.crypto import constant_time_compare, salted_hmac
from rest_framework import status
from rest_framework_simplejwt.exceptions import TokenError
from rest_framework_simplejwt.settings import api_settings as jwt_settings
from rest_framework_simplejwt.tokens import RefreshToken

from config.errors import ApiError

from .models import AuthSession, PhoneCode, User
from .phone import normalize_phone
from .sms import get_sms_backend

SESSION_TOUCH_SECONDS = 3600  # how often a refresh may write last_used_at
REQUEST_LOCK_SECONDS = 45  # longer than the slowest SMS send (two tries of 15 s each)
BUDGET_ZONE = zoneinfo.ZoneInfo("Asia/Tashkent")  # the day of the daily SMS limit

logger = logging.getLogger(__name__)


def _hash(phone: str, code: str) -> str:
    return salted_hmac("accounts.phone_code", f"{phone}:{code}", algorithm="sha256").hexdigest()


def request_code(phone: str) -> str:
    """Create and send a sign-in code. Returns the code so the caller can echo it in development."""
    codes = settings.SMS_COUNTRY_CODES
    if codes and not any(phone.startswith(f"+{code}") for code in codes):
        raise ApiError("country_not_supported", "Sign-in works only with phone numbers of the supported countries.",
                       countries=[f"+{code}" for code in codes])
    # One request at a time per number: without this, requests sent at the same moment all pass the
    # checks below before any of them has saved its code, and each sends (and pays for) an SMS.
    lock = f"otp-request:{phone}"
    if not cache.add(lock, 1, REQUEST_LOCK_SECONDS):
        raise ApiError("code_requested_too_soon", "Wait before asking for another code.",
                       status.HTTP_429_TOO_MANY_REQUESTS, retry_after=settings.OTP_RESEND_SECONDS)
    try:
        return _request_code(phone)
    finally:
        cache.delete(lock)


def _request_code(phone: str) -> str:
    now = timezone.now()
    today = PhoneCode.objects.filter(phone=phone, created_at__gte=now - timedelta(days=1))
    recent = today.filter(created_at__gte=now - timedelta(hours=1))
    last = recent.order_by("-created_at").first()
    if last is not None:
        wait = settings.OTP_RESEND_SECONDS - int((now - last.created_at).total_seconds())
        if wait > 0:
            raise ApiError("code_requested_too_soon", "Wait before asking for another code.",
                           status.HTTP_429_TOO_MANY_REQUESTS, retry_after=wait)
    if recent.count() >= settings.OTP_MAX_PER_HOUR:
        raise ApiError("too_many_codes", "Too many codes requested for this number. Try again in an hour.",
                       status.HTTP_429_TOO_MANY_REQUESTS, retry_after=3600)
    if today.count() >= settings.OTP_MAX_PER_DAY:
        raise ApiError("too_many_codes", "Too many codes requested for this number. Try again tomorrow.",
                       status.HTTP_429_TOO_MANY_REQUESTS, retry_after=24 * 3600)

    fixed = fixed_code(phone)
    if fixed is None and not _within_daily_budget():
        raise ApiError("sms_limit_reached", "Codes cannot be sent right now. Try again later.",
                       status.HTTP_503_SERVICE_UNAVAILABLE)

    code = fixed or "".join(secrets.choice("0123456789") for _ in range(settings.OTP_LENGTH))
    PhoneCode.objects.create(
        phone=phone,
        code_hash=_hash(phone, code),
        expires_at=now + timedelta(seconds=settings.OTP_TTL_SECONDS),
    )
    if fixed is None:
        get_sms_backend().send(phone, settings.SMS_CODE_TEXT.format(code=code))
    else:
        logger.info("Sign-in code for the test number %s: fixed in OTP_TEST_CODES, no SMS sent", phone)
    return code


def parse_test_code(entry: str) -> tuple[str, str] | None:
    """One OTP_TEST_CODES entry as (number in +998... form, 6 digits), or None when it is not that."""
    number, separator, code = entry.partition(":")
    if not separator or not re.fullmatch(r"[0-9]{%d}" % settings.OTP_LENGTH, code.strip()):
        return None
    try:
        return normalize_phone(number), code.strip()
    except ValueError:
        return None


def fixed_code(phone: str) -> str | None:
    """The fixed code of a test number (OTP_TEST_CODES), or None for an ordinary number."""
    for entry in settings.OTP_TEST_CODES:
        parsed = parse_test_code(entry)
        if parsed is not None and parsed[0] == phone:
            return parsed[1]
    return None


def _within_daily_budget() -> bool:
    """Count one more SMS for today; False once the day's limit (SMS_DAILY_LIMIT) is used up.

    The counter lives in the cache (Redis on the server), so all workers share it and counting
    costs no database query. The team hears about a used-up limit once a day.
    """
    limit = settings.SMS_DAILY_LIMIT
    if limit <= 0:
        return True
    day = timezone.now().astimezone(BUDGET_ZONE).date().isoformat()
    key = f"sms-sent:{day}"
    cache.add(key, 0, 2 * 24 * 3600)
    try:
        sent = cache.incr(key)
    except ValueError:  # the key vanished between the two calls
        cache.set(key, 1, 2 * 24 * 3600)
        sent = 1
    if sent <= limit:
        return True
    if cache.add(f"sms-limit-told:{day}", 1, 2 * 24 * 3600):
        logger.error(
            "The daily limit of %s sign-in SMS is used up: no more codes are sent until midnight in Tashkent. "
            "If this is real demand, raise SMS_DAILY_LIMIT in .env; if not, someone is abusing the sign-in.",
            limit,
        )
    return False


def sms_allowed() -> bool:
    """For other SMS than sign-in codes (Bog'cha va maktab): counts against the same daily limit."""
    return _within_daily_budget()


def verify_code(phone: str, code: str) -> None:
    """Consume the latest live code for this phone, or raise ApiError.

    The code's row is locked while it is checked, so guesses sent at the same moment are counted
    one by one and never get more than OTP_MAX_ATTEMPTS tries between them. The count is saved
    before the error is raised (an error raised inside the transaction would undo it).
    """
    now = timezone.now()
    error = None
    with transaction.atomic():
        entry = (
            PhoneCode.objects.select_for_update()
            .filter(phone=phone, consumed_at__isnull=True, expires_at__gt=now)
            .order_by("-created_at")
            .first()
        )
        if entry is None:
            error = ApiError("code_expired", "The code has expired. Request a new one.")
        elif entry.attempts >= settings.OTP_MAX_ATTEMPTS:
            error = ApiError("too_many_attempts", "Too many wrong attempts. Request a new code.")
        elif not constant_time_compare(entry.code_hash, _hash(phone, code)):
            entry.attempts += 1
            entry.save(update_fields=["attempts"])
            error = ApiError("invalid_code", "The code is incorrect.")
        else:
            entry.consumed_at = now
            entry.save(update_fields=["consumed_at"])
    if error is not None:
        raise error


def get_or_create_user(phone: str, full_name: str = "", language: str = "") -> tuple[User, bool]:
    user = User.objects.filter(phone=phone).first()
    if user is not None:
        return user, False
    extra = {"full_name": full_name}
    if language:
        extra["language"] = language
    try:
        with transaction.atomic():
            return User.objects.create_user(phone, **extra), True
    except IntegrityError:  # created by a sign-in running at the same moment
        return User.objects.get(phone=phone), False


# --- Sessions and tokens ----------------------------------------------------------------


def start_session(user: User, user_agent: str = "") -> dict:
    """Open a session and return its tokens. Both tokens carry the session id as "sid"."""
    session = AuthSession.objects.create(user=user, user_agent=user_agent[:200])
    refresh = RefreshToken.for_user(user)
    refresh["sid"] = str(session.id)
    return {"access": str(refresh.access_token), "refresh": str(refresh)}


def _session_ended() -> ApiError:
    return ApiError("session_ended", "This sign-in has ended. Sign in again.", status.HTTP_401_UNAUTHORIZED)


def refresh_access(raw_refresh: str) -> dict:
    """New access token for a refresh token whose session is still open and whose user is active.

    A refresh token in the second half of its life comes back with a new one for the same session
    ("refresh"): a phone that is used stays signed in. Before this every sign-in ended 90 days
    after it was made, in the middle of use, and the parent had to wait for an SMS again.
    """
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
    tokens = {"access": str(refresh.access_token)}
    if refresh["exp"] - now.timestamp() < jwt_settings.REFRESH_TOKEN_LIFETIME.total_seconds() / 2:
        fresh = RefreshToken.for_user(session.user)
        fresh["sid"] = str(session.id)
        tokens["refresh"] = str(fresh)
    return tokens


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
    from families.models import Child, Family, Membership
    from push import services as push
    from tasks import photos

    doomed = []
    for membership in Membership.objects.filter(user=user):
        others = Membership.objects.filter(family_id=membership.family_id, role=Membership.Role.PARENT).exclude(user=user)
        if membership.role == Membership.Role.PARENT and not others.exists():
            doomed.append(membership.family_id)
        else:
            membership.delete()
    children = list(Child.objects.filter(family_id__in=doomed).values_list("pk", flat=True))
    for child_id in children:
        push.notify_child(child_id, "unpaired")  # the phones go back to the pairing screen at once
    Family.objects.filter(pk__in=doomed).delete()
    # Every photo of these children, handed in or only uploaded.
    transaction.on_commit(lambda: [photos.delete_all_of(child_id) for child_id in children])

    from tgbot.models import TelegramLink

    TelegramLink.objects.filter(user=user).delete()
    PhoneCode.objects.filter(phone=user.phone).delete()
    AuthSession.objects.filter(user=user).update(revoked_at=timezone.now(), fcm_token="")
    # Not a phone number: nobody can sign in with it. The end of the id is its random part (the
    # start is the creation time, which two accounts made in the same millisecond share).
    user.phone = f"x{user.pk.hex[-15:]}"
    user.full_name = ""
    user.is_active = False
    user.set_unusable_password()
    user.save()


def end_all_sessions(user: User) -> int:
    return AuthSession.objects.filter(user=user, revoked_at__isnull=True).update(revoked_at=timezone.now())
