import hashlib
import secrets
from datetime import timedelta

from django.conf import settings
from django.db import IntegrityError, transaction
from django.utils import timezone
from rest_framework import status

from billing import services as billing
from config.errors import ApiError
from push import services as push

from .models import Child, Device, Family, FamilyInvite, Membership, PairingCode


def hash_token(token: str) -> str:
    return hashlib.sha256(token.encode()).hexdigest()


def pending_cutoff():
    """Pending phones created before this moment have waited too long for approval."""
    return timezone.now() - timedelta(seconds=settings.PENDING_DEVICE_TTL_SECONDS)


@transaction.atomic
def create_family(user, name: str, timezone_name: str = "") -> Family:
    """An adult starts one family. A plan is given to a family, so a second family of the same
    parent would be a second free plan: more children are added to the family, not to a new one.

    Someone who is only a guardian elsewhere (a grandmother in her son's family) may still start
    a family of her own, and anyone may join other families with an invite.
    """
    # Lock the adult's own row, so two requests at once cannot both pass the check.
    type(user).objects.select_for_update().get(pk=user.pk)
    own = Membership.objects.filter(user=user, role=Membership.Role.PARENT).values_list("family_id", flat=True).first()
    if own is not None:
        raise ApiError("family_exists", "You already have a family.", status.HTTP_409_CONFLICT, family=str(own))
    family = Family(name=name, created_by=user)
    if timezone_name:
        family.timezone = timezone_name
    family.save()
    Membership.objects.create(family=family, user=user, role=Membership.Role.PARENT)
    return family


@transaction.atomic
def add_child(family: Family, **fields) -> Child:
    # Lock the family row so two requests at once cannot both pass the plan check.
    family = Family.objects.select_for_update().get(pk=family.pk)
    billing.require_capacity(billing.current_plan(family.pk), "max_children", family.children.count())
    return Child.objects.create(family=family, **fields)


@transaction.atomic
def remove_child(child: Child) -> None:
    """Delete a child with everything that belongs to it. Its phones are told at once that they are
    no longer connected, and its task photos go now instead of waiting for the 7-day cleanup."""
    from tasks import photos

    child_id = child.pk
    push.notify_child(child_id, "unpaired")
    child.delete()
    transaction.on_commit(lambda: photos.delete_all_of(child_id))


def create_pairing_code(child: Child, user) -> PairingCode:
    """Issue a fresh code. Any earlier open code for the same child stops working."""
    now = timezone.now()
    PairingCode.objects.filter(child=child, closed_at__isnull=True).update(closed_at=now, updated_at=now)
    for _ in range(20):
        code = f"{secrets.randbelow(10**6):06d}"
        try:
            with transaction.atomic():
                return PairingCode.objects.create(
                    child=child,
                    code=code,
                    created_by=user,
                    expires_at=now + timedelta(seconds=settings.PAIRING_CODE_TTL_SECONDS),
                )
        except IntegrityError:
            # Another open code has these digits. If it already expired, close it so the digits come free.
            PairingCode.objects.filter(code=code, closed_at__isnull=True, expires_at__lte=now).update(
                closed_at=now, updated_at=now
            )
    raise ApiError("try_again", "Could not issue a code. Try again.", status.HTTP_503_SERVICE_UNAVAILABLE)


@transaction.atomic
def pair_device(code: str, info: dict) -> tuple[Device, str]:
    """Use a code: the phone gets a token and waits for a parent to approve it."""
    now = timezone.now()
    pairing = (
        PairingCode.objects.select_for_update()
        .filter(code=code, closed_at__isnull=True, expires_at__gt=now)
        .first()
    )
    if pairing is None:
        raise ApiError("invalid_pairing_code", "The code is wrong, already used or expired.")
    token = secrets.token_urlsafe(32)
    device = Device.objects.create(
        child_id=pairing.child_id, token_hash=hash_token(token), status=Device.Status.PENDING, last_seen_at=now, **info
    )
    pairing.closed_at = now
    pairing.device = device
    pairing.save(update_fields=["closed_at", "device", "updated_at"])
    child = pairing.child
    name = f"{device.manufacturer} {device.model}".strip() or "Android"
    push.notify_parents(child.family_id, "device_pending", {"device": name, "child": child.name}, data={"child": str(child.pk)})
    return device, token


@transaction.atomic
def approve_device(device: Device, user) -> Device:
    family = Family.objects.select_for_update().get(pk=device.child.family_id)
    device = Device.objects.select_for_update().get(pk=device.pk)
    if device.status == Device.Status.ACTIVE:
        return device
    if device.status == Device.Status.REVOKED:
        raise ApiError("device_revoked", "This phone was disconnected. Pair it again with a new code.")
    if device.created_at < pending_cutoff():
        raise ApiError("pairing_expired", "Too much time has passed. Pair the phone again with a new code.")
    active = Device.objects.filter(child_id=device.child_id, status=Device.Status.ACTIVE).count()
    billing.require_capacity(billing.current_plan(family.pk), "max_devices_per_child", active)
    device.status = Device.Status.ACTIVE
    device.approved_at = timezone.now()
    device.approved_by = user
    device.save(update_fields=["status", "approved_at", "approved_by", "updated_at"])
    return device


def revoke_device(device: Device) -> None:
    """Disconnect the phone. Its token stops working with the next request."""
    if device.status != Device.Status.REVOKED:
        now = timezone.now()
        Device.objects.filter(pk=device.pk).update(status=Device.Status.REVOKED, revoked_at=now, updated_at=now)
        push.notify_device(device, "unpaired")


def record_heartbeat(device: Device, fields: dict) -> None:
    """Note that the phone is alive. Writes only when something changed or the last write is old,
    so a million phones checking in every few minutes do not become a million writes.

    event="shutdown" (sent when the phone is switched off) keeps the silent-phone watch quiet.
    A phone that comes back after its parents were told it went silent tells them it is back.
    """
    from activity import alerts

    fields = dict(fields)
    event = fields.pop("event", "")
    # The battery changes all the time, so it is saved only together with a write that happens anyway.
    battery = fields.pop("battery_percent", None)
    now = timezone.now()
    if event == "shutdown":
        extra = {"battery_percent": battery} if battery is not None else {}
        Device.objects.filter(pk=device.pk).update(powered_off_at=now, last_seen_at=now, **fields, **extra)
        return
    if device.silent_alerted_at or device.powered_off_at:
        Device.objects.filter(pk=device.pk).update(silent_alerted_at=None, powered_off_at=None)
        if device.silent_alerted_at:
            alerts.raise_alert(device.child, "device_back", device=device)
        device.last_seen_at = None  # force the write below
    changed = {name: value for name, value in fields.items() if getattr(device, name) != value}
    stale = device.last_seen_at is None or now - device.last_seen_at >= timedelta(seconds=settings.HEARTBEAT_WRITE_SECONDS)
    if not changed and not stale:
        return
    update = {"last_seen_at": now, **changed}
    if changed:
        update["updated_at"] = now
    if battery is not None:
        update["battery_percent"] = battery
    Device.objects.filter(pk=device.pk).update(**update)


# --- Family settings, invites and members ------------------------------------------------------

INVITE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"  # no 0/O or 1/I: easy to read out and type


def create_invite(family: Family, user, role: str) -> FamilyInvite:
    now = timezone.now()
    for _ in range(20):
        code = "".join(secrets.choice(INVITE_ALPHABET) for _ in range(8))
        try:
            with transaction.atomic():
                return FamilyInvite.objects.create(
                    family=family,
                    code=code,
                    role=role,
                    created_by=user,
                    expires_at=now + timedelta(seconds=settings.INVITE_TTL_SECONDS),
                )
        except IntegrityError:
            continue
    raise ApiError("try_again", "Could not issue a code. Try again.", status.HTTP_503_SERVICE_UNAVAILABLE)


@transaction.atomic
def accept_invite(code: str, user) -> Membership:
    now = timezone.now()
    invite = (
        FamilyInvite.objects.select_for_update()
        .filter(code=code.upper(), closed_at__isnull=True, expires_at__gt=now)
        .first()
    )
    if invite is None:
        raise ApiError("invalid_invite", "The invite is wrong, already used or expired.")
    family = Family.objects.select_for_update().get(pk=invite.family_id)
    if Membership.objects.filter(family=family, user=user).exists():
        raise ApiError("already_member", "You are already in this family.", status.HTTP_409_CONFLICT)
    if Membership.objects.filter(user=user).count() >= settings.MAX_FAMILIES_PER_ADULT:
        raise ApiError("too_many_families", "You are in too many families already.", status.HTTP_409_CONFLICT)
    adults = Membership.objects.filter(family=family).count()
    billing.require_capacity(billing.current_plan(family.pk), "max_adults", adults)
    membership = Membership.objects.create(family=family, user=user, role=invite.role)
    invite.closed_at = now
    invite.used_by = user
    invite.save(update_fields=["closed_at", "used_by", "updated_at"])
    push.notify_parents(family.pk, "member_joined", {"name": user.full_name or user.phone}, exclude_user=user)
    return membership


def _parents_left(family_id, without_user) -> int:
    return Membership.objects.filter(family_id=family_id, role=Membership.Role.PARENT).exclude(user=without_user).count()


@transaction.atomic
def change_role(membership: Membership, role: str) -> Membership:
    Family.objects.select_for_update().get(pk=membership.family_id)
    if role != Membership.Role.PARENT and membership.role == Membership.Role.PARENT and not _parents_left(
        membership.family_id, membership.user_id
    ):
        raise ApiError("last_parent", "A family needs at least one parent.", status.HTTP_409_CONFLICT)
    membership.role = role
    membership.save(update_fields=["role", "updated_at"])
    return membership


@transaction.atomic
def remove_member(membership: Membership) -> None:
    """Remove an adult from a family (or leave it). The last parent cannot leave: delete the account instead."""
    Family.objects.select_for_update().get(pk=membership.family_id)
    if membership.role == Membership.Role.PARENT and not _parents_left(membership.family_id, membership.user_id):
        raise ApiError("last_parent", "A family needs at least one parent.", status.HTTP_409_CONFLICT)
    membership.delete()
