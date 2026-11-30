from datetime import timedelta

from django.core.files.storage import default_storage
from django.db.models import Sum
from django.http import FileResponse
from drf_spectacular.types import OpenApiTypes
from drf_spectacular.utils import OpenApiParameter, OpenApiResponse, extend_schema
from rest_framework import serializers, status
from rest_framework.exceptions import NotFound
from rest_framework.parsers import MultiPartParser
from rest_framework.response import Response
from rest_framework.views import APIView

from common.dates import family_today
from config.errors import ApiError
from families.access import get_child, get_membership, require_parent
from families.authentication import DeviceAuthentication, IsApprovedDevice
from families.models import Child, Membership

from . import photos, services
from .models import Task, TaskSubmission, TaskTemplate
from .serializers import (
    DayListSerializer,
    DoneSerializer,
    PhotoKeySerializer,
    PhotoUploadSerializer,
    ReviewSerializer,
    SubmissionBriefSerializer,
    SubmissionSerializer,
    SubmitSerializer,
    TaskCreateSerializer,
    TaskSerializer,
    TaskTemplateSerializer,
    TaskUpdateSerializer,
    WeekSerializer,
)

DATE_PARAM = OpenApiParameter("date", OpenApiTypes.DATE, description="Default: today in the family's time zone.")


def _day_param(request, family):
    raw = request.query_params.get("date")
    if not raw:
        return family_today(family)
    try:
        return serializers.DateField().to_internal_value(raw)
    except serializers.ValidationError as exc:
        raise ApiError("invalid_date", "date must look like 2026-12-01.") from exc


def _get_task(user, task_id, *, write=False) -> Task:
    """Parents change every task of the family; an adult may also change their own tasks."""
    task = Task.objects.select_related("child", "family").filter(pk=task_id).first()
    if task is None:
        raise NotFound()
    membership = get_membership(user, task.family_id)
    if write and task.assignee_id != user.pk:
        require_parent(membership)
    return task


def _user_param(request, membership):
    raw = request.query_params.get("assignee") or request.query_params.get("user")
    if not raw or raw == "me":
        return request.user.pk
    try:
        user_id = serializers.UUIDField().to_internal_value(raw)
    except serializers.ValidationError as exc:
        raise ApiError("invalid_user", "Must be an adult's id or me.") from exc
    if not Membership.objects.filter(family=membership.family, user_id=user_id).exists():
        raise ApiError("invalid_user", "No such adult in this family.")
    return user_id


def _get_submission(user, submission_id, *, write=False) -> TaskSubmission:
    submission = TaskSubmission.objects.select_related("task__child").filter(pk=submission_id).first()
    if submission is None:
        raise NotFound()
    membership = get_membership(user, submission.task.family_id)
    if write:
        require_parent(membership)
    return submission


def _day_body(child: Child, day) -> dict:
    return {"date": day, "tasks": [{"task": t, "submission": s} for t, s in services.day_list(child, day)]}


# --- Parent app -----------------------------------------------------------------------------


class TaskTemplateListView(APIView):
    @extend_schema(
        parameters=[OpenApiParameter("audience", OpenApiTypes.STR, enum=["child", "parent"], description="Default: child.")],
        responses=TaskTemplateSerializer(many=True),
        tags=["tasks"],
    )
    def get(self, request):
        """Ready-made tasks in three languages: for children, or (audience=parent) for the parents themselves."""
        audience = request.query_params.get("audience") or "child"
        if audience not in {"child", "parent"}:
            raise ApiError("invalid_audience", "audience must be child or parent.")
        templates = TaskTemplate.objects.filter(is_active=True, audience=audience)
        return Response(TaskTemplateSerializer(templates, many=True).data)


class FamilyTaskListView(APIView):
    @extend_schema(
        parameters=[
            OpenApiParameter("child", OpenApiTypes.UUID, description="Only this child's tasks."),
            OpenApiParameter(
                "assignee", OpenApiTypes.STR, description='An adult\'s own tasks instead: their id, or "me".'
            ),
            OpenApiParameter("archived", OpenApiTypes.BOOL, description="true = archived tasks instead of active ones."),
        ],
        responses=TaskSerializer(many=True),
        tags=["tasks"],
    )
    def get(self, request, family_id):
        """The family's tasks for children (or with assignee=, an adult's own tasks); active unless archived=true."""
        membership = get_membership(request.user, family_id)
        archived = request.query_params.get("archived", "").lower() in {"1", "true", "yes"}
        tasks = Task.objects.filter(family=membership.family, is_active=not archived)
        if request.query_params.get("assignee"):
            tasks = tasks.filter(assignee_id=_user_param(request, membership))
            return Response(TaskSerializer(tasks.order_by("created_at"), many=True).data)
        tasks = tasks.filter(child__isnull=False)
        child_id = request.query_params.get("child")
        if child_id:
            try:
                tasks = tasks.filter(child_id=serializers.UUIDField().to_internal_value(child_id))
            except serializers.ValidationError as exc:
                raise ApiError("invalid_child", "child must be a child id.") from exc
        return Response(TaskSerializer(tasks.order_by("created_at"), many=True).data)

    @extend_schema(request=TaskCreateSerializer, responses={201: TaskSerializer}, tags=["tasks"])
    def post(self, request, family_id):
        """Give a child a task (parents only), or add an adult's own task (parents for anyone, others for themselves)."""
        membership = get_membership(request.user, family_id)
        serializer = TaskCreateSerializer(data=request.data)
        serializer.is_valid(raise_exception=True)
        data = serializer.validated_data
        if "assignee" in data:
            assignee = Membership.objects.filter(family=membership.family, user_id=data["assignee"]).first()
            if assignee is None:
                raise ApiError("invalid_user", "No such adult in this family.")
            if assignee.user_id != request.user.pk:
                require_parent(membership)
            task = services.create_adult_task(membership.family, assignee.user, request.user, data)
            return Response(TaskSerializer(task).data, status=status.HTTP_201_CREATED)
        require_parent(membership)
        child = Child.objects.filter(pk=data["child"], family=membership.family).first()
        if child is None:
            raise ApiError("invalid_child", "No such child in this family.")
        task = services.create_task(child, request.user, data)
        return Response(TaskSerializer(task).data, status=status.HTTP_201_CREATED)


class TaskDetailView(APIView):
    @extend_schema(responses=TaskSerializer, tags=["tasks"])
    def get(self, request, task_id):
        return Response(TaskSerializer(_get_task(request.user, task_id)).data)

    @extend_schema(request=TaskUpdateSerializer, responses=TaskSerializer, tags=["tasks"])
    def patch(self, request, task_id):
        """Change a task. Hand-ins already made keep the points they got. Parents only."""
        task = _get_task(request.user, task_id, write=True)
        serializer = TaskUpdateSerializer(task, data=request.data, partial=True)
        serializer.is_valid(raise_exception=True)
        return Response(TaskSerializer(services.update_task(task, serializer.validated_data)).data)

    @extend_schema(responses={204: None}, tags=["tasks"])
    def delete(self, request, task_id):
        """Archive the task: it stops appearing, its history stays. Parents only."""
        services.archive_task(_get_task(request.user, task_id, write=True))
        return Response(status=status.HTTP_204_NO_CONTENT)


class ChildDayView(APIView):
    @extend_schema(parameters=[DATE_PARAM], responses=DayListSerializer, tags=["tasks"])
    def get(self, request, child_id):
        """The child's tasks on a day and what was handed in: the same list the child sees."""
        child = get_child(request.user, child_id)
        return Response(DayListSerializer(_day_body(child, _day_param(request, child.family))).data)


class SubmissionListView(APIView):
    @extend_schema(
        parameters=[
            OpenApiParameter(
                "status", OpenApiTypes.STR, enum=["pending", "approved", "rejected"], description="Default: pending."
            ),
            OpenApiParameter("child", OpenApiTypes.UUID),
        ],
        responses=SubmissionSerializer(many=True),
        tags=["tasks"],
    )
    def get(self, request, family_id):
        """Hand-ins to review, newest first (at most 100)."""
        membership = get_membership(request.user, family_id)
        wanted = request.query_params.get("status") or TaskSubmission.Status.PENDING
        if wanted not in TaskSubmission.Status.values:
            raise ApiError("invalid_status", "status must be pending, approved or rejected.")
        submissions = TaskSubmission.objects.filter(task__family=membership.family, status=wanted)
        child_id = request.query_params.get("child")
        if child_id:
            try:
                submissions = submissions.filter(task__child_id=serializers.UUIDField().to_internal_value(child_id))
            except serializers.ValidationError as exc:
                raise ApiError("invalid_child", "child must be a child id.") from exc
        submissions = submissions.select_related("task__child").order_by("-submitted_at")[:100]
        return Response(SubmissionSerializer(submissions, many=True).data)


class SubmissionApproveView(APIView):
    @extend_schema(request=ReviewSerializer, responses=SubmissionSerializer, tags=["tasks"])
    def post(self, request, submission_id):
        """Approve: the child gets the points and bonus minutes. Approving twice changes nothing. Parents only."""
        submission = _get_submission(request.user, submission_id, write=True)
        serializer = ReviewSerializer(data=request.data)
        serializer.is_valid(raise_exception=True)
        submission = services.approve(submission, request.user, serializer.validated_data["note"])
        return Response(SubmissionSerializer(_get_submission(request.user, submission.pk)).data)


class SubmissionRejectView(APIView):
    @extend_schema(request=ReviewSerializer, responses=SubmissionSerializer, tags=["tasks"])
    def post(self, request, submission_id):
        """Send the task back with a note; the child may hand it in again. Parents only."""
        submission = _get_submission(request.user, submission_id, write=True)
        serializer = ReviewSerializer(data=request.data)
        serializer.is_valid(raise_exception=True)
        submission = services.reject(submission, request.user, serializer.validated_data["note"])
        return Response(SubmissionSerializer(_get_submission(request.user, submission.pk)).data)


class SubmissionPhotoView(APIView):
    @extend_schema(
        responses={(200, "image/*"): OpenApiResponse(OpenApiTypes.BINARY, description="The picture.")},
        tags=["tasks"],
    )
    def get(self, request, submission_id):
        """The hand-in's photo. 404 photo_gone once it was deleted (photos live 7 days)."""
        submission = _get_submission(request.user, submission_id)
        key = submission.photo_key
        if not key or not default_storage.exists(key):
            raise ApiError("photo_gone", "The photo is no longer kept.", status.HTTP_404_NOT_FOUND)
        response = FileResponse(default_storage.open(key, "rb"), content_type=photos.content_type(key))
        response["Cache-Control"] = "private, max-age=86400"
        return response


class FamilyMyDayView(APIView):
    @extend_schema(
        parameters=[DATE_PARAM, OpenApiParameter("user", OpenApiTypes.STR, description='An adult\'s id; default "me".')],
        responses=DayListSerializer,
        tags=["tasks"],
    )
    def get(self, request, family_id):
        """An adult's own tasks on a day, each marked done or not (submission.status = approved)."""
        membership = get_membership(request.user, family_id)
        user_id = _user_param(request, membership)
        day = _day_param(request, membership.family)
        items = services.tasks_on(Task.objects.filter(family=membership.family, assignee_id=user_id), day)
        return Response(DayListSerializer({"date": day, "tasks": [{"task": t, "submission": s} for t, s in items]}).data)


class TaskDoneView(APIView):
    def _own_task(self, request, task_id) -> Task:
        task = _get_task(request.user, task_id)
        if task.assignee_id != request.user.pk:
            raise ApiError("not_your_task", "Only the adult the task is for can mark it.", status.HTTP_403_FORBIDDEN)
        return task

    @extend_schema(request=DoneSerializer, responses=SubmissionBriefSerializer, tags=["tasks"])
    def post(self, request, task_id):
        """Mark your own task done for a day of this week. Marking twice changes nothing."""
        task = self._own_task(request, task_id)
        serializer = DoneSerializer(data=request.data)
        serializer.is_valid(raise_exception=True)
        return Response(SubmissionBriefSerializer(services.mark_done(task, request.user, **serializer.validated_data)).data)

    @extend_schema(parameters=[OpenApiParameter("date", OpenApiTypes.DATE, required=True)], responses={204: None}, tags=["tasks"])
    def delete(self, request, task_id):
        """Undo a mark."""
        task = self._own_task(request, task_id)
        services.unmark_done(task, _day_param(request, task.family))
        return Response(status=status.HTTP_204_NO_CONTENT)


class FamilyWeekView(APIView):
    @extend_schema(
        parameters=[OpenApiParameter("date", OpenApiTypes.DATE, description="Any day of the week; default today.")],
        responses=WeekSerializer,
        tags=["tasks"],
    )
    def get(self, request, family_id):
        """The weekly goal: how many tasks each adult and each child did this week (Monday to Sunday)."""
        membership = get_membership(request.user, family_id)
        family = membership.family
        monday = services.week_start(_day_param(request, family))
        tasks = list(Task.objects.filter(family=family, is_active=True))
        adults = []
        for member in Membership.objects.filter(family=family).select_related("user").order_by("created_at"):
            due, done = services.week_summary([t for t in tasks if t.assignee_id == member.user_id], monday)
            adults.append({"user_id": member.user_id, "full_name": member.user.full_name, "due": due, "done": done})
        children = []
        for child in family.children.all():
            due, done = services.week_summary([t for t in tasks if t.child_id == child.pk], monday)
            earned = TaskSubmission.objects.filter(
                task__child=child,
                status=TaskSubmission.Status.APPROVED,
                for_date__range=(monday, monday + timedelta(days=6)),
            ).aggregate(total=Sum("points_awarded"))["total"]
            children.append({"child_id": child.pk, "name": child.name, "due": due, "done": done, "points_earned": earned or 0})
        return Response(WeekSerializer({"week_start": monday, "adults": adults, "children": children}).data)


# --- Child app ------------------------------------------------------------------------------


class DeviceView(APIView):
    authentication_classes = [DeviceAuthentication]
    permission_classes = [IsApprovedDevice]


class DeviceDayView(DeviceView):
    @extend_schema(parameters=[DATE_PARAM], responses=DayListSerializer, tags=["device"])
    def get(self, request):
        """Today's tasks for this phone's child, each with its hand-in status."""
        child = request.auth.child
        return Response(DayListSerializer(_day_body(child, _day_param(request, child.family))).data)


class DevicePhotoView(DeviceView):
    parser_classes = [MultiPartParser]

    @extend_schema(request={"multipart/form-data": PhotoUploadSerializer}, responses={201: PhotoKeySerializer}, tags=["device"])
    def post(self, request):
        """Upload a task photo first; then hand the task in with the returned photo_key."""
        serializer = PhotoUploadSerializer(data=request.data)
        serializer.is_valid(raise_exception=True)
        key = photos.save_photo(request.auth.child_id, serializer.validated_data["photo"])
        return Response({"photo_key": key}, status=status.HTTP_201_CREATED)


class DeviceSubmitView(DeviceView):
    @extend_schema(
        request=SubmitSerializer, responses={201: SubmissionBriefSerializer, 200: SubmissionBriefSerializer}, tags=["device"]
    )
    def post(self, request, task_id):
        """Hand in a task. 201 = new, 200 = already handed in (safe to retry). A rejected task may be sent again."""
        serializer = SubmitSerializer(data=request.data)
        serializer.is_valid(raise_exception=True)
        submission, created = services.submit(request.auth, task_id, **serializer.validated_data)
        code = status.HTTP_201_CREATED if created else status.HTTP_200_OK
        return Response(SubmissionBriefSerializer(submission).data, status=code)
