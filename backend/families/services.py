import hashlib
import secrets
from datetime import timedelta

from django.conf import settings
from django.db import IntegrityError, transaction
from django.utils import timezone
from rest_framework import status

from billing import services as billing
from config.errors import ApiError

from .models import Child, Device, Family, Membership, PairingCode


def hash_token(token: str) -> str:
    return hashlib.sha256(token.encode()).hexdigest()


def pending_cutoff():
    """Pending phones created before this moment have waited too long for approval."""
    return timezone.now() - timedelta(seconds=settings.PENDING_DEVICE_TTL_SECONDS)


@transaction.atomic
def create_family(user, name: str, timezone_name: str = "") -> Family:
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


def record_heartbeat(device: Device, fields: dict) -> None:
    """Note that the phone is alive. Writes only when something changed or the last write is old,
    so a million phones checking in every few minutes do not become a million writes."""
    now = timezone.now()
    changed = {name: value for name, value in fields.items() if getattr(device, name) != value}
    stale = device.last_seen_at is None or now - device.last_seen_at >= timedelta(seconds=settings.HEARTBEAT_WRITE_SECONDS)
    if not changed and not stale:
        return
    update = {"last_seen_at": now, **changed}
    if changed:
        update["updated_at"] = now
    Device.objects.filter(pk=device.pk).update(**update)
