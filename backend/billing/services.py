"""Which plan a family has right now, and the actions staff (later the bank) use to change it.

The answer is cached for a few minutes per family, so checking a limit on a busy endpoint costs a
cache read. A subscription change clears that family's entry; a plan edit clears all of them.
"""
from dataclasses import dataclass
from datetime import datetime, timedelta

from django.conf import settings
from django.core.cache import cache
from django.db import transaction
from django.db.models import F, Q
from django.utils import timezone
from rest_framework import status

from config.errors import ApiError

from .models import Plan, Subscription

CACHE_SECONDS = 300
PLAN_FIELDS = [
    "code",
    "name",
    "max_children",
    "max_adults",
    "max_devices_per_child",
    "location_history_days",
    "per_app_limits",
    "youtube_whitelist",
    "geofences",
    "ai_photo_check",
    "all_parent_lessons",
]
# Used only if the database has no default plan (it is created by a migration).
FALLBACK_FREE = {
    "code": "free",
    "name": "Free",
    "max_children": 1,
    "max_adults": 2,
    "max_devices_per_child": 1,
    "location_history_days": 0,
    "per_app_limits": False,
    "youtube_whitelist": False,
    "geofences": False,
    "ai_photo_check": False,
    "all_parent_lessons": False,
}
# What a team family gets (settings.UNLIMITED_PHONES, the test family): every feature, no limits.
# The app sees "premium", so every screen that switches on the code opens.
UNLIMITED = {
    "code": "premium",
    "name": "Birga team (no limits)",
    "max_children": None,
    "max_adults": None,
    "max_devices_per_child": None,
    "location_history_days": 365,
    "per_app_limits": True,
    "youtube_whitelist": True,
    "geofences": True,
    "ai_photo_check": True,
    "all_parent_lessons": True,
}
SAFETY_CAPS = {
    "max_children": "MAX_CHILDREN_PER_FAMILY",
    "max_adults": "MAX_ADULTS_PER_FAMILY",
    "max_devices_per_child": "MAX_DEVICES_PER_CHILD",
}


@dataclass(frozen=True)
class EffectivePlan:
    code: str
    name: str
    max_children: int | None
    max_adults: int | None
    max_devices_per_child: int | None
    location_history_days: int
    per_app_limits: bool
    youtube_whitelist: bool
    geofences: bool
    ai_photo_check: bool
    all_parent_lessons: bool
    ends_at: datetime | None = None
    unlimited: bool = False

    def limit(self, name: str) -> int:
        """The number that is enforced: the plan's limit, never above the safety cap."""
        cap = settings.TEAM_MAX_PER_FAMILY if self.unlimited else getattr(settings, SAFETY_CAPS[name])
        value = getattr(self, name)
        return cap if value is None else min(value, cap)


# --- Cache keys ---------------------------------------------------------------------------

_VERSION_KEY = "billing:plans-version"


def _version() -> int:
    version = cache.get(_VERSION_KEY)
    if version is None:
        cache.add(_VERSION_KEY, 1, timeout=None)
        version = cache.get(_VERSION_KEY, 1)
    return version


def _family_key(family_id) -> str:
    # The switch is in the key, so turning plans on or off never reads an answer cached before it.
    switch = "on" if settings.PLAN_LIMITS else "off"
    return f"billing:plan:{_version()}:{switch}:{family_id}"


def _forget_family_now(family_id) -> None:
    cache.delete(_family_key(family_id))


def _forget_all_now() -> None:
    try:
        cache.incr(_VERSION_KEY)
    except ValueError:
        cache.set(_VERSION_KEY, 2, timeout=None)


def forget_family(family_id) -> None:
    """Clear now, and again after the transaction commits, so a read in between cannot keep stale data."""
    _forget_family_now(family_id)
    transaction.on_commit(lambda: _forget_family_now(family_id))


def forget_all_families() -> None:
    _forget_all_now()
    transaction.on_commit(_forget_all_now)


# --- Reading ------------------------------------------------------------------------------


def live_subscriptions(family_id, now=None):
    now = now or timezone.now()
    return Subscription.objects.filter(
        family_id=family_id, status=Subscription.Status.ACTIVE, starts_at__lte=now
    ).filter(Q(ends_at__isnull=True) | Q(ends_at__gt=now))


def team_numbers() -> set[str]:
    """settings.UNLIMITED_PHONES in +998... form, and the test family's numbers. Wrong entries are left out."""
    from accounts.phone import normalize_phone
    from families import demo

    numbers = set(demo.NUMBERS)
    for raw in settings.UNLIMITED_PHONES:
        try:
            numbers.add(normalize_phone(raw))
        except ValueError:
            continue
    return numbers


def is_team_family(family_id) -> bool:
    """True when a parent of the family signs in with one of team_numbers(). Only parents count:
    a guardian invited into another family does not lift that family's limits."""
    from families.models import Membership

    return Membership.objects.filter(
        family_id=family_id, role=Membership.Role.PARENT, user__phone__in=team_numbers()
    ).exists()


def current_plan(family_id) -> EffectivePlan:
    now = timezone.now()
    key = _family_key(family_id)
    data = cache.get(key)
    if data is not None and (data["ends_at"] is None or data["ends_at"] > now):
        return EffectivePlan(**data)

    if is_team_family(family_id):
        data = dict(UNLIMITED, ends_at=None, unlimited=True)
        cache.set(key, data, CACHE_SECONDS)
        return EffectivePlan(**data)
    if not settings.PLAN_LIMITS:
        # Plans are off: everyone has Premium's features and no plan limits, the safety caps hold.
        data = dict(UNLIMITED, name="Family Premium", ends_at=None)
        cache.set(key, data, CACHE_SECONDS)
        return EffectivePlan(**data)

    subscription = (
        live_subscriptions(family_id, now)
        .select_related("plan")
        .order_by("-plan__rank", F("ends_at").desc(nulls_first=True))
        .first()
    )
    if subscription is not None:
        data = {field: getattr(subscription.plan, field) for field in PLAN_FIELDS}
        data["ends_at"] = subscription.ends_at
    else:
        default = Plan.objects.filter(is_default=True).first()
        data = {field: getattr(default, field) for field in PLAN_FIELDS} if default else dict(FALLBACK_FREE)
        data["ends_at"] = None

    timeout = CACHE_SECONDS
    if data["ends_at"] is not None:
        timeout = max(1, min(timeout, int((data["ends_at"] - now).total_seconds())))
    cache.set(key, data, timeout)
    return EffectivePlan(**data)


def require_capacity(plan: EffectivePlan, limit_name: str, used: int) -> None:
    """Raise plan_limit when one more item would go over the family's plan."""
    allowed = plan.limit(limit_name)
    if used >= allowed:
        raise ApiError(
            "plan_limit",
            "The family's plan does not allow more of these.",
            status.HTTP_403_FORBIDDEN,
            limit=limit_name.removeprefix("max_"),
            allowed=allowed,
            plan=plan.code,
        )


# --- Changing -----------------------------------------------------------------------------


@transaction.atomic
def grant(family, plan_code: str, days: int | None, by=None, source=Subscription.Source.ADMIN, note="", external_id=""):
    """Give a plan for `days` days (None = without an end).

    If the family already has this plan running, the days are added to its current end date, so
    paying or granting twice never loses days. The new row starts now and carries the total end.
    """
    plan = Plan.objects.get(code=plan_code)
    now = timezone.now()
    ends_at = None
    if days is not None:
        latest = (
            live_subscriptions(family.pk, now)
            .filter(plan=plan, ends_at__isnull=False)
            .order_by("-ends_at")
            .values_list("ends_at", flat=True)
            .first()
        )
        ends_at = max(now, latest or now) + timedelta(days=days)
    subscription = Subscription.objects.create(
        family=family,
        plan=plan,
        starts_at=now,
        ends_at=ends_at,
        source=source,
        note=note,
        external_id=external_id,
        created_by=by,
    )
    forget_family(family.pk)
    return subscription


@transaction.atomic
def end_paid_plans(family, by=None) -> int:
    """Back to the default plan now: every active subscription is canceled (the rows stay as history)."""
    now = timezone.now()
    active = Subscription.objects.filter(family=family, status=Subscription.Status.ACTIVE)
    count = active.update(status=Subscription.Status.CANCELED, canceled_at=now, updated_at=now)
    forget_family(family.pk)
    return count
