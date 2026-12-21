from datetime import timedelta

from django.conf import settings
from django.utils import timezone
from drf_spectacular.types import OpenApiTypes
from drf_spectacular.utils import OpenApiParameter, extend_schema
from rest_framework import serializers, status
from rest_framework.exceptions import NotFound
from rest_framework.response import Response
from rest_framework.views import APIView

from billing import services as billing
from common.dates import day_bounds, family_today
from config.errors import ApiError
from families.access import get_child, get_membership, require_parent
from families.authentication import DeviceAuthentication, IsApprovedDevice
from families.models import Device
from push import services as push

from . import alerts, locate, zones
from .models import Alert, DeviceDailyUsage, LocationPoint, Zone
from .serializers import (
    AlertPageSerializer,
    ChildUsageSerializer,
    DeviceAlertSerializer,
    LastLocationSerializer,
    LocateResponseSerializer,
    LocationDaySerializer,
    LocationUploadSerializer,
    SosSerializer,
    UsageUploadSerializer,
    ZoneSerializer,
    DeviceZoneSerializer,
)


class DeviceView(APIView):
    authentication_classes = [DeviceAuthentication]
    permission_classes = [IsApprovedDevice]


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


class DeviceUsageView(DeviceView):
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


# --- Location and SOS -------------------------------------------------------------------------


class DeviceLocationView(DeviceView):
    @extend_schema(request=LocationUploadSerializer, responses={204: None}, tags=["device"])
    def post(self, request):
        """Locations taken since the last upload (up to 100 at once, at most 7 days old). Safe to send again."""
        serializer = LocationUploadSerializer(data=request.data)
        serializer.is_valid(raise_exception=True)
        device: Device = request.auth
        now = timezone.now()
        oldest = now - timedelta(days=settings.USAGE_DAYS_BACK)
        rows, seen = [], set()
        for point in serializer.validated_data["points"]:
            if oldest <= point["recorded_at"] <= now + timedelta(minutes=5) and point["recorded_at"] not in seen:
                seen.add(point["recorded_at"])
                rows.append(LocationPoint(device=device, child_id=device.child_id, **point))
        # Sending again after a lost answer is safe: points already stored are skipped.
        LocationPoint.objects.bulk_create(rows, ignore_conflicts=True)
        # Xavfsiz zonalar: where the child is now (the newest point) against the family's places.
        if rows:
            last = max(rows, key=lambda row: row.recorded_at)
            zones.check(device.child, last.latitude, last.longitude, last.accuracy_m, last.recorded_at, device=device)
        # While an adult keeps the child's page open the ask is renewed, and a phone that is sending
        # its place every few seconds learns of it here, with or without push.
        return locate.mark(Response(status=status.HTTP_204_NO_CONTENT), device.child_id)


class DeviceSosView(DeviceView):
    @extend_schema(request=SosSerializer, responses={201: None}, tags=["device"])
    def post(self, request):
        """The SOS button. Every adult of the family gets an urgent push with the child's location, and
        a Telegram message if they linked the bot."""
        serializer = SosSerializer(data=request.data)
        serializer.is_valid(raise_exception=True)
        data = serializer.validated_data
        device: Device = request.auth
        child = device.child
        if "latitude" in data:
            point = LocationPoint(device=device, child=child, is_sos=True, recorded_at=timezone.now(), **data)
            LocationPoint.objects.bulk_create([point], ignore_conflicts=True)
        # A child pressing the button again and again within half a minute gives one alert.
        if alerts.first_in(f"sos:{child.pk}", 30):
            alerts.raise_alert(child, Alert.Kind.SOS, device=device, data={"has_location": "latitude" in data})
            from tgbot import services as telegram  # tgbot's report reads this app's models

            telegram.sos(child, data.get("latitude"), data.get("longitude"))
        return Response(status=status.HTTP_201_CREATED)


class DevicePickupView(DeviceView):
    @extend_schema(request=SosSerializer, responses={201: None}, tags=["device"])
    def post(self, request):
        """ "Meni olib keting": the child asks to be picked up. Every adult of the family gets a push
        with the child's place; not an alarm like the SOS, but it comes through quiet hours too."""
        serializer = SosSerializer(data=request.data)
        serializer.is_valid(raise_exception=True)
        data = serializer.validated_data
        device: Device = request.auth
        child = device.child
        if "latitude" in data:
            point = LocationPoint(device=device, child=child, recorded_at=timezone.now(), **data)
            LocationPoint.objects.bulk_create([point], ignore_conflicts=True)
        # Pressed again within a minute: one request.
        if alerts.first_in(f"pickup:{child.pk}", 60):
            alerts.raise_alert(child, Alert.Kind.PICKUP, device=device, data={"has_location": "latitude" in data})
        return Response(status=status.HTTP_201_CREATED)


class DeviceAlertView(DeviceView):
    @extend_schema(request=DeviceAlertSerializer, responses={201: None}, tags=["device"])
    def post(self, request):
        """The phone reports that protection was weakened: a permission removed or an uninstall attempt."""
        serializer = DeviceAlertSerializer(data=request.data)
        serializer.is_valid(raise_exception=True)
        kind, detail = serializer.validated_data["kind"], serializer.validated_data["detail"]
        device: Device = request.auth
        if alerts.first_in(f"{kind}:{device.pk}:{detail}", 600):
            # The child switched the location off (or took Birga's permission for it): said in plain words.
            location = kind == "protection_off" and detail.startswith("location")
            alerts.raise_alert(device.child, kind, device=device, data={"detail": detail} if detail else {},
                               push_kind="location_off" if location else None)
        return Response(status=status.HTTP_201_CREATED)


class ChildLocationView(APIView):
    @extend_schema(responses=LastLocationSerializer, tags=["location"])
    def get(self, request, child_id):
        """Where the child's phone was last. Free and Premium alike."""
        child = get_child(request.user, child_id)
        point = LocationPoint.objects.filter(child=child).order_by("-recorded_at").first()
        return Response(LastLocationSerializer({"location": point}).data)


class ChildLocationDayView(APIView):
    @extend_schema(
        parameters=[OpenApiParameter("date", OpenApiTypes.DATE, description="Default: today in the family's time zone.")],
        responses=LocationDaySerializer,
        tags=["location"],
    )
    def get(self, request, child_id):
        """The route of a day. Needs a plan with location history (Premium: 30 days); else 403 plan_limit."""
        child = get_child(request.user, child_id)
        plan = billing.current_plan(child.family_id)
        today = family_today(child.family)
        raw = request.query_params.get("date")
        try:
            day = serializers.DateField().to_internal_value(raw) if raw else today
        except serializers.ValidationError as exc:
            raise ApiError("invalid_date", "date must look like 2026-12-01.") from exc
        if plan.location_history_days <= 0 or day < today - timedelta(days=plan.location_history_days - 1):
            raise ApiError(
                "plan_limit",
                "The family's plan does not keep location history this far back.",
                status.HTTP_403_FORBIDDEN,
                limit="location_history_days",
                allowed=plan.location_history_days,
                plan=plan.code,
            )
        start, end = day_bounds(child.family, day)
        points = LocationPoint.objects.filter(child=child, recorded_at__gte=start, recorded_at__lt=end).order_by(
            "recorded_at"
        )[:2000]
        return Response(LocationDaySerializer({"date": day, "points": points}).data)


class ChildLocateView(APIView):
    @extend_schema(request=None, responses={202: LocateResponseSerializer}, tags=["location"])
    def post(self, request, child_id):
        """Jonli kuzatuv: the child's phones send their place from GPS about every 10 seconds for the
        next 90 seconds (by push at once, or with the answers to their checks when push does not reach
        them). The parents' app asks again every 35 seconds while the child's place is on its screen."""
        child = get_child(request.user, child_id)
        requested = alerts.first_in(f"locate:{child.pk}", 30)
        if requested:
            locate.ask(child.pk)
            push.notify_child(child.pk, "locate_now", high_priority=True)
        return Response({"requested": requested}, status=status.HTTP_202_ACCEPTED)


# --- Alerts for the parents -------------------------------------------------------------------


class FamilyAlertListView(APIView):
    @extend_schema(
        parameters=[
            OpenApiParameter("before", OpenApiTypes.UUID, description="next_before of the previous page."),
            OpenApiParameter("unseen", OpenApiTypes.BOOL, description="true = only alerts not marked as seen."),
        ],
        responses=AlertPageSerializer,
        tags=["location"],
    )
    def get(self, request, family_id):
        """SOS, silent phones and protection warnings, newest first, 50 at a time."""
        membership = get_membership(request.user, family_id)
        alerts_qs = Alert.objects.filter(family=membership.family).select_related("child")
        unseen_count = alerts_qs.filter(seen_at__isnull=True).count()
        if request.query_params.get("unseen", "").lower() in {"1", "true", "yes"}:
            alerts_qs = alerts_qs.filter(seen_at__isnull=True)
        before = request.query_params.get("before")
        if before:
            try:
                alerts_qs = alerts_qs.filter(id__lt=serializers.UUIDField().to_internal_value(before))
            except serializers.ValidationError as exc:
                raise ApiError("invalid_before", "before must be next_before from the previous page.") from exc
        page = list(alerts_qs.order_by("-id")[:51])
        body = {"unseen_count": unseen_count, "alerts": page[:50], "next_before": page[49].id if len(page) > 50 else None}
        return Response(AlertPageSerializer(body).data)


class FamilyAlertSeenView(APIView):
    @extend_schema(request=None, responses={204: None}, tags=["location"])
    def post(self, request, family_id):
        """Mark every alert of the family as seen (the badge goes to 0)."""
        membership = get_membership(request.user, family_id)
        Alert.objects.filter(family=membership.family, seen_at__isnull=True).update(seen_at=timezone.now())
        return Response(status=status.HTTP_204_NO_CONTENT)


def _zone_limit(family_id) -> int:
    return zones.FREE_ZONES if billing.current_plan(family_id).code == "free" else zones.MAX_ZONES


class FamilyZonesView(APIView):
    @extend_schema(responses=ZoneSerializer(many=True), tags=["location"])
    def get(self, request, family_id):
        """Xavfsiz zonalar: the family's places, each with the children who are there now."""
        get_membership(request.user, family_id)
        return Response(ZoneSerializer(zones.of_family(family_id), many=True).data)

    @extend_schema(request=ZoneSerializer, responses={201: ZoneSerializer}, tags=["location"])
    def post(self, request, family_id):
        """A new place. Parents only. The free plan keeps two (home and school); more is 403 plan_limit."""
        membership = get_membership(request.user, family_id)
        require_parent(membership)
        serializer = ZoneSerializer(data=request.data)
        serializer.is_valid(raise_exception=True)
        allowed = _zone_limit(family_id)
        if Zone.objects.filter(family_id=family_id).count() >= allowed:
            raise ApiError(
                "plan_limit", "The family's plan has no room for another place.", status.HTTP_403_FORBIDDEN,
                limit="zones", allowed=allowed, plan=billing.current_plan(family_id).code,
            )
        zone = Zone.objects.create(family_id=family_id, created_by=request.user, **serializer.validated_data)
        zones.changed(family_id)
        return Response(ZoneSerializer(zones.data(zone)).data, status=status.HTTP_201_CREATED)


class FamilyZoneView(APIView):
    def zone(self, request, family_id, zone_id) -> Zone:
        require_parent(get_membership(request.user, family_id))
        zone = Zone.objects.filter(pk=zone_id, family_id=family_id).first()
        if zone is None:
            raise NotFound()
        return zone

    @extend_schema(request=ZoneSerializer, responses=ZoneSerializer, tags=["location"])
    def patch(self, request, family_id, zone_id):
        """Another name, centre or radius. Who is inside is worked out again from the next locations."""
        zone = self.zone(request, family_id, zone_id)
        serializer = ZoneSerializer(data=request.data, partial=True)
        serializer.is_valid(raise_exception=True)
        moved = any(key in serializer.validated_data for key in ("latitude", "longitude", "radius_m"))
        for key, value in serializer.validated_data.items():
            setattr(zone, key, value)
        zone.save()
        if moved:
            zone.presences.all().delete()  # another circle: nobody "left" the old one
            zones.changed(family_id)
        return Response(ZoneSerializer(zones.data(zone)).data)

    @extend_schema(responses={204: None}, tags=["location"])
    def delete(self, request, family_id, zone_id):
        self.zone(request, family_id, zone_id).delete()
        zones.changed(family_id)
        return Response(status=status.HTTP_204_NO_CONTENT)


class DeviceZonesView(DeviceView):
    @extend_schema(responses=DeviceZoneSerializer(many=True), tags=["device"])
    def get(self, request):
        """The family's places, for the phone to have Android watch their edges: on coming in or
        going out the phone sends its place at once (device/locations/), and the server says who came or left."""
        device: Device = request.auth
        return Response(DeviceZoneSerializer(zones.for_phone(device.child.family_id), many=True).data)
