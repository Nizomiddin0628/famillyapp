import html

from django.db import transaction
from drf_spectacular.utils import extend_schema
from rest_framework import status
from rest_framework.response import Response
from rest_framework.views import APIView

from config.errors import ApiError
from families.authentication import DeviceAuthentication, IsApprovedDevice
from families.models import Membership
from tgbot.client import notify_staff

from .models import SupportRequest
from .serializers import SupportRequestSerializer


def _tell_team(request_obj: SupportRequest, who: str) -> None:
    text = (
        f"📩 <b>Yangi murojaat</b> ({request_obj.get_kind_display()})\n"
        f"{html.escape(who)}\n\n{html.escape(request_obj.message[:1500])}"
    )
    transaction.on_commit(lambda: notify_staff(text))


class SupportView(APIView):
    throttle_scope = "support"

    @extend_schema(request=SupportRequestSerializer, responses={201: SupportRequestSerializer}, tags=["support"])
    def post(self, request):
        """Send a question, a problem or an idea to the team. It shows up in the admin and the team's chat."""
        serializer = SupportRequestSerializer(data=request.data)
        serializer.is_valid(raise_exception=True)
        family = serializer.validated_data.get("family")
        if family is not None and not Membership.objects.filter(family=family, user=request.user).exists():
            raise ApiError("invalid_family", "Not your family.")
        obj = serializer.save(user=request.user)
        _tell_team(obj, f"{request.user.full_name} {request.user.phone}".strip())
        return Response(SupportRequestSerializer(obj).data, status=status.HTTP_201_CREATED)


class DeviceSupportView(APIView):
    authentication_classes = [DeviceAuthentication]
    permission_classes = [IsApprovedDevice]
    throttle_scope = "support"

    @extend_schema(request=SupportRequestSerializer, responses={201: SupportRequestSerializer}, tags=["device"])
    def post(self, request):
        """A message to the team from the child's phone (for example, "the app does not open")."""
        serializer = SupportRequestSerializer(data=request.data)
        serializer.is_valid(raise_exception=True)
        device = request.auth
        obj = serializer.save(device=device, family=device.child.family)
        _tell_team(obj, f"Bola telefoni: {device.child.name}, {device.manufacturer} {device.model}")
        return Response(SupportRequestSerializer(obj).data, status=status.HTTP_201_CREATED)
