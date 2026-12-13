from django.utils import timezone
from drf_spectacular.utils import extend_schema
from rest_framework import status
from rest_framework.response import Response
from rest_framework.views import APIView

from activity import locate
from common.dates import family_today
from families.access import get_child
from families.authentication import DeviceAuthentication, IsApprovedDevice

from . import services
from .models import LanguageSettings
from .serializers import (
    DeviceLanguagesSerializer,
    LanguageSettingsSerializer,
    LanguagesSerializer,
    NewResultSerializer,
    ResultSerializer,
)


class LanguagesView(APIView):
    @extend_schema(responses=LanguagesSerializer, tags=["languages"])
    def get(self, request, child_id):
        """The child's language lessons: the parents' settings, the lessons done and the last week."""
        child = get_child(request.user, child_id)
        return Response(LanguagesSerializer(services.report(child)).data)

    @extend_schema(request=LanguageSettingsSerializer, responses=LanguagesSerializer, tags=["languages"])
    def patch(self, request, child_id):
        """Turn the lessons on or off, pick the languages, change the most points a day. Parents only."""
        child = get_child(request.user, child_id, write=True)
        settings, _ = LanguageSettings.objects.get_or_create(child=child)
        serializer = LanguageSettingsSerializer(settings, data=request.data, partial=True)
        serializer.is_valid(raise_exception=True)
        serializer.save()
        services.changed(child.id)
        return Response(LanguagesSerializer(services.report(child)).data)


# --- Child app ------------------------------------------------------------------------------


class DeviceView(APIView):
    authentication_classes = [DeviceAuthentication]
    permission_classes = [IsApprovedDevice]


class DeviceLanguagesView(DeviceView):
    @extend_schema(responses=DeviceLanguagesSerializer, tags=["device"])
    def get(self, request):
        """Whether the child may learn, which languages, today's points and the lessons done."""
        response = Response(DeviceLanguagesSerializer(services.snapshot(request.auth.child)).data)
        return locate.mark(response, request.auth.child_id)


class DeviceResultView(DeviceView):
    @extend_schema(request=NewResultSerializer, responses=ResultSerializer, tags=["device"])
    def post(self, request):
        """A finished lesson. Sent again later if the phone was offline; the same id counts once."""
        child = request.auth.child
        serializer = NewResultSerializer(data=request.data)
        serializer.is_valid(raise_exception=True)
        now = timezone.now()
        result, _ = services.record(child, serializer.validated_data, now)
        child.refresh_from_db(fields=["points_balance"])
        answer = {
            "points": result.points,
            "points_today": services.points_on(child, family_today(child.family, now)),
            "passed": result.passed,
            "balance": child.points_balance,
        }
        return Response(ResultSerializer(answer).data, status=status.HTTP_200_OK)
