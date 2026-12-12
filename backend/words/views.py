from django.shortcuts import get_object_or_404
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
from .models import WordList, WordSettings
from .serializers import (
    ChangeListSerializer,
    DeviceWordsSerializer,
    NewListSerializer,
    NewReviewSerializer,
    ReviewResultSerializer,
    WordSettingsSerializer,
    WordsSerializer,
)


def report(child):
    return Response(WordsSerializer(services.report(child)).data)


class WordsView(APIView):
    @extend_schema(responses=WordsSerializer, tags=["words"])
    def get(self, request, child_id):
        """The child's words: the parents' settings, every list with the child's progress, the last week."""
        return report(get_child(request.user, child_id))

    @extend_schema(request=WordSettingsSerializer, responses=WordsSerializer, tags=["words"])
    def patch(self, request, child_id):
        """Turn words on or off, change the new words and the most points a day, pick Birga's lists. Parents only."""
        child = get_child(request.user, child_id, write=True)
        settings = services.settings_of(child)
        if settings._state.adding:
            today = family_today(child.family)
            settings.save()
            settings.lists.set(services.default_lists(child, today))
        serializer = WordSettingsSerializer(settings, data=request.data, partial=True)
        serializer.is_valid(raise_exception=True)
        serializer.save()
        services.changed(child.id)
        return report(child)


class WordListsView(APIView):
    @extend_schema(request=NewListSerializer, responses={201: WordsSerializer}, tags=["words"])
    def post(self, request, child_id):
        """A list of the parents' own words for this child. Parents only."""
        child = get_child(request.user, child_id, write=True)
        serializer = NewListSerializer(data=request.data)
        serializer.is_valid(raise_exception=True)
        services.save_list(child, serializer.validated_data)
        services.changed(child.id)
        return Response(WordsSerializer(services.report(child)).data, status=status.HTTP_201_CREATED)


class WordListView(APIView):
    def own(self, request, child_id, list_id):
        child = get_child(request.user, child_id, write=True)
        return child, get_object_or_404(WordList, pk=list_id, child=child)

    @extend_schema(request=ChangeListSerializer, responses=WordsSerializer, tags=["words"])
    def patch(self, request, child_id, list_id):
        """Change a list's title, language or words. The words sent replace the old ones. Parents only."""
        child, word_list = self.own(request, child_id, list_id)
        serializer = ChangeListSerializer(data=request.data)
        serializer.is_valid(raise_exception=True)
        services.save_list(child, serializer.validated_data, word_list)
        services.changed(child.id)
        return report(child)

    @extend_schema(responses=WordsSerializer, tags=["words"])
    def delete(self, request, child_id, list_id):
        """Remove one of the parents' lists, with the child's progress in it. Parents only."""
        child, word_list = self.own(request, child_id, list_id)
        word_list.delete()
        services.changed(child.id)
        return report(child)


# --- Child app ------------------------------------------------------------------------------


class DeviceView(APIView):
    authentication_classes = [DeviceAuthentication]
    permission_classes = [IsApprovedDevice]


class DeviceWordsView(DeviceView):
    @extend_schema(responses=DeviceWordsSerializer, tags=["device"])
    def get(self, request):
        """Today's words and whether the child may learn them."""
        response = Response(DeviceWordsSerializer(services.snapshot(request.auth.child)).data)
        return locate.mark(response, request.auth.child_id)


class DeviceReviewView(DeviceView):
    @extend_schema(request=NewReviewSerializer, responses=ReviewResultSerializer, tags=["device"])
    def post(self, request):
        """One answer. Sent again later if the phone was offline; the same id counts once."""
        child = request.auth.child
        serializer = NewReviewSerializer(data=request.data)
        serializer.is_valid(raise_exception=True)
        now = timezone.now()
        review, state = services.record(child, serializer.validated_data, now)
        child.refresh_from_db(fields=["points_balance"])
        result = {
            "points": review.points,
            "points_today": services.points_on(child, family_today(child.family, now)),
            "counted": review.counted,
            "box": state.box if state else 1,
            "learned": bool(state and state.learned_at),
            "balance": child.points_balance,
        }
        return Response(ReviewResultSerializer(result).data, status=status.HTTP_200_OK)
