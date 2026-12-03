from django.utils import timezone
from drf_spectacular.utils import extend_schema
from rest_framework import status
from rest_framework.response import Response
from rest_framework.views import APIView

from common.dates import family_today
from families.access import get_membership
from families.authentication import DeviceAuthentication, IsApprovedDevice

from . import services
from .serializers import (
    DeviceHealthSerializer,
    DeviceWorkoutUploadSerializer,
    FamilyHealthSerializer,
    StepsSerializer,
    WorkoutResultSerializer,
    WorkoutUploadSerializer,
)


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
