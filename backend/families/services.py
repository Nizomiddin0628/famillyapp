import hashlib
import secrets
from datetime import timedelta

from django.conf import settings
from django.db import transaction
from django.utils import timezone
from rest_framework import status

from config.errors import ApiError

from .models import Child, Device, Family, Membership, PairingCode


def hash_token(token: str) -> str:
    return hashlib.sha256(token.encode()).hexdigest()


@transaction.atomic
def create_family(user, name: str, timezone_name: str = "") -> Family:
    family = Family(name=name, created_by=user)
    if timezone_name:
        family.timezone = timezone_name
    family.save()
    Membership.objects.create(family=family, user=user, role=Membership.Role.PARENT)
    return family


def create_pairing_code(child: Child, user) -> PairingCode:
    """Issue a fresh code. Any earlier unused code for the same child stops working."""
    now = timezone.now()
    live = PairingCode.objects.filter(used_at__isnull=True, expires_at__gt=now)
    live.filter(child=child).update(expires_at=now)
    for _ in range(20):
        code = f"{secrets.randbelow(10**6):06d}"
        if not live.filter(code=code).exists():
            return PairingCode.objects.create(
                child=child,
                code=code,
                created_by=user,
                expires_at=now + timedelta(seconds=settings.PAIRING_CODE_TTL_SECONDS),
            )
    raise ApiError("try_again", "Could not issue a code. Try again.", status.HTTP_503_SERVICE_UNAVAILABLE)


@transaction.atomic
def pair_device(code: str, info: dict) -> tuple[Device, str]:
    """Turn a live pairing code into a device. Returns the device and its token (shown only once)."""
    now = timezone.now()
    pairing = (
        PairingCode.objects.select_for_update()
        .filter(code=code, used_at__isnull=True, expires_at__gt=now)
        .first()
    )
    if pairing is None:
        raise ApiError("invalid_pairing_code", "The code is wrong, already used or expired.")
    token = secrets.token_urlsafe(32)
    device = Device.objects.create(child=pairing.child, token_hash=hash_token(token), last_seen_at=now, **info)
    pairing.used_at = now
    pairing.device = device
    pairing.save(update_fields=["used_at", "device", "updated_at"])
    return device, token
