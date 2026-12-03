from django.urls import reverse
from drf_spectacular.utils import extend_schema_field
from rest_framework import serializers

from .models import Task, TaskSubmission, TaskTemplate


class TaskTemplateSerializer(serializers.ModelSerializer):
    class Meta:
        model = TaskTemplate
        fields = [
            "id",
            "audience",
            "category",
            "title_uz",
            "title_ru",
            "title_en",
            "points",
            "bonus_minutes",
            "requires_photo",
        ]


class TaskSerializer(serializers.ModelSerializer):
    """A task as the parent sees and edits it. Either child (a child's task) or assignee (an adult's own) is set."""

    child = serializers.UUIDField(source="child_id", read_only=True, allow_null=True)
    assignee = serializers.UUIDField(source="assignee_id", read_only=True, allow_null=True)

    class Meta:
        model = Task
        fields = [
            "id",
            "child",
            "assignee",
            "template",
            "title",
            "category",
            "points",
            "bonus_minutes",
            "requires_photo",
            "repeat",
            "start_date",
            "end_date",
            "due_time",
            "exercise",
            "exercise_target",
            "is_active",
            "created_at",
        ]
        read_only_fields = ["id", "template", "is_active", "created_at"]
        extra_kwargs = {
            "points": {"max_value": 1000},
            "bonus_minutes": {"max_value": 240},
            "title": {"required": False},
            "start_date": {"required": False, "help_text": "Default: today in the family's time zone."},
            "exercise": {"help_text": "Set for an exercise the phone counts; then exercise_target is needed and no photo."},
            "exercise_target": {"max_value": 1000},
        }


class TaskCreateSerializer(TaskSerializer):
    """For a child: send child. For an adult's own task (parents develop too): send assignee instead.

    Choose a template (its title, points and photo rule are copied) or fill the fields yourself.
    Fields sent together with a template override the template's values. Adult tasks carry no
    points or photo: the adult marks them done.
    """

    child = serializers.UUIDField(write_only=True, required=False)
    assignee = serializers.UUIDField(write_only=True, required=False, help_text="An adult of the family.")
    template = serializers.PrimaryKeyRelatedField(
        queryset=TaskTemplate.objects.filter(is_active=True), required=False, allow_null=True
    )

    class Meta(TaskSerializer.Meta):
        read_only_fields = ["id", "is_active", "created_at"]

    def validate(self, data):
        if ("child" in data) == ("assignee" in data):
            raise serializers.ValidationError("Send either child or assignee.", code="child_or_assignee")
        template = data.get("template")
        wanted = "child" if "child" in data else "parent"
        if template is not None and template.audience != wanted:
            raise serializers.ValidationError({"template": "This template is for the other kind of task."})
        return data


class TaskUpdateSerializer(TaskSerializer):
    class Meta(TaskSerializer.Meta):
        extra_kwargs = {**TaskSerializer.Meta.extra_kwargs, "title": {"required": False, "allow_blank": False}}


class SubmissionBriefSerializer(serializers.ModelSerializer):
    """The hand-in of one day, as shown inside a day's task list."""

    has_photo = serializers.SerializerMethodField()

    class Meta:
        model = TaskSubmission
        fields = [
            "id",
            "status",
            "has_photo",
            "submitted_at",
            "reviewed_at",
            "review_note",
            "points_awarded",
            "bonus_minutes_awarded",
        ]

    def get_has_photo(self, submission) -> bool:
        return bool(submission.photo_key)


class DayTaskSerializer(serializers.Serializer):
    """One task on one day, with that day's hand-in (null = not handed in yet)."""

    id = serializers.UUIDField(source="task.id")
    title = serializers.CharField(source="task.title")
    category = serializers.CharField(source="task.category")
    points = serializers.IntegerField(source="task.points")
    bonus_minutes = serializers.IntegerField(source="task.bonus_minutes")
    requires_photo = serializers.BooleanField(source="task.requires_photo")
    repeat = serializers.CharField(source="task.repeat")
    due_time = serializers.TimeField(source="task.due_time", allow_null=True)
    exercise = serializers.CharField(source="task.exercise", help_text='"" = an ordinary task.')
    exercise_target = serializers.IntegerField(source="task.exercise_target")
    submission = SubmissionBriefSerializer(allow_null=True)


class DayListSerializer(serializers.Serializer):
    date = serializers.DateField()
    tasks = DayTaskSerializer(many=True)


class WorkoutBriefSerializer(serializers.Serializer):
    """An exercise as the phone counted it (health.Workout), shown with the hand-in it made."""

    kind = serializers.CharField()
    count = serializers.IntegerField()
    seconds = serializers.IntegerField()
    method = serializers.CharField(help_text="sensor, camera or manual.")
    started_at = serializers.DateTimeField()


class SubmissionSerializer(serializers.ModelSerializer):
    """A hand-in as the parent reviews it."""

    task = serializers.UUIDField(source="task_id", read_only=True)
    task_title = serializers.CharField(source="task.title", read_only=True)
    child = serializers.UUIDField(source="task.child_id", read_only=True)
    child_name = serializers.CharField(source="task.child.name", read_only=True)
    photo_url = serializers.SerializerMethodField(help_text="null when there is no photo or it was already deleted (7 days).")
    workout = serializers.SerializerMethodField(help_text="What the phone counted for an exercise task; null otherwise.")

    class Meta:
        model = TaskSubmission
        fields = [
            "id",
            "task",
            "task_title",
            "child",
            "child_name",
            "for_date",
            "status",
            "photo_url",
            "submitted_at",
            "reviewed_at",
            "review_note",
            "points_awarded",
            "bonus_minutes_awarded",
            "workout",
        ]

    @extend_schema_field(WorkoutBriefSerializer(allow_null=True))
    def get_workout(self, submission) -> dict | None:
        # The list view prefetches them; newest first, the one that reached the target.
        workouts = sorted(submission.workouts.all(), key=lambda w: w.created_at, reverse=True)
        return WorkoutBriefSerializer(workouts[0]).data if workouts else None

    def get_photo_url(self, submission) -> str | None:
        if not submission.photo_key:
            return None
        return reverse("submission-photo", args=[submission.pk])


class ReviewSerializer(serializers.Serializer):
    note = serializers.CharField(max_length=200, required=False, allow_blank=True, default="")


class SubmitSerializer(serializers.Serializer):
    for_date = serializers.DateField(help_text="The day the task was done, in the family's time zone.")
    photo_key = serializers.CharField(max_length=255, required=False, allow_blank=True, default="")


class PhotoUploadSerializer(serializers.Serializer):
    photo = serializers.FileField(help_text="JPEG, PNG or WebP, at most 1.5 MB (the app sends about 200 KB).")


class PhotoKeySerializer(serializers.Serializer):
    photo_key = serializers.CharField()


class DoneSerializer(serializers.Serializer):
    for_date = serializers.DateField(help_text="The day it was done (this week), in the family's time zone.")


class MemberWeekSerializer(serializers.Serializer):
    user_id = serializers.UUIDField()
    full_name = serializers.CharField()
    due = serializers.IntegerField(help_text="Task-days that fell in the week.")
    done = serializers.IntegerField()


class ChildWeekSerializer(serializers.Serializer):
    child_id = serializers.UUIDField()
    name = serializers.CharField()
    due = serializers.IntegerField()
    done = serializers.IntegerField(help_text="Approved task-days.")
    points_earned = serializers.IntegerField()


class WeekSerializer(serializers.Serializer):
    """The family's week (Monday to Sunday): the weekly goal of every adult and every child."""

    week_start = serializers.DateField()
    adults = MemberWeekSerializer(many=True)
    children = ChildWeekSerializer(many=True)
