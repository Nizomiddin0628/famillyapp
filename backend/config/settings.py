"""Settings for the family app backend. Everything environment-specific comes from .env."""
import sys
from datetime import timedelta
from pathlib import Path
from urllib.parse import unquote, urlparse

from django.core.exceptions import ImproperlyConfigured

from .env import env, env_bool, env_int, env_list, load_env_file

BASE_DIR = Path(__file__).resolve().parent.parent
load_env_file(BASE_DIR / ".env")

RUNNING_TESTS = "test" in sys.argv
DEBUG = env_bool("DEBUG", False)

SECRET_KEY = env("SECRET_KEY")
if not SECRET_KEY:
    if DEBUG or RUNNING_TESTS:
        SECRET_KEY = "dev-only-insecure-key-do-not-use-in-production"
    else:
        raise ImproperlyConfigured("SECRET_KEY must be set in .env when DEBUG is off.")

ALLOWED_HOSTS = env_list("ALLOWED_HOSTS", "localhost,127.0.0.1")
CSRF_TRUSTED_ORIGINS = env_list("CSRF_TRUSTED_ORIGINS")

INSTALLED_APPS = [
    "django.contrib.admin",
    "django.contrib.auth",
    "django.contrib.contenttypes",
    "django.contrib.sessions",
    "django.contrib.messages",
    "django.contrib.staticfiles",
    "rest_framework",
    "drf_spectacular",
    "accounts",
    "families",
    "tasks",
    "rewards",
    "rules",
    "activity",
    "health",
    "billing",
    "push",
    "tgbot",
    "support",
    "kinder",
    "care",
    "games",
    "words",
    "languages",
    "diary",
    "parenting",
]

MIDDLEWARE = [
    "django.middleware.security.SecurityMiddleware",
    "config.middleware.ApiLevelMiddleware",
    "django.contrib.sessions.middleware.SessionMiddleware",
    "django.middleware.common.CommonMiddleware",
    "django.middleware.csrf.CsrfViewMiddleware",
    "django.contrib.auth.middleware.AuthenticationMiddleware",
    "django.contrib.messages.middleware.MessageMiddleware",
    "django.middleware.clickjacking.XFrameOptionsMiddleware",
]

ROOT_URLCONF = "config.urls"
WSGI_APPLICATION = "config.wsgi.application"

TEMPLATES = [
    {
        "BACKEND": "django.template.backends.django.DjangoTemplates",
        "DIRS": [],
        "APP_DIRS": True,
        "OPTIONS": {
            "context_processors": [
                "django.template.context_processors.request",
                "django.contrib.auth.context_processors.auth",
                "django.contrib.messages.context_processors.messages",
            ],
        },
    },
]


def database_from_url(url: str) -> dict:
    """SQLite when DATABASE_URL is empty (development, small server), PostgreSQL otherwise."""
    if not url:
        return {
            "ENGINE": "django.db.backends.sqlite3",
            # On the server the file lives outside the code folder, where the service user may write.
            "NAME": env("SQLITE_PATH") or BASE_DIR / "db.sqlite3",
            "OPTIONS": {
                # Several gunicorn workers share one file: wait for locks instead of failing at once.
                "timeout": 20,
                "transaction_mode": "IMMEDIATE",
                "init_command": "PRAGMA journal_mode=WAL; PRAGMA synchronous=NORMAL;",
            },
        }
    parsed = urlparse(url)
    if parsed.scheme not in {"postgres", "postgresql"}:
        raise ImproperlyConfigured("DATABASE_URL must start with postgres:// or be empty.")
    return {
        "ENGINE": "django.db.backends.postgresql",
        "NAME": parsed.path.lstrip("/"),
        "USER": unquote(parsed.username or ""),
        "PASSWORD": unquote(parsed.password or ""),
        "HOST": parsed.hostname or "",
        "PORT": str(parsed.port or ""),
        # Keep connections open between requests; check them before reuse after a restart of PostgreSQL.
        "CONN_MAX_AGE": 60,
        "CONN_HEALTH_CHECKS": True,
        "OPTIONS": {"connect_timeout": 5},
    }


DATABASES = {"default": database_from_url(env("DATABASE_URL"))}

# Redis keeps rate-limit counters and cached plans shared between all workers and servers.
# Without it each worker counts on its own, which is fine for development only.
REDIS_URL = env("REDIS_URL")
if REDIS_URL:
    CACHES = {
        "default": {
            "BACKEND": "django.core.cache.backends.redis.RedisCache",
            "LOCATION": REDIS_URL,
            "KEY_PREFIX": "famillyapp",
            "TIMEOUT": 300,
        }
    }
else:
    CACHES = {"default": {"BACKEND": "django.core.cache.backends.locmem.LocMemCache"}}
DEFAULT_AUTO_FIELD = "django.db.models.BigAutoField"
AUTH_USER_MODEL = "accounts.User"

# Staff sign in to /admin/ with a password; app users never have one (they use SMS codes).
AUTH_PASSWORD_VALIDATORS = [
    {"NAME": "django.contrib.auth.password_validation.MinimumLengthValidator", "OPTIONS": {"min_length": 10}},
    {"NAME": "django.contrib.auth.password_validation.CommonPasswordValidator"},
]

LANGUAGE_CODE = "en-us"
TIME_ZONE = "UTC"
USE_I18N = True
USE_TZ = True

STATIC_URL = "static/"
STATIC_ROOT = BASE_DIR / "staticfiles"

# --- Security -----------------------------------------------------------------
SECURE_PROXY_SSL_HEADER = ("HTTP_X_FORWARDED_PROTO", "https")
COOKIE_SECURE = env_bool("COOKIE_SECURE", not DEBUG)  # set to false only while the server has no HTTPS yet
SESSION_COOKIE_SECURE = COOKIE_SECURE
CSRF_COOKIE_SECURE = COOKIE_SECURE
SECURE_HSTS_SECONDS = env_int("HSTS_SECONDS", 0)  # turn on once the final domain has HTTPS

# --- API ----------------------------------------------------------------------
REST_FRAMEWORK = {
    "DEFAULT_AUTHENTICATION_CLASSES": ["rest_framework_simplejwt.authentication.JWTAuthentication"],
    "DEFAULT_PERMISSION_CLASSES": ["rest_framework.permissions.IsAuthenticated"],
    "DEFAULT_RENDERER_CLASSES": ["rest_framework.renderers.JSONRenderer"],
    "DEFAULT_PARSER_CLASSES": ["rest_framework.parsers.JSONParser"],
    "DEFAULT_SCHEMA_CLASS": "drf_spectacular.openapi.AutoSchema",
    "DEFAULT_THROTTLE_CLASSES": ["rest_framework.throttling.ScopedRateThrottle"],
    # Per IP address. Mobile operators put many customers behind one address (CGNAT), so these
    # stay generous; the real protection is per phone (SMS limits) and the parent's approval (pairing).
    "DEFAULT_THROTTLE_RATES": {
        "auth": env("THROTTLE_AUTH", "60/min"),
        "pair": env("THROTTLE_PAIR", "30/min"),
        "support": env("THROTTLE_SUPPORT", "20/hour"),
        # Task photos per child (not per address). A child hands in a few a day; the cap only stops
        # a broken or hostile phone from filling the disk.
        "photo": env("THROTTLE_PHOTO", "60/day"),
    },
    "EXCEPTION_HANDLER": "config.errors.exception_handler",
    # Caddy sits in front and sets X-Forwarded-For to the real client address. With 1 proxy the
    # throttles count that address, and a client cannot dodge them by sending its own header.
    "NUM_PROXIES": env_int("NUM_PROXIES", 1),
}

SIMPLE_JWT = {
    "ACCESS_TOKEN_LIFETIME": timedelta(minutes=env_int("ACCESS_TOKEN_MINUTES", 30)),
    "REFRESH_TOKEN_LIFETIME": timedelta(days=env_int("REFRESH_TOKEN_DAYS", 90)),
    "UPDATE_LAST_LOGIN": False,
}

DOCS_PUBLIC = env_bool("DOCS_PUBLIC", DEBUG)
SPECTACULAR_SETTINGS = {
    "TITLE": "Family app API",
    "DESCRIPTION": "Backend for the parent app and the child companion app.",
    "VERSION": "0.10.1",
    "SERVE_INCLUDE_SCHEMA": False,
    "COMPONENT_SPLIT_REQUEST": True,
    "SERVE_PERMISSIONS": [
        "rest_framework.permissions.AllowAny" if DOCS_PUBLIC else "rest_framework.permissions.IsAdminUser"
    ],
    "SERVE_AUTHENTICATION": ["rest_framework.authentication.SessionAuthentication"],
    # Several models have a "status" field; give each set of values its own clear name.
    "ENUM_NAME_OVERRIDES": {
        "DeviceStatusEnum": "families.models.Device.Status",
        "SubmissionStatusEnum": "tasks.models.TaskSubmission.Status",
        "RewardStatusEnum": "rewards.models.Reward.Status",
        "SupportKindEnum": "support.models.SupportRequest.Kind",
        "DeviceAlertKindEnum": ["protection_off", "uninstall_attempt"],
        "WorkoutKindEnum": "health.models.Kind",
        "PersonKindEnum": ["child", "adult"],
        "AttendanceStatusEnum": "kinder.models.Attendance.Status",
        "StandingNoteKindEnum": "kinder.models.StandingNote.Kind",
    },
}

# --- Sign-in by SMS code --------------------------------------------------------
SMS_BACKEND = env("SMS_BACKEND", "accounts.sms.ConsoleSmsBackend")
# Must be exactly the template approved by the SMS provider; {code} is replaced by the digits.
SMS_CODE_TEXT = env("SMS_CODE_TEXT", "Tasdiqlash kodi: {code}")
# Eskiz.uz (SMS_BACKEND=accounts.sms.EskizSmsBackend). 4546 is Eskiz's shared sender name.
ESKIZ_EMAIL = env("ESKIZ_EMAIL")
ESKIZ_PASSWORD = env("ESKIZ_PASSWORD")
ESKIZ_FROM = env("ESKIZ_FROM", "4546")
DEFAULT_PHONE_COUNTRY_CODE = env("DEFAULT_PHONE_COUNTRY_CODE", "998")
# Codes go only to numbers of these countries (comma-separated calling codes). An SMS abroad costs
# many times more, and sending to foreign numbers is how SMS fraud drains an account. Empty = any country.
SMS_COUNTRY_CODES = env_list("SMS_COUNTRY_CODES", "998")
# All sign-in SMS together per day (the day in Tashkent). When it is reached, no more codes go out
# until midnight and the team is told once. 0 = no limit.
SMS_DAILY_LIMIT = env_int("SMS_DAILY_LIMIT", 2000)
OTP_LENGTH = 6
OTP_TTL_SECONDS = env_int("OTP_TTL_SECONDS", 300)
OTP_RESEND_SECONDS = env_int("OTP_RESEND_SECONDS", 60)
OTP_MAX_PER_HOUR = env_int("OTP_MAX_PER_HOUR", 5)
# Per number in 24 hours: stops endless SMS to one number (each one costs money and annoys its owner).
OTP_MAX_PER_DAY = env_int("OTP_MAX_PER_DAY", 10)
OTP_MAX_ATTEMPTS = env_int("OTP_MAX_ATTEMPTS", 5)
# Development only: return the code in the API response so the apps can be tested before an SMS provider is connected.
OTP_DEBUG_ECHO = env_bool("OTP_DEBUG_ECHO", False)
# Test numbers: a fixed code instead of an SMS, for testing on real phones before an SMS provider
# is connected and for Google Play's reviewers. "number:code" pairs, comma-separated, for example
# +998901234567:246810. Only these numbers; the limits per number still hold, so a fixed code can
# be guessed no faster than an SMS one. Wrong entries are left out and named by `manage.py check`.
OTP_TEST_CODES = env_list("OTP_TEST_CODES", "")

# --- Push notifications -----------------------------------------------------------
# Console = write to the server log. Firebase: push.backends.FcmBackend and FCM_CREDENTIALS_FILE,
# the JSON key of a service account (Firebase console > Project settings > Service accounts).
PUSH_BACKEND = env("PUSH_BACKEND", "push.backends.ConsoleBackend")
FCM_CREDENTIALS_FILE = env("FCM_CREDENTIALS_FILE")
# Send in the request thread instead of a background pool (tests).
PUSH_SYNC = env_bool("PUSH_SYNC", RUNNING_TESTS)

# --- Telegram --------------------------------------------------------------------
# The bot sends weekly reports to parents; the same bot sends server errors and new support
# requests to the team's chat. Empty token = messages only go to the server log.
# YouTube Data API key: video lessons find videos by subject (diary/videos.py). Empty = only the
# videos, playlists and channels the parents allowed.
YOUTUBE_API_KEY = env("YOUTUBE_API_KEY", "")

TELEGRAM_BOT_TOKEN = env("TELEGRAM_BOT_TOKEN")
TELEGRAM_BOT_USERNAME = env("TELEGRAM_BOT_USERNAME")  # without @
TELEGRAM_WEBHOOK_SECRET = env("TELEGRAM_WEBHOOK_SECRET")
TELEGRAM_ALERT_CHAT_ID = env("TELEGRAM_ALERT_CHAT_ID")  # the team's chat (a group id starts with -100)
# This server's address as the world sees it, for the bot's webhook.
PUBLIC_URL = env("PUBLIC_URL") or (f"https://{ALLOWED_HOSTS[0]}" if ALLOWED_HOSTS and ALLOWED_HOSTS[0] not in ("localhost", "127.0.0.1") else "")

# --- Pairing a child's phone ----------------------------------------------------
PAIRING_CODE_TTL_SECONDS = env_int("PAIRING_CODE_TTL_SECONDS", 600)
# The pairing QR code is a link to this server (/p/<code>). The Android app's package (one app
# for parents and children since 0.4) is named on that page's "open in the app" button. With the
# SHA-256 fingerprints of the certificates the app is signed with (comma-separated), Android
# opens the link straight in the app.
ANDROID_APP_PACKAGE = env("ANDROID_APP_PACKAGE", "uz.famillyapp.app")
ANDROID_APP_CERT_SHA256 = env_list("ANDROID_APP_CERT_SHA256", "")

# Who runs the service and how to reach them: shown on /privacy/ and /terms/.
OPERATOR_NAME = env("OPERATOR_NAME", "")
SUPPORT_CONTACT = env("SUPPORT_CONTACT", "")
# A phone that used a code waits this long for a parent to approve it, then it has to pair again.
PENDING_DEVICE_TTL_SECONDS = env_int("PENDING_DEVICE_TTL_SECONDS", 900)
# A heartbeat writes to the database at most this often unless something changed.
HEARTBEAT_WRITE_SECONDS = env_int("HEARTBEAT_WRITE_SECONDS", 120)
# Parents are told when a connected phone has not checked in for this long (and was not switched off).
DEVICE_SILENT_MINUTES = env_int("DEVICE_SILENT_MINUTES", 30)
# How often a connected phone gets a quiet ping, to find out within hours when Birga was removed from it.
DEVICE_PING_HOURS = env_int("DEVICE_PING_HOURS", 3)
# A dead push token of a phone seen within this time is a replaced token, not a removed app.
APP_REMOVED_QUIET_MINUTES = env_int("APP_REMOVED_QUIET_MINUTES", 20)

# Code for another adult to join a family.
INVITE_TTL_SECONDS = env_int("INVITE_TTL_SECONDS", 7 * 24 * 3600)

# Safety caps that hold even for a plan without a limit (abuse protection).
MAX_CHILDREN_PER_FAMILY = 10
MAX_ADULTS_PER_FAMILY = 10
MAX_DEVICES_PER_CHILD = 5
# The team's own phone numbers, comma-separated (+998901234567 or 901234567): a family in which one
# of them is a parent has every feature and no plan limits, and the test family (families/demo.py)
# has the same. Kept only in .env, never in the code, because the repository is public;
# deploy/set-unlimited.sh changes this one line. Such families still stop at TEAM_MAX_PER_FAMILY
# children, adults and phones per child, so a mistake cannot fill the database.
# Off for now (the owner's decision, Dec 16): every family has every Premium feature with no plan
# limits, only the safety caps above. PLAN_LIMITS=true in .env switches the plans on again.
# The tests run with the plans on.
PLAN_LIMITS = env_bool("PLAN_LIMITS", RUNNING_TESTS)
UNLIMITED_PHONES = env_list("UNLIMITED_PHONES", "")
TEAM_MAX_PER_FAMILY = 50
# An adult starts one family and may be invited into others (two sets of grandchildren, say).
MAX_FAMILIES_PER_ADULT = 5

# --- Tasks, photos and rewards ----------------------------------------------------
# Task photos. On the server: /var/lib/famillyapp/media (server-install.sh sets it). Cloudflare R2
# can take over later by changing the default storage; the code only uses Django's storage API.
MEDIA_ROOT = env("MEDIA_ROOT") or BASE_DIR / "media"
# The child app shrinks photos to about 200 KB; anything much bigger is refused.
TASK_PHOTO_MAX_BYTES = env_int("TASK_PHOTO_MAX_BYTES", 1_500_000)
# Photos are deleted this many days after upload, whatever happened to the task.
TASK_PHOTO_RETENTION_DAYS = env_int("TASK_PHOTO_RETENTION_DAYS", 7)
# A late phone may still hand in yesterday's task (it was offline at midnight), but not older ones.
TASK_SUBMIT_DAYS_BACK = 1

# Safety caps per child (abuse protection, not plan limits).
MAX_ACTIVE_TASKS_PER_CHILD = 100
MAX_OPEN_REWARDS_PER_CHILD = 30
MAX_APP_RULES_PER_CHILD = 500
MAX_ALLOWED_ITEMS_PER_CHILD = 300
MAX_INSTALLED_APPS = 1000
# Usage a phone may still send for past days (it may have been offline).
USAGE_DAYS_BACK = 7

# --- Keeping data ---------------------------------------------------------------
LOCATION_RETENTION_DAYS = env_int("LOCATION_RETENTION_DAYS", 30)
USAGE_RETENTION_DAYS = env_int("USAGE_RETENTION_DAYS", 180)
ALERT_RETENTION_DAYS = env_int("ALERT_RETENTION_DAYS", 90)
# Bog'cha va maktab: notes to the teacher (food, medicine, pick-up), replies, attendance, menus and
# announcements. Standing notes (an allergy) stay while the child is in the group; a group the
# teacher closed and a child who left are deleted with their records ENDED_KINDER_DAYS later.
KINDER_RETENTION_DAYS = env_int("KINDER_RETENTION_DAYS", 90)
ENDED_KINDER_DAYS = env_int("ENDED_KINDER_DAYS", 30)

LOGGING = {
    "version": 1,
    "disable_existing_loggers": False,
    "formatters": {"plain": {"format": "%(asctime)s %(levelname)s %(name)s: %(message)s"}},
    "handlers": {
        "console": {"class": "logging.StreamHandler", "formatter": "plain"},
        # Errors also go to the team's Telegram chat when TELEGRAM_ALERT_CHAT_ID is set.
        "telegram": {"class": "config.logging.TelegramErrorHandler", "level": "ERROR"},
    },
    "root": {"handlers": ["console", "telegram"], "level": env("LOG_LEVEL", "INFO")},
}
