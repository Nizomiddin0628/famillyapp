"""Alerts: saved for the parents' alert list and pushed to every adult of the family."""
from django.core.cache import cache

from push import services as push

from .models import Alert


def raise_alert(child, kind: str, *, device=None, data=None, params=None, push_kind=None) -> Alert:
    """[push_kind]: the notification's own words when they say more than the alert's kind does."""
    alert = Alert.objects.create(family_id=child.family_id, child=child, device=device, kind=kind, data=data or {})
    push.notify_parents(
        child.family_id,
        push_kind or kind,
        {"child": child.name, **(params or {})},
        roles=push.ALL_ADULTS,
        data={"alert": str(alert.pk), "child": str(child.pk)},
    )
    return alert


def first_in(key: str, seconds: int) -> bool:
    """True once per period for a key: repeated taps or reports within it send no new push."""
    return cache.add(f"alert-once:{key}", 1, seconds)
