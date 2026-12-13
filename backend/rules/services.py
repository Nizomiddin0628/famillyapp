"""Screen-time rules and the snapshot the child's phone keeps and enforces offline."""
import hashlib
import json

from django.conf import settings
from django.db import IntegrityError, transaction
from django.db.models import Sum
from django.utils import timezone
from rest_framework import status

from billing import services as billing
from common.dates import family_today
from config.errors import ApiError
from families.models import Child
from push import services as push

from .models import AllowedItem, AppRule, ScreenRule

APP_FIELDS = ["mode", "label", "daily_minutes", "subject"]


def rule_for(child: Child) -> ScreenRule:
    """The child's rule, created with the defaults the first time anyone asks."""
    rule = ScreenRule.objects.filter(child=child).first()
    if rule is not None:
        return rule
    try:
        with transaction.atomic():
            return ScreenRule.objects.create(child=child)
    except IntegrityError:  # created by a request running at the same moment
        return ScreenRule.objects.get(child=child)


@transaction.atomic
def update_rule(rule: ScreenRule, fields: dict) -> ScreenRule:
    rule = ScreenRule.objects.select_for_update().get(pk=rule.pk)
    changed = False
    for name, value in fields.items():
        if getattr(rule, name) != value:
            setattr(rule, name, value)
            changed = True
    if changed:
        rule.version += 1
        rule.save()
        push.sync_child(rule.child_id, "rules")
    return rule


def require_feature(child: Child, feature: str) -> None:
    """Raise plan_limit when the family's plan does not have this feature (Premium only)."""
    plan = billing.current_plan(child.family_id)
    if not getattr(plan, feature):
        raise ApiError(
            "plan_limit",
            "The family's plan does not have this feature.",
            status.HTTP_403_FORBIDDEN,
            limit=feature,
            allowed=0,
            plan=plan.code,
        )


def _bump(rule: ScreenRule) -> None:
    rule.version += 1
    rule.save(update_fields=["version", "updated_at"])
    push.sync_child(rule.child_id, "rules")


@transaction.atomic
def replace_app_rules(child: Child, items: list[dict]) -> list[AppRule]:
    """The parent app sends the whole list; whatever is not in it goes back to the normal limit."""
    if len(items) > settings.MAX_APP_RULES_PER_CHILD:
        raise ApiError("too_many_app_rules", "Too many app rules.", status.HTTP_400_BAD_REQUEST)
    rule = ScreenRule.objects.select_for_update().get(pk=rule_for(child).pk)
    # A row that changes nothing (normal, no subject) is not kept.
    wanted = {
        item["package_name"]: item
        for item in items
        if item["mode"] != AppRule.Mode.NORMAL or item.get("subject")
    }
    current = {r.package_name: r for r in AppRule.objects.filter(child=child)}
    new_limits = [
        p for p, item in wanted.items()
        if item["mode"] == AppRule.Mode.LIMITED
        and (p not in current or current[p].mode != AppRule.Mode.LIMITED or current[p].daily_minutes != item["daily_minutes"])
    ]
    if new_limits:
        require_feature(child, "per_app_limits")
    changed = False
    for package, existing in current.items():
        if package not in wanted:
            existing.delete()
            changed = True
    for package, item in wanted.items():
        values = {
            "mode": item["mode"],
            "label": item.get("label", ""),
            "daily_minutes": item.get("daily_minutes"),
            "subject": item.get("subject", ""),
        }
        existing = current.get(package)
        if existing is None:
            AppRule.objects.create(child=child, package_name=package, **values)
            changed = True
            continue
        if "label" not in item:
            values["label"] = existing.label
        if "subject" not in item:
            values["subject"] = existing.subject
        if any(getattr(existing, name) != values[name] for name in APP_FIELDS):
            for name in APP_FIELDS:
                setattr(existing, name, values[name])
            existing.save(update_fields=[*APP_FIELDS, "updated_at"])
            changed = True
    if changed:
        _bump(rule)
    return list(AppRule.objects.filter(child=child).order_by("label", "package_name"))


@transaction.atomic
def replace_allowed_items(child: Child, items: list[dict]) -> list[AllowedItem]:
    """The sites and videos the child may open inside Birga; the parent app sends the whole list."""
    if len(items) > settings.MAX_ALLOWED_ITEMS_PER_CHILD:
        raise ApiError("too_many_items", "Too many sites and videos.", status.HTTP_400_BAD_REQUEST)
    rule = ScreenRule.objects.select_for_update().get(pk=rule_for(child).pk)
    wanted = {(item["kind"], item["ref"]): item for item in items}
    current = {(i.kind, i.ref): i for i in AllowedItem.objects.filter(child=child)}
    if any(key[0] != AllowedItem.Kind.SITE and key not in current for key in wanted):
        require_feature(child, "youtube_whitelist")
    changed = False
    for key, existing in current.items():
        if key not in wanted:
            existing.delete()
            changed = True
    for key, item in wanted.items():
        existing = current.get(key)
        title, subject = item.get("title", ""), item.get("subject", "")
        if existing is None:
            AllowedItem.objects.create(child=child, kind=key[0], ref=key[1], title=title, subject=subject)
            changed = True
        elif (existing.title, existing.subject) != (title, subject):
            existing.title, existing.subject = title, subject
            existing.save(update_fields=["title", "subject", "updated_at"])
            changed = True
    if changed:
        _bump(rule)
    return allowed_items(child)


def allowed_items(child: Child) -> list[AllowedItem]:
    return list(AllowedItem.objects.filter(child=child).order_by("kind", "subject", "title", "ref"))


def bonus_minutes_on(child: Child, day) -> int:
    from tasks.models import TaskSubmission

    total = TaskSubmission.objects.filter(
        task__child=child, status=TaskSubmission.Status.APPROVED, bonus_date=day
    ).aggregate(total=Sum("bonus_minutes_awarded"))["total"]
    return total or 0


def snapshot(child: Child) -> dict:
    """Everything the phone needs to enforce today's rules without the internet."""
    rule = rule_for(child)
    today = family_today(child.family)
    bonus = bonus_minutes_on(child, today) if rule.task_bonus_enabled else 0
    plan = billing.current_plan(child.family_id)
    apps = list(AppRule.objects.filter(child=child).values_list("package_name", "mode", "daily_minutes", "subject"))
    items = [
        {"kind": i.kind, "ref": i.ref, "title": i.title, "subject": i.subject} for i in allowed_items(child)
    ]
    limit = rule.daily_limit_minutes
    studying = rule.study_until is not None and rule.study_until > timezone.now()
    return {
        "version": rule.version,
        "date": today.isoformat(),
        "timezone": child.family.timezone,
        "daily_limit_minutes": limit,
        "bonus_minutes_today": bonus,
        "limit_today_minutes": None if limit is None else limit + bonus,
        "locked_until": rule.locked_until,
        "blocked_apps": sorted(p for p, mode, _, _ in apps if mode == AppRule.Mode.BLOCKED),
        "always_allowed_apps": sorted(p for p, mode, _, _ in apps if mode == AppRule.Mode.ALWAYS_ALLOWED),
        "app_limits": {
            p: minutes for p, mode, minutes, _ in sorted(apps) if mode == AppRule.Mode.LIMITED and plan.per_app_limits
        },
        "web_filter": rule.web_filter,
        "youtube_filter": rule.youtube_filter,
        "allowed_sites": [i for i in items if i["kind"] == AllowedItem.Kind.SITE],
        "allowed_videos": [i for i in items if i["kind"] != AllowedItem.Kind.SITE and plan.youtube_whitelist],
        "study_until": rule.study_until if studying else None,
        "study_subject": rule.study_subject if studying else "",
        "study_apps": sorted(
            p for p, mode, _, subject in apps
            if studying and subject and mode != AppRule.Mode.BLOCKED
            and (not rule.study_subject or subject.lower() == rule.study_subject.lower())
        ),
    }


def etag_of(data: dict) -> str:
    raw = json.dumps(data, sort_keys=True, default=str).encode()
    return '"' + hashlib.sha256(raw).hexdigest()[:32] + '"'
