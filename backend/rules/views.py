from django.conf import settings
from django.utils import timezone
from drf_spectacular.utils import OpenApiResponse, extend_schema
from rest_framework import status
from rest_framework.response import Response
from rest_framework.views import APIView

from activity import locate
from activity.models import DeviceDailyUsage
from common.dates import family_today
from families.access import get_child
from families.authentication import DeviceAuthentication, IsApprovedDevice
from families.models import Device

from . import services
from .models import AppRule
from .serializers import (
    AllowedItemListSerializer,
    AllowedItemSerializer,
    AppRuleListSerializer,
    AppRuleSerializer,
    ChildAppsSerializer,
    DeviceRulesSerializer,
    InstalledAppSerializer,
    ScreenRuleSerializer,
)


class ScreenRuleView(APIView):
    @extend_schema(responses=ScreenRuleSerializer, tags=["rules"])
    def get(self, request, child_id):
        """The child's daily limit, task bonus and lock. Created with defaults (120 min) on first use."""
        return Response(ScreenRuleSerializer(services.rule_for(get_child(request.user, child_id))).data)

    @extend_schema(request=ScreenRuleSerializer, responses=ScreenRuleSerializer, tags=["rules"])
    def patch(self, request, child_id):
        """Change the rule. daily_limit_minutes null = no daily limit. Parents only."""
        rule = services.rule_for(get_child(request.user, child_id, write=True))
        serializer = ScreenRuleSerializer(rule, data=request.data, partial=True)
        serializer.is_valid(raise_exception=True)
        return Response(ScreenRuleSerializer(services.update_rule(rule, serializer.validated_data)).data)


class AppRuleListView(APIView):
    @extend_schema(responses=AppRuleSerializer(many=True), tags=["rules"])
    def get(self, request, child_id):
        """Apps with their own rule: blocked, always allowed, a daily limit of their own, or a subject."""
        child = get_child(request.user, child_id)
        return Response(AppRuleSerializer(AppRule.objects.filter(child=child).order_by("label", "package_name"), many=True).data)

    @extend_schema(request=AppRuleSerializer(many=True), responses=AppRuleSerializer(many=True), tags=["rules"])
    def put(self, request, child_id):
        """Replace the whole list. An app left out goes back to the normal daily limit. Parents only.

        A new or changed limited app needs Premium (403 plan_limit, limit per_app_limits)."""
        child = get_child(request.user, child_id, write=True)
        serializer = AppRuleListSerializer(data=request.data, max_length=settings.MAX_APP_RULES_PER_CHILD)
        serializer.is_valid(raise_exception=True)
        return Response(AppRuleSerializer(services.replace_app_rules(child, serializer.validated_data), many=True).data)


class ChildAppsView(APIView):
    @extend_schema(responses=ChildAppsSerializer, tags=["rules"])
    def get(self, request, child_id):
        """Apps installed on the child's connected phones, with the rule for each, for the blocking screen."""
        child = get_child(request.user, child_id)
        devices = Device.objects.filter(child=child, status=Device.Status.ACTIVE).only(
            "installed_apps", "installed_apps_updated_at"
        )
        labels: dict[str, str] = {}
        updated = [d.installed_apps_updated_at for d in devices if d.installed_apps_updated_at]
        for device in devices:
            for app in device.installed_apps or []:
                labels.setdefault(app.get("package", ""), app.get("label", ""))
        rules = {}
        for rule in AppRule.objects.filter(child=child):
            rules[rule.package_name] = rule
            labels.setdefault(rule.package_name, rule.label)
        labels.pop("", None)
        seconds: dict[str, int] = {}
        today = family_today(child.family)
        for row in DeviceDailyUsage.objects.filter(child=child, date=today).only("apps"):
            for package, value in (row.apps or {}).items():
                if isinstance(value, int):
                    seconds[package] = seconds.get(package, 0) + value
        apps = []
        for package, label in labels.items():
            rule = rules.get(package)
            apps.append({
                "package_name": package,
                "label": label or package,
                "mode": rule.mode if rule else None,
                "daily_minutes": rule.daily_minutes if rule else None,
                "subject": rule.subject if rule else "",
                "seconds_today": seconds.get(package, 0),
            })
        apps.sort(key=lambda a: (a["label"].lower(), a["package_name"]))
        return Response(ChildAppsSerializer({"updated_at": max(updated) if updated else None, "apps": apps}).data)


class AllowedItemListView(APIView):
    @extend_schema(responses=AllowedItemSerializer(many=True), tags=["rules"])
    def get(self, request, child_id):
        """Sites and YouTube videos, playlists and channels the child may open inside Birga."""
        child = get_child(request.user, child_id)
        return Response(AllowedItemSerializer(services.allowed_items(child), many=True).data)

    @extend_schema(request=AllowedItemSerializer(many=True), responses=AllowedItemSerializer(many=True), tags=["rules"])
    def put(self, request, child_id):
        """Replace the whole list. Parents only. A new video, playlist or channel needs Premium
        (403 plan_limit, limit youtube_whitelist); sites are free."""
        child = get_child(request.user, child_id, write=True)
        serializer = AllowedItemListSerializer(data=request.data, max_length=settings.MAX_ALLOWED_ITEMS_PER_CHILD)
        serializer.is_valid(raise_exception=True)
        return Response(AllowedItemSerializer(services.replace_allowed_items(child, serializer.validated_data), many=True).data)


# --- Child app ------------------------------------------------------------------------------


class DeviceView(APIView):
    authentication_classes = [DeviceAuthentication]
    permission_classes = [IsApprovedDevice]


class DeviceRulesView(DeviceView):
    @extend_schema(
        responses={200: DeviceRulesSerializer, 304: OpenApiResponse(description="Not changed since the ETag sent.")},
        tags=["device"],
    )
    def get(self, request):
        """Today's rules for this phone. Fetch after a push, on start and every few minutes; keep a copy."""
        data = services.snapshot(request.auth.child)
        etag = services.etag_of(data)
        if request.headers.get("If-None-Match") == etag:
            response = Response(status=status.HTTP_304_NOT_MODIFIED)
        else:
            response = Response(DeviceRulesSerializer({**data, "server_time": timezone.now()}).data)
        response["ETag"] = etag
        return locate.mark(response, request.auth.child_id)


class DeviceAppsView(DeviceView):
    @extend_schema(request=InstalledAppSerializer(many=True), responses={204: None}, tags=["device"])
    def put(self, request):
        """The apps on this phone (only ones with an icon). Send on start and when the list changes."""
        serializer = InstalledAppSerializer(data=request.data, many=True, max_length=settings.MAX_INSTALLED_APPS)
        serializer.is_valid(raise_exception=True)
        apps = {item["package"]: item["label"] for item in serializer.validated_data}
        Device.objects.filter(pk=request.auth.pk).update(
            installed_apps=[{"package": p, "label": label} for p, label in sorted(apps.items())],
            installed_apps_updated_at=timezone.now(),
        )
        return Response(status=status.HTTP_204_NO_CONTENT)
