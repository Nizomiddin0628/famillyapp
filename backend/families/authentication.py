from django.contrib.auth.models import AnonymousUser
from drf_spectacular.extensions import OpenApiAuthenticationExtension
from rest_framework.authentication import BaseAuthentication, get_authorization_header
from rest_framework.exceptions import AuthenticationFailed
from rest_framework.permissions import BasePermission

from .models import Device
from .services import hash_token, pending_cutoff


class DeviceAuthentication(BaseAuthentication):
    """`Authorization: Device <token>` for the child companion app.

    A child has no user account. The device is placed in `request.auth`. Disconnected phones and
    phones that waited too long for approval are refused.
    """

    keyword = b"device"

    def authenticate(self, request):
        parts = get_authorization_header(request).split()
        if not parts or parts[0].lower() != self.keyword:
            return None
        if len(parts) != 2:
            raise AuthenticationFailed("Malformed device token header.")
        try:
            token = parts[1].decode()
        except UnicodeError as exc:
            raise AuthenticationFailed("Malformed device token header.") from exc
        device = (
            Device.objects.select_related("child__family")
            .filter(token_hash=hash_token(token), status__in=[Device.Status.PENDING, Device.Status.ACTIVE])
            .first()
        )
        if device is None or (device.status == Device.Status.PENDING and device.created_at < pending_cutoff()):
            raise AuthenticationFailed("This device is not paired.", code="device_not_paired")
        return AnonymousUser(), device

    def authenticate_header(self, request):
        return "Device"


class IsDevice(BasePermission):
    """Any paired phone, approved or still waiting."""

    def has_permission(self, request, view):
        return isinstance(request.auth, Device)


class IsApprovedDevice(BasePermission):
    message = "A parent has not approved this phone yet."
    code = "device_pending"

    def has_permission(self, request, view):
        return isinstance(request.auth, Device) and request.auth.status == Device.Status.ACTIVE


class DeviceAuthenticationScheme(OpenApiAuthenticationExtension):
    target_class = "families.authentication.DeviceAuthentication"
    name = "deviceToken"

    def get_security_definition(self, auto_schema):
        return {
            "type": "apiKey",
            "in": "header",
            "name": "Authorization",
            "description": 'Device token from POST /pair/, sent as "Device <token>".',
        }
