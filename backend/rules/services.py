"""Screen-time rules and the snapshot the child's phone keeps and enforces offline."""
import hashlib
import json

from django.conf import settings
from django.db import IntegrityError, transaction
from django.db.models import Sum
from rest_framework import status

from common.dates import family_today
from config.errors import ApiError
from families.models import Child
from push import services as push

from .models import AppRule, ScreenRule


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


@transaction.atomic
def replace_app_rules(child: Child, items: list[dict]) -> list[AppRule]:
    """The parent app sends the whole list; whatever is not in it goes back to the normal limit."""
    if len(items) > settings.MAX_APP_RULES_PER_CHILD:
        raise ApiError("too_many_app_rules", "Too many app rules.", status.HTTP_400_BAD_REQUEST)
    rule = ScreenRule.objects.select_for_update().get(pk=rule_for(child).pk)
    wanted = {item["package_name"]: item for item in items}
    current = {r.package_name: r for r in AppRule.objects.filter(child=child)}
    changed = False
    for package, existing in current.items():
        if package not in wanted:
            existing.delete()
            changed = True
    for package, item in wanted.items():
        existing = current.get(package)
        if existing is None:
            AppRule.objects.create(child=child, package_name=package, label=item.get("label", ""), mode=item["mode"])
            changed = True
        elif existing.mode != item["mode"] or existing.label != item.get("label", existing.label):
            existing.mode = item["mode"]
            existing.label = item.get("label", existing.label)
            existing.save(update_fields=["mode", "label", "updated_at"])
            changed = True
    if changed:
        rule.version += 1
        rule.save(update_fields=["version", "updated_at"])
        push.sync_child(child.pk, "rules")
    return list(AppRule.objects.filter(child=child).order_by("label", "package_name"))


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
    apps = list(AppRule.objects.filter(child=child).values_list("package_name", "mode"))
    limit = rule.daily_limit_minutes
    return {
        "version": rule.version,
        "date": today.isoformat(),
        "timezone": child.family.timezone,
        "daily_limit_minutes": limit,
        "bonus_minutes_today": bonus,
        "limit_today_minutes": None if limit is None else limit + bonus,
        "locked_until": rule.locked_until,
        "blocked_apps": sorted(p for p, mode in apps if mode == AppRule.Mode.BLOCKED),
        "always_allowed_apps": sorted(p for p, mode in apps if mode == AppRule.Mode.ALWAYS_ALLOWED),
    }


def etag_of(data: dict) -> str:
    raw = json.dumps(data, sort_keys=True, default=str).encode()
    return '"' + hashlib.sha256(raw).hexdigest()[:32] + '"'
