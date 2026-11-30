from datetime import timedelta

from django.conf import settings
from drf_spectacular.types import OpenApiTypes
from drf_spectacular.utils import OpenApiParameter, extend_schema
from rest_framework import serializers, status
from rest_framework.response import Response
from rest_framework.views import APIView

from common.dates import family_today
from config.errors import ApiError
from families.access import get_child
from families.authentication import DeviceAuthentication, IsApprovedDevice
from families.models import Device

from .models import DeviceDailyUsage
from .serializers import ChildUsageSerializer, UsageUploadSerializer


class ChildUsageView(APIView):
    @extend_schema(
        parameters=[OpenApiParameter("date", OpenApiTypes.DATE, description="Default: today in the family's time zone.")],
        responses=ChildUsageSerializer,
        tags=["rules"],
    )
    def get(self, request, child_id):
        """How long the child used each app on a day (all the child's phones together)."""
        child = get_child(request.user, child_id)
        raw = request.query_params.get("date")
        try:
            day = serializers.DateField().to_internal_value(raw) if raw else family_today(child.family)
        except serializers.ValidationError as exc:
            raise ApiError("invalid_date", "date must look like 2026-12-01.") from exc
        rows = list(DeviceDailyUsage.objects.filter(child=child, date=day).select_related("device"))
        seconds: dict[str, int] = {}
        labels: dict[str, str] = {}
        for row in rows:
            for package, value in (row.apps or {}).items():
                seconds[package] = seconds.get(package, 0) + int(value)
            for app in row.device.installed_apps or []:
                labels.setdefault(app.get("package", ""), app.get("label", ""))
        apps = [
            {"package_name": p, "label": labels.get(p) or p, "seconds": s}
            for p, s in sorted(seconds.items(), key=lambda item: -item[1])
        ]
        body = {
            "date": day,
            "total_seconds": sum(row.total_seconds for row in rows),
            "apps": apps,
            "updated_at": max((row.updated_at for row in rows), default=None),
        }
        return Response(ChildUsageSerializer(body).data)


class DeviceUsageView(APIView):
    authentication_classes = [DeviceAuthentication]
    permission_classes = [IsApprovedDevice]

    @extend_schema(request=UsageUploadSerializer, responses={204: None}, tags=["device"])
    def put(self, request):
        """This phone's screen time for a day (up to 7 days back). Send every hour or so."""
        serializer = UsageUploadSerializer(data=request.data)
        serializer.is_valid(raise_exception=True)
        data = serializer.validated_data
        device: Device = request.auth
        today = family_today(device.child.family)
        if not today - timedelta(days=settings.USAGE_DAYS_BACK) <= data["date"] <= today + timedelta(days=1):
            raise ApiError("invalid_date", "Usage can be sent for the last 7 days only.")
        DeviceDailyUsage.objects.update_or_create(
            device=device,
            date=data["date"],
            defaults={"child_id": device.child_id, "total_seconds": data["total_seconds"], "apps": data["apps"]},
        )
        return Response(status=status.HTTP_204_NO_CONTENT)
