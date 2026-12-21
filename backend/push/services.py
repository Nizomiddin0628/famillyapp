"""Sending pushes after the database change is saved.

Messages are built inside the request (cheap) and sent after the transaction commits, so a push
never announces something that was rolled back. Slow network calls run in a small background pool
and never hold up the answer to the app. Tokens Firebase reports as dead are cleared.

Parents get notifications with text in their own language. Children's phones get silent data
messages ("tasks_changed", "rules_changed", ...) that tell the app to fetch fresh data.
"""
import logging
import threading
from concurrent.futures import ThreadPoolExecutor
from concurrent.futures import wait as wait_futures

from django.conf import settings
from django.db import close_old_connections, transaction
from django.utils import timezone

from .backends import Message, get_backend
from .texts import render

log = logging.getLogger("push")
_pool = ThreadPoolExecutor(max_workers=2, thread_name_prefix="push")
_pending = []
_pending_lock = threading.Lock()

PARENTS = ("parent",)
ALL_ADULTS = ("parent", "guardian")

# Android notification channel per kind; the parent app creates these channels.
CHANNELS = {"sos": "sos", "submission_new": "tasks", "reward_reached": "tasks"}
for _kind in ("kinder_join", "kinder_note", "kinder_parent_message", "kinder_approved", "kinder_reply", "kinder_given",
              "kinder_arrived", "kinder_left", "kinder_announcement", "kinder_homework"):
    CHANNELS[_kind] = "kinder"
for _kind in ("dose_late", "visit_day", "visit_hour"):
    CHANNELS[_kind] = "health"
CHANNELS["grade_new"] = "kinder"  # Bog'cha va maktab

# The adult's own switch for each kind (Profil, Bildirishnomalar). A kind that is not here, SOS
# above all, has no switch and always comes.
SWITCHES = {
    "protection_off": "notify_protection",
    "location_off": "notify_protection",
    "uninstall_attempt": "notify_protection",
    "app_removed": "notify_protection",
    "app_code_reset": "notify_protection",
    "device_silent": "notify_silent",
    "device_back": "notify_silent",
    "submission_new": "notify_tasks",
    "reward_reached": "notify_rewards",
    "device_pending": "notify_pairing",
    "member_joined": "notify_members",
    "kinder_reply": "notify_kinder",
    "kinder_given": "notify_kinder",
    "kinder_arrived": "notify_kinder",
    "kinder_left": "notify_kinder",
    "kinder_announcement": "notify_kinder",
    "kinder_homework": "notify_kinder",
    "kinder_approved": "notify_kinder",
    "dose_late": "notify_health",
    "visit_day": "notify_health",
    "visit_hour": "notify_health",
    "grade_new": "notify_kinder",
}
QUIET_FROM, QUIET_UNTIL = 22, 7


def _quiet_now(family_id) -> bool:
    """Is it between 22:00 and 07:00 for this family?"""
    from common.dates import family_zone
    from families.models import Family

    family = Family.objects.filter(pk=family_id).only("timezone").first()
    if family is None:
        return False
    hour = timezone.now().astimezone(family_zone(family)).hour
    return hour >= QUIET_FROM or hour < QUIET_UNTIL


def _wanted(user, kind: str, quiet) -> bool:
    """Does this adult want a push of this kind now? [quiet] is asked only when someone uses quiet hours."""
    if kind in ("sos", "pickup"):  # a child asking for help or for a lift is never held back
        return True
    switch = SWITCHES.get(kind)
    if switch and not getattr(user, switch):
        return False
    return not (user.quiet_hours and quiet())


def _send_now(messages: list[Message]) -> None:
    from accounts.models import AuthSession
    from families.models import Device

    try:
        dead = get_backend().send(messages)
        if dead:
            # A connected child's phone whose token Firebase no longer knows: Birga was removed from
            # it (or its data cleared). The parents hear it at once, before the child asks to be
            # connected "again".
            removed = list(Device.objects.filter(fcm_token__in=dead, status=Device.Status.ACTIVE).select_related("child"))
            AuthSession.objects.filter(fcm_token__in=dead).update(fcm_token="")
            Device.objects.filter(fcm_token__in=dead).update(fcm_token="")
            for device in removed:
                _app_removed(device)
    except Exception:  # a push must never break anything else
        log.exception("push sending failed")


def _app_removed(device) -> None:
    from datetime import timedelta

    from activity import alerts
    from activity.models import Alert

    # Firebase also drops a token it replaced with a new one; a phone that checked in a moment ago
    # is alive and will bring its new token with the next heartbeat (every 10 minutes).
    if device.last_seen_at and timezone.now() - device.last_seen_at < timedelta(minutes=settings.APP_REMOVED_QUIET_MINUTES):
        return
    if not alerts.first_in(f"app-removed:{device.pk}", 12 * 3600):
        return
    seen = device.last_seen_at.isoformat() if device.last_seen_at else None
    alerts.raise_alert(device.child, Alert.Kind.APP_REMOVED, device=device, data={"last_seen_at": seen})


def _send_in_background(messages: list[Message]) -> None:
    try:
        _send_now(messages)
    finally:
        close_old_connections()


def deliver(messages: list[Message]) -> None:
    if not messages:
        return
    if settings.PUSH_SYNC:
        transaction.on_commit(lambda: _send_now(messages))
    else:
        transaction.on_commit(lambda: _submit(messages))


def _submit(messages: list[Message]) -> None:
    future = _pool.submit(_send_in_background, messages)
    with _pending_lock:
        _pending[:] = [f for f in _pending if not f.done()]
        _pending.append(future)


def wait_for_sending(timeout: float = 30) -> None:
    """Commands call this before they exit, so pushes queued in the background are not lost."""
    # A push can queue another (a dead token found by a ping queues the parents' alert): wait until
    # nothing new is left, within the time given.
    import time

    end = time.monotonic() + timeout
    while True:
        with _pending_lock:
            pending = [f for f in _pending if not f.done()]
        left = end - time.monotonic()
        if not pending or left <= 0:
            return
        wait_futures(pending, timeout=left)


def notify_parents(family_id, kind: str, params: dict, *, roles=PARENTS, data=None, exclude_user=None) -> None:
    """A notification to every signed-in adult of the family with one of these roles."""
    from accounts.models import AuthSession

    sessions = (
        AuthSession.objects.filter(
            revoked_at__isnull=True,
            user__is_active=True,
            user__memberships__family_id=family_id,
            user__memberships__role__in=roles,
        )
        .exclude(fcm_token="")
        .select_related("user")
    )
    if exclude_user is not None:
        sessions = sessions.exclude(user=exclude_user)
    messages, seen, quiet = [], set(), []

    def is_quiet() -> bool:
        if not quiet:
            quiet.append(_quiet_now(family_id))
        return quiet[0]

    for session in sessions:
        if session.fcm_token in seen or not _wanted(session.user, kind, is_quiet):
            continue
        seen.add(session.fcm_token)
        title, body = render(kind, session.user.language, params)
        messages.append(
            Message(
                token=session.fcm_token,
                data={"kind": kind, "family": str(family_id), **(data or {})},
                title=title,
                body=body,
                high_priority=kind in ("sos", "pickup"),
                channel=CHANNELS.get(kind, "alerts"),
            )
        )
    deliver(messages)


def notify_users(user_ids, kind: str, params: dict, *, data=None) -> None:
    """A notification to these adults (a group's teachers, say), whatever family they are in."""
    from accounts.models import AuthSession

    sessions = (
        AuthSession.objects.filter(revoked_at__isnull=True, user__is_active=True, user_id__in=list(user_ids))
        .exclude(fcm_token="")
        .select_related("user")
    )
    messages, seen = [], set()
    for session in sessions:
        if session.fcm_token in seen:
            continue
        seen.add(session.fcm_token)
        title, body = render(kind, session.user.language, params)
        messages.append(
            Message(
                token=session.fcm_token,
                data={"kind": kind, **(data or {})},
                title=title,
                body=body,
                channel=CHANNELS.get(kind, "alerts"),
            )
        )
    deliver(messages)


def notify_child(child_id, kind: str, data=None, *, high_priority=False) -> None:
    """A silent data message to every connected phone of the child."""
    from families.models import Device

    tokens = (
        Device.objects.filter(child_id=child_id, status=Device.Status.ACTIVE)
        .exclude(fcm_token="")
        .values_list("fcm_token", flat=True)
    )
    deliver([Message(token=t, data={"kind": kind, **(data or {})}, high_priority=high_priority) for t in set(tokens)])


def notify_device(device, kind: str, data=None) -> None:
    if device.fcm_token:
        deliver([Message(token=device.fcm_token, data={"kind": kind, **(data or {})})])


def sync_child(child_id, *what: str) -> None:
    """Tell the child's phones to fetch fresh data: "tasks", "rules", "rewards", "care", "games", "words", "languages",
    "diary" and/or "zones"."""
    notify_child(child_id, "sync", {"what": ",".join(what)})
