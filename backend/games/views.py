from django.utils import timezone
from drf_spectacular.utils import extend_schema
from rest_framework import status
from rest_framework.response import Response
from rest_framework.views import APIView

from activity import locate
from common.dates import family_today
from families.access import get_child, get_membership
from families.authentication import DeviceAuthentication, IsApprovedDevice

from . import services
from .models import GameProgress, GameSettings
from .serializers import (
    AdultGamesSerializer,
    AdultRoundResultSerializer,
    DeviceGamesSerializer,
    GameSettingsSerializer,
    GamesSerializer,
    NewRoundSerializer,
    RoundResultSerializer,
)


class GamesView(APIView):
    @extend_schema(responses=GamesSerializer, tags=["games"])
    def get(self, request, child_id):
        """The child's brain games: the parents' settings, each game's level and the last week."""
        child = get_child(request.user, child_id)
        return Response(GamesSerializer(services.report(child)).data)

    @extend_schema(request=GameSettingsSerializer, responses=GamesSerializer, tags=["games"])
    def patch(self, request, child_id):
        """Turn the games on or off, or change the most points a day they give. Parents only."""
        child = get_child(request.user, child_id, write=True)
        settings, _ = GameSettings.objects.get_or_create(child=child)
        serializer = GameSettingsSerializer(settings, data=request.data, partial=True)
        serializer.is_valid(raise_exception=True)
        serializer.save()
        services.changed(child.id)
        return Response(GamesSerializer(services.report(child)).data)


class FamilyGamesView(APIView):
    @extend_schema(responses=AdultGamesSerializer, tags=["games"])
    def get(self, request, family_id):
        """Kunning oʻyini for the adults: today's family game, the family board and the adult's levels."""
        family = get_membership(request.user, family_id).family
        return Response(AdultGamesSerializer(services.adult_snapshot(request.user, family)).data)


class FamilyRoundView(APIView):
    @extend_schema(request=NewRoundSerializer, responses=AdultRoundResultSerializer, tags=["games"])
    def post(self, request, family_id):
        """A round a parent or grandparent played. It counts on the family board only; the same id counts once."""
        family = get_membership(request.user, family_id).family
        serializer = NewRoundSerializer(data=request.data)
        serializer.is_valid(raise_exception=True)
        now = timezone.now()
        played, _ = services.record_adult(request.user, family, serializer.validated_data, now)
        result = {
            "points": played.score,
            "bonus": getattr(played, "bonus", 0),
            "points_today": services.adult_score_on(request.user, family, family_today(family, now)),
            "level": services.adult_level(request.user, family, played.game),
        }
        return Response(AdultRoundResultSerializer(result).data)


# --- Child app ------------------------------------------------------------------------------


class DeviceView(APIView):
    authentication_classes = [DeviceAuthentication]
    permission_classes = [IsApprovedDevice]


class DeviceGamesView(DeviceView):
    @extend_schema(responses=DeviceGamesSerializer, tags=["device"])
    def get(self, request):
        """Whether the child may play, today's points from games and the level in each game."""
        response = Response(DeviceGamesSerializer(services.snapshot(request.auth.child)).data)
        return locate.mark(response, request.auth.child_id)


class DeviceRoundView(DeviceView):
    @extend_schema(request=NewRoundSerializer, responses=RoundResultSerializer, tags=["device"])
    def post(self, request):
        """A finished round. Sent again later if the phone was offline; the same id counts once."""
        child = request.auth.child
        serializer = NewRoundSerializer(data=request.data)
        serializer.is_valid(raise_exception=True)
        now = timezone.now()
        played, _ = services.record(child, serializer.validated_data, now)
        child.refresh_from_db(fields=["points_balance"])
        level = GameProgress.objects.filter(child=child, game=played.game).values_list("level", flat=True).first()
        result = {
            "points": played.points,
            "bonus": getattr(played, "bonus", 0),
            "points_today": services.points_on(child, family_today(child.family, now)),
            "level": level or played.level,
            "balance": child.points_balance,
        }
        return Response(RoundResultSerializer(result).data, status=status.HTTP_200_OK)
