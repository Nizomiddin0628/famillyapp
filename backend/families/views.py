from django.conf import settings
from django.utils import timezone
from drf_spectacular.utils import extend_schema
from rest_framework import status
from rest_framework.permissions import AllowAny
from rest_framework.response import Response
from rest_framework.views import APIView

from config.errors import ApiError

from . import services
from .access import get_child, get_membership, require_parent
from .authentication import DeviceAuthentication, IsPairedDevice
from .models import Family
from .serializers import (
    ChildSerializer,
    DeviceContextSerializer,
    FamilySerializer,
    HeartbeatResponseSerializer,
    HeartbeatSerializer,
    PairingCodeSerializer,
    PairRequestSerializer,
    PairResponseSerializer,
)


def _families_of(user):
    return Family.objects.filter(memberships__user=user).prefetch_related("memberships__user", "children__devices")


def _device_context(device) -> dict:
    return {
        "device": device,
        "child": device.child,
        "family": device.child.family,
        "server_time": timezone.now(),
    }


# --- Parent app -----------------------------------------------------------------


class FamilyListCreateView(APIView):
    @extend_schema(responses=FamilySerializer(many=True), tags=["family"])
    def get(self, request):
        """Families the signed-in adult belongs to, with members and children."""
        return Response(FamilySerializer(_families_of(request.user), many=True, context={"request": request}).data)

    @extend_schema(request=FamilySerializer, responses={201: FamilySerializer}, tags=["family"])
    def post(self, request):
        """Create a family. The creator becomes its first parent."""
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
        """Add a child profile. Parents only."""
        membership = get_membership(request.user, family_id)
        require_parent(membership)
        if membership.family.children.count() >= settings.MAX_CHILDREN_PER_FAMILY:
            raise ApiError("too_many_children", "This family already has the maximum number of children.")
        serializer = ChildSerializer(data=request.data)
        serializer.is_valid(raise_exception=True)
        child = serializer.save(family=membership.family)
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
        """Remove the child and unpair all of the child's phones. Parents only."""
        get_child(request.user, child_id, write=True).delete()
        return Response(status=status.HTTP_204_NO_CONTENT)


class PairingCodeView(APIView):
    @extend_schema(request=None, responses={201: PairingCodeSerializer}, tags=["pairing"])
    def post(self, request, child_id):
        """Issue a one-time code for connecting the child's phone. An earlier unused code stops working."""
        child = get_child(request.user, child_id, write=True)
        pairing = services.create_pairing_code(child, request.user)
        body = {
            "code": pairing.code,
            "expires_at": pairing.expires_at,
            "expires_in": settings.PAIRING_CODE_TTL_SECONDS,
        }
        return Response(PairingCodeSerializer(body).data, status=status.HTTP_201_CREATED)


# --- Child app ------------------------------------------------------------------


class PairView(APIView):
    """Called once by the child app with the code from the parent's screen."""

    permission_classes = [AllowAny]
    authentication_classes = []
    throttle_scope = "pair"

    @extend_schema(request=PairRequestSerializer, responses={201: PairResponseSerializer}, tags=["pairing"])
    def post(self, request):
        serializer = PairRequestSerializer(data=request.data)
        serializer.is_valid(raise_exception=True)
        info = dict(serializer.validated_data)
        code = info.pop("code")
        device, token = services.pair_device(code, info)
        body = {**_device_context(device), "device_token": token}
        return Response(PairResponseSerializer(body).data, status=status.HTTP_201_CREATED)


class DeviceView(APIView):
    authentication_classes = [DeviceAuthentication]
    permission_classes = [IsPairedDevice]


class DeviceMeView(DeviceView):
    @extend_schema(responses=DeviceContextSerializer, tags=["device"])
    def get(self, request):
        """Who this phone belongs to. A 401 here means the phone was unpaired."""
        return Response(DeviceContextSerializer(_device_context(request.auth)).data)


class DeviceHeartbeatView(DeviceView):
    @extend_schema(request=HeartbeatSerializer, responses=HeartbeatResponseSerializer, tags=["device"])
    def post(self, request):
        """Regular "I am alive" signal. Also carries the push token and version when they change."""
        serializer = HeartbeatSerializer(data=request.data)
        serializer.is_valid(raise_exception=True)
        device = request.auth
        for field, value in serializer.validated_data.items():
            setattr(device, field, value)
        device.last_seen_at = timezone.now()
        device.save(update_fields=[*serializer.validated_data, "last_seen_at", "updated_at"])
        return Response({"server_time": device.last_seen_at})
