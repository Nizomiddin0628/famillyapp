from datetime import date, timedelta

from django.utils import timezone
from drf_spectacular.types import OpenApiTypes
from drf_spectacular.utils import OpenApiParameter, extend_schema
from rest_framework import serializers, status
from rest_framework.response import Response
from rest_framework.views import APIView

from common.dates import family_today
from config.errors import ApiError
from families.access import get_child, get_membership
from families.authentication import DeviceAuthentication, IsApprovedDevice

from . import services
from .serializers import (
    DaySerializer,
    DaysSerializer,
    DeviceHealthSerializer,
    DeviceWorkoutUploadSerializer,
    FamilyHealthSerializer,
    StepsSerializer,
    WorkoutResultSerializer,
    WorkoutUploadSerializer,
)

DAYS_PARAM = OpenApiParameter("days", OpenApiTypes.INT, description="How many days back, today included: 1 to 366. Default 30.")
DATE_PARAM = OpenApiParameter("date", OpenApiTypes.DATE, description="Default: today.")


def _days_param(request) -> int:
    raw = request.query_params.get("days") or "30"
    if not raw.isdigit() or not 1 <= int(raw) <= services.MAX_DAYS:
        raise ApiError("invalid_days", "days must be a number from 1 to 366.")
    return int(raw)


def _date_param(request, today: date) -> date:
    raw = request.query_params.get("date")
    if not raw:
        return today
    try:
        day = serializers.DateField().to_internal_value(raw)
    except serializers.ValidationError as exc:
        raise ApiError("invalid_date", "date must look like 2026-12-01.") from exc
    if day > today + timedelta(days=1):
        raise ApiError("invalid_date", "That day has not come yet.")
    return day


class DeviceView(APIView):
    authentication_classes = [DeviceAuthentication]
    permission_classes = [IsApprovedDevice]


def _answer(workout, created, problem) -> Response:
    body = WorkoutResultSerializer({"workout": workout, "task_problem": problem}).data
    return Response(body, status=status.HTTP_201_CREATED if created else status.HTTP_200_OK)


class DeviceStepsView(DeviceView):
    @extend_schema(request=StepsSerializer, responses={204: None}, tags=["health"])
    def put(self, request):
        """The child's steps today (or a day of the last week): the day's total so far."""
        serializer = StepsSerializer(data=request.data)
        serializer.is_valid(raise_exception=True)
        child = request.auth.child
        services.check_date(serializer.validated_data["date"], family_today(child.family))
        services.save_steps(serializer.validated_data["date"], serializer.validated_data["steps"], child=child)
        return Response(status=status.HTTP_204_NO_CONTENT)


class DeviceWorkoutView(DeviceView):
    @extend_schema(request=DeviceWorkoutUploadSerializer, responses={201: WorkoutResultSerializer, 200: WorkoutResultSerializer}, tags=["health"])
    def post(self, request):
        """A run or an exercise. With task (an exercise task) that reached its target, the task is
        handed in for the parents to review. 201 = saved, 200 = already saved (safe to retry)."""
        serializer = DeviceWorkoutUploadSerializer(data=request.data)
        serializer.is_valid(raise_exception=True)
        services.check_date(serializer.validated_data["date"], family_today(request.auth.child.family))
        return _answer(*services.record_workout(serializer.validated_data, device=request.auth))


class DeviceHealthView(DeviceView):
    @extend_schema(responses=DeviceHealthSerializer, tags=["health"])
    def get(self, request):
        """The child's own week and the family's table (everyone's steps today)."""
        child = request.auth.child
        body = services.family_health(child.family)
        body["me"] = next(p for p in body["people"] if p["kind"] == "child" and p["id"] == child.pk)
        return Response(DeviceHealthSerializer(body).data)


class MyStepsView(APIView):
    @extend_schema(request=StepsSerializer, responses={204: None}, tags=["health"])
    def put(self, request):
        """The signed-in adult's own steps: the day's total so far, from the adult's phone."""
        serializer = StepsSerializer(data=request.data)
        serializer.is_valid(raise_exception=True)
        services.check_date(serializer.validated_data["date"], timezone.now().date())
        services.save_steps(serializer.validated_data["date"], serializer.validated_data["steps"], user=request.user)
        return Response(status=status.HTTP_204_NO_CONTENT)


class MyWorkoutView(APIView):
    @extend_schema(request=WorkoutUploadSerializer, responses={201: WorkoutResultSerializer, 200: WorkoutResultSerializer}, tags=["health"])
    def post(self, request):
        """The adult's own run or exercise. 201 = saved, 200 = already saved."""
        serializer = WorkoutUploadSerializer(data=request.data)
        serializer.is_valid(raise_exception=True)
        services.check_date(serializer.validated_data["date"], timezone.now().date())
        return _answer(*services.record_workout(serializer.validated_data, user=request.user))


class FamilyHealthView(APIView):
    @extend_schema(responses=FamilyHealthSerializer, tags=["health"])
    def get(self, request, family_id):
        """Sog'lom hayot for the whole family: every child's and adult's steps, runs and today's
        workouts, most steps first. Any member."""
        membership = get_membership(request.user, family_id)
        return Response(FamilyHealthSerializer(services.family_health(membership.family)).data)


# --- History: the days, and one day with its routes -------------------------------------------------


class DeviceDaysView(DeviceView):
    @extend_schema(parameters=[DAYS_PARAM], responses=DaysSerializer, tags=["health"])
    def get(self, request):
        """The child's own days: steps, walked and run metres, calories (the "Kunlar tarixi" screen)."""
        child = request.auth.child
        return Response(DaysSerializer(services.days(_days_param(request), family_today(child.family), child=child)).data)


class DeviceDayView(DeviceView):
    @extend_schema(parameters=[DATE_PARAM], responses=DaySerializer, tags=["health"])
    def get(self, request):
        """One day of the child's: the runs with their routes on the map, the exercises."""
        child = request.auth.child
        return Response(DaySerializer(services.day(_date_param(request, family_today(child.family)), child=child)).data)


class MyDaysView(APIView):
    @extend_schema(parameters=[DAYS_PARAM], responses=DaysSerializer, tags=["health"])
    def get(self, request):
        """The signed-in adult's own days."""
        return Response(DaysSerializer(services.days(_days_param(request), services.adult_today(request.user), user=request.user)).data)


class MyDayView(APIView):
    @extend_schema(parameters=[DATE_PARAM], responses=DaySerializer, tags=["health"])
    def get(self, request):
        """One day of the adult's own, with the runs' routes."""
        return Response(DaySerializer(services.day(_date_param(request, services.adult_today(request.user)), user=request.user)).data)


class ChildDaysView(APIView):
    @extend_schema(parameters=[DAYS_PARAM], responses=DaysSerializer, tags=["health"])
    def get(self, request, child_id):
        """A child's days, for the family's adults (parents and guardians)."""
        child = get_child(request.user, child_id)
        return Response(DaysSerializer(services.days(_days_param(request), family_today(child.family), child=child)).data)


class ChildDayView(APIView):
    @extend_schema(parameters=[DATE_PARAM], responses=DaySerializer, tags=["health"])
    def get(self, request, child_id):
        """One day of a child's, with the runs' routes: for the family's adults."""
        child = get_child(request.user, child_id)
        return Response(DaySerializer(services.day(_date_param(request, family_today(child.family)), child=child)).data)
