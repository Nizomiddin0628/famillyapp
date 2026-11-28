"""Who may see and change what inside a family.

Records of a family the user is not in answer 404, so their existence is not revealed.
"""
from rest_framework.exceptions import NotFound, PermissionDenied

from .models import Child, Device, Membership


def get_membership(user, family_id) -> Membership:
    membership = Membership.objects.select_related("family").filter(user=user, family_id=family_id).first()
    if membership is None:
        raise NotFound()
    return membership


def require_parent(membership: Membership) -> None:
    if membership.role != Membership.Role.PARENT:
        raise PermissionDenied("Only a parent can change this.")


def get_child(user, child_id, *, write: bool = False) -> Child:
    child = Child.objects.select_related("family").filter(pk=child_id).first()
    if child is None:
        raise NotFound()
    membership = get_membership(user, child.family_id)
    if write:
        require_parent(membership)
    return child


def get_device(user, device_id, *, write: bool = False) -> Device:
    device = Device.objects.select_related("child__family").filter(pk=device_id).first()
    if device is None:
        raise NotFound()
    membership = get_membership(user, device.child.family_id)
    if write:
        require_parent(membership)
    return device
