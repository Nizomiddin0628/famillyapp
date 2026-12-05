from django.conf import settings
from django.utils import timezone
from drf_spectacular.utils import extend_schema
from rest_framework import status
from rest_framework.exceptions import NotFound
from rest_framework.permissions import AllowAny
from rest_framework.response import Response
from rest_framework.views import APIView

from . import services
from .access import get_child, get_device, get_membership, require_parent
from .authentication import DeviceAuthentication, IsApprovedDevice, IsDevice
from .models import Device, Family, FamilyInvite, Membership
from .serializers import (
    ChildSerializer,
    DeviceMeSerializer,
    FamilySerializer,
    FamilyUpdateSerializer,
    HeartbeatResponseSerializer,
    HeartbeatSerializer,
    InviteAcceptResponseSerializer,
    InviteAcceptSerializer,
    InviteCreateSerializer,
    InviteSerializer,
    MemberRoleSerializer,
    MemberSerializer,
    PairingCodeSerializer,
    ParentDeviceSerializer,
    PairRequestSerializer,
    PairResponseSerializer,
)


def _families_of(user):
    return Family.objects.filter(memberships__user=user).prefetch_related("memberships__user", "children__devices")


# --- Parent app -----------------------------------------------------------------


class FamilyListCreateView(APIView):
    @extend_schema(responses=FamilySerializer(many=True), tags=["family"])
    def get(self, request):
        """Families the signed-in adult belongs to, with plan, members and children."""
        return Response(FamilySerializer(_families_of(request.user), many=True, context={"request": request}).data)

    @extend_schema(request=FamilySerializer, responses={201: FamilySerializer}, tags=["family"])
    def post(self, request):
        """Create a family. The creator becomes its first parent. A new family starts on the free plan.

        An adult starts one family: 409 family_exists (with its id) if they are a parent in one already.
        """
        serializer = FamilySerializer(data=request.data, context={"request": request})
        serializer.is_valid(raise_exception=True)
        data = serializer.validated_data
        family = services.create_family(request.user, data["name"], data.get("timezone", ""))
        family = _families_of(request.user).get(pk=family.pk)
        return Response(FamilySerializer(family, context={"request": request}).data, status=status.HTTP_201_CREATED)


class ChildListCreateView(APIView):
    @extend_schema(responses=ChildSerializer(many=True), tags=["family"])
    def get(self, request, family_id):
        membership = get_membership(request.user, family_id)
        children = membership.family.children.prefetch_related("devices")
        return Response(ChildSerializer(children, many=True).data)

    @extend_schema(request=ChildSerializer, responses={201: ChildSerializer}, tags=["family"])
    def post(self, request, family_id):
        """Add a child profile. Parents only. Answers 403 plan_limit when the plan has no room."""
        membership = get_membership(request.user, family_id)
        require_parent(membership)
        serializer = ChildSerializer(data=request.data)
        serializer.is_valid(raise_exception=True)
        child = services.add_child(membership.family, **serializer.validated_data)
        return Response(ChildSerializer(child).data, status=status.HTTP_201_CREATED)


class ChildDetailView(APIView):
    @extend_schema(responses=ChildSerializer, tags=["family"])
    def get(self, request, child_id):
        return Response(ChildSerializer(get_child(request.user, child_id)).data)

    @extend_schema(request=ChildSerializer, responses=ChildSerializer, tags=["family"])
    def patch(self, request, child_id):
        child = get_child(request.user, child_id, write=True)
        serializer = ChildSerializer(child, data=request.data, partial=True)
        serializer.is_valid(raise_exception=True)
        return Response(ChildSerializer(serializer.save()).data)

    @extend_schema(responses={204: None}, tags=["family"])
    def delete(self, request, child_id):
        """Remove the child and disconnect all of the child's phones. Parents only."""
        services.remove_child(get_child(request.user, child_id, write=True))
        return Response(status=status.HTTP_204_NO_CONTENT)


class PairingCodeView(APIView):
    @extend_schema(request=None, responses={201: PairingCodeSerializer}, tags=["pairing"])
    def post(self, request, child_id):
        """Issue a one-time code for connecting the child's phone. An earlier open code stops working."""
        child = get_child(request.user, child_id, write=True)
        pairing = services.create_pairing_code(child, request.user)
        body = {
            "code": pairing.code,
            "expires_at": pairing.expires_at,
            "expires_in": settings.PAIRING_CODE_TTL_SECONDS,
        }
        return Response(PairingCodeSerializer(body).data, status=status.HTTP_201_CREATED)


class ChildDeviceListView(APIView):
    @extend_schema(responses=ParentDeviceSerializer(many=True), tags=["pairing"])
    def get(self, request, child_id):
        """The child's phones: connected ones and ones waiting for approval.

        The code screen polls this after showing a code; when a "pending" phone appears, the parent
        approves it.
        """
        child = get_child(request.user, child_id)
        devices = child.devices.filter(status=Device.Status.ACTIVE) | child.devices.filter(
            status=Device.Status.PENDING, created_at__gte=services.pending_cutoff()
        )
        return Response(ParentDeviceSerializer(devices.order_by("created_at"), many=True).data)


class DeviceApproveView(APIView):
    @extend_schema(request=None, responses=ParentDeviceSerializer, tags=["pairing"])
    def post(self, request, device_id):
        """Let a waiting phone in. Parents only. Answers 403 plan_limit when the plan has no room."""
        device = services.approve_device(get_device(request.user, device_id, write=True), request.user)
        return Response(ParentDeviceSerializer(device).data)


class DeviceDetailView(APIView):
    @extend_schema(responses={204: None}, tags=["pairing"])
    def delete(self, request, device_id):
        """Disconnect a phone, or refuse one that is waiting. Parents only."""
        services.revoke_device(get_device(request.user, device_id, write=True))
        return Response(status=status.HTTP_204_NO_CONTENT)


# --- Child app ------------------------------------------------------------------


class PairView(APIView):
    """Called once by the child app with the code from the parent's screen."""

    permission_classes = [AllowAny]
    authentication_classes = []
    throttle_scope = "pair"

    @extend_schema(request=PairRequestSerializer, responses={201: PairResponseSerializer}, tags=["pairing"])
    def post(self, request):
        """Use the code. The phone then waits until a parent approves it (GET /device/me/ shows when)."""
        serializer = PairRequestSerializer(data=request.data)
        serializer.is_valid(raise_exception=True)
        info = dict(serializer.validated_data)
        code = info.pop("code")
        device, token = services.pair_device(code, info)
        body = {"device_token": token, "status": device.status, "server_time": timezone.now()}
        return Response(PairResponseSerializer(body).data, status=status.HTTP_201_CREATED)


class DeviceMeView(APIView):
    authentication_classes = [DeviceAuthentication]
    permission_classes = [IsDevice]

    @extend_schema(responses=DeviceMeSerializer, tags=["device"])
    def get(self, request):
        """Who this phone belongs to. While "pending", child and family are null. 401 = not paired any more."""
        device = request.auth
        approved = device.status == Device.Status.ACTIVE
        body = {
            "status": device.status,
            "device": device if approved else None,
            "child": device.child if approved else None,
            "family": device.child.family if approved else None,
            "server_time": timezone.now(),
        }
        return Response(DeviceMeSerializer(body).data)


class DeviceHeartbeatView(APIView):
    authentication_classes = [DeviceAuthentication]
    permission_classes = [IsApprovedDevice]

    @extend_schema(request=HeartbeatSerializer, responses=HeartbeatResponseSerializer, tags=["device"])
    def post(self, request):
        """Regular "I am alive" signal. Also carries the push token and version when they change."""
        serializer = HeartbeatSerializer(data=request.data)
        serializer.is_valid(raise_exception=True)
        services.record_heartbeat(request.auth, serializer.validated_data)
        from activity import locate  # activity's models depend on families'

        return locate.mark(Response({"server_time": timezone.now()}), request.auth.child_id)


# --- Family settings, invites and members ------------------------------------------------------


class FamilyDetailView(APIView):
    @extend_schema(request=FamilyUpdateSerializer, responses=FamilySerializer, tags=["family"])
    def patch(self, request, family_id):
        """Rename the family or change its time zone (tasks and screen time follow it). Parents only."""
        membership = get_membership(request.user, family_id)
        require_parent(membership)
        serializer = FamilyUpdateSerializer(membership.family, data=request.data, partial=True)
        serializer.is_valid(raise_exception=True)
        serializer.save()
        family = _families_of(request.user).get(pk=family_id)
        return Response(FamilySerializer(family, context={"request": request}).data)


class FamilyInviteListView(APIView):
    @extend_schema(responses=InviteSerializer(many=True), tags=["family"])
    def get(self, request, family_id):
        """Invites not used yet. Parents only."""
        membership = get_membership(request.user, family_id)
        require_parent(membership)
        invites = membership.family.invites.filter(closed_at__isnull=True, expires_at__gt=timezone.now())
        return Response(InviteSerializer(invites.order_by("-created_at"), many=True).data)

    @extend_schema(request=InviteCreateSerializer, responses={201: InviteSerializer}, tags=["family"])
    def post(self, request, family_id):
        """A code for another adult (second parent, grandparent). Share it; it works once for 7 days. Parents only."""
        membership = get_membership(request.user, family_id)
        require_parent(membership)
        serializer = InviteCreateSerializer(data=request.data)
        serializer.is_valid(raise_exception=True)
        invite = services.create_invite(membership.family, request.user, serializer.validated_data["role"])
        return Response(InviteSerializer(invite).data, status=status.HTTP_201_CREATED)


class InviteDetailView(APIView):
    @extend_schema(responses={204: None}, tags=["family"])
    def delete(self, request, invite_id):
        """Cancel an invite. Parents only."""
        invite = FamilyInvite.objects.filter(pk=invite_id).first()
        if invite is None:
            raise NotFound()
        require_parent(get_membership(request.user, invite.family_id))
        if invite.closed_at is None:
            invite.closed_at = timezone.now()
            invite.save(update_fields=["closed_at", "updated_at"])
        return Response(status=status.HTTP_204_NO_CONTENT)


class InviteAcceptView(APIView):
    throttle_scope = "pair"

    @extend_schema(request=InviteAcceptSerializer, responses={201: InviteAcceptResponseSerializer}, tags=["family"])
    def post(self, request):
        """Join a family with a code. Answers 403 plan_limit when the family has no room for another adult."""
        serializer = InviteAcceptSerializer(data=request.data)
        serializer.is_valid(raise_exception=True)
        membership = services.accept_invite(serializer.validated_data["code"], request.user)
        body = {"family": membership.family_id, "role": membership.role}
        return Response(InviteAcceptResponseSerializer(body).data, status=status.HTTP_201_CREATED)


def _member(request, family_id, user_id) -> Membership:
    get_membership(request.user, family_id)
    member = Membership.objects.filter(family_id=family_id, user_id=user_id).first()
    if member is None:
        raise NotFound()
    return member


class MemberDetailView(APIView):
    @extend_schema(request=MemberRoleSerializer, responses=MemberSerializer, tags=["family"])
    def patch(self, request, family_id, user_id):
        """Make an adult a parent or a guardian (view only). A family keeps at least one parent. Parents only."""
        require_parent(get_membership(request.user, family_id))
        member = _member(request, family_id, user_id)
        serializer = MemberRoleSerializer(data=request.data)
        serializer.is_valid(raise_exception=True)
        member = services.change_role(member, serializer.validated_data["role"])
        return Response(MemberSerializer(member).data)

    @extend_schema(responses={204: None}, tags=["family"])
    def delete(self, request, family_id, user_id):
        """Remove an adult from the family. Parents only; anyone may remove themselves (leave)."""
        own = get_membership(request.user, family_id)
        if str(user_id) != str(request.user.pk):
            require_parent(own)
        services.remove_member(_member(request, family_id, user_id))
        return Response(status=status.HTTP_204_NO_CONTENT)
