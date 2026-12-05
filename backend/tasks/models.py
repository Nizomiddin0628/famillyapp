from django.conf import settings
from django.db import models
from django.db.models import Q

from common.models import BaseModel


class Category(models.TextChoices):
    HOME = "home", "Home"
    STUDY = "study", "Study"
    SPORT = "sport", "Sport"
    HYGIENE = "hygiene", "Hygiene"
    FAMILY = "family", "Family time"


class Exercise(models.TextChoices):
    """What the phone can count (health app). The plank, the wall sit and standing on one leg are
    held, so they are counted in seconds (TIMED)."""

    PUSHUP = "pushup", "Push-ups"
    SQUAT = "squat", "Squats"
    JUMPING_JACK = "jumping_jack", "Jumping jacks"
    PULLUP = "pullup", "Pull-ups"
    PLANK = "plank", "Plank (seconds)"
    # 0.9.1 (app 0.11)
    LUNGE = "lunge", "Lunges"
    HIGH_KNEES = "high_knees", "High knees"
    SITUP = "situp", "Sit-ups"
    GLUTE_BRIDGE = "glute_bridge", "Glute bridges"
    TOE_TOUCH = "toe_touch", "Toe touches"
    WALL_SIT = "wall_sit", "Wall sit (seconds)"
    JUMP_ROPE = "jump_rope", "Rope jumps"
    ONE_LEG = "one_leg", "Standing on one leg (seconds)"


TIMED = {Exercise.PLANK, Exercise.WALL_SIT, Exercise.ONE_LEG}


class Audience(models.TextChoices):
    CHILD = "child", "Child"
    PARENT = "parent", "Parent"


class TaskTemplate(BaseModel):
    """A ready-made task the parent can assign in a couple of taps."""

    audience = models.CharField(max_length=6, choices=Audience.choices, default=Audience.CHILD)
    category = models.CharField(max_length=10, choices=Category.choices)
    title_uz = models.CharField(max_length=120)
    title_ru = models.CharField(max_length=120, blank=True)
    title_en = models.CharField(max_length=120, blank=True)
    points = models.PositiveSmallIntegerField(default=10)
    bonus_minutes = models.PositiveSmallIntegerField(default=15)
    requires_photo = models.BooleanField(default=True)
    sort_order = models.PositiveSmallIntegerField(default=0)
    is_active = models.BooleanField(default=True)

    class Meta:
        ordering = ["audience", "sort_order", "title_uz"]

    def __str__(self):
        return self.title_uz


class Task(BaseModel):
    """A task given to a child (proved with a photo) or taken by an adult (self-reported)."""

    class Repeat(models.TextChoices):
        ONCE = "once", "Once"
        DAILY = "daily", "Every day"
        WEEKDAYS = "weekdays", "Monday to Friday"
        WEEKLY = "weekly", "Once a week"

    family = models.ForeignKey("families.Family", on_delete=models.CASCADE, related_name="tasks")
    child = models.ForeignKey("families.Child", on_delete=models.CASCADE, null=True, blank=True, related_name="tasks")
    assignee = models.ForeignKey(
        settings.AUTH_USER_MODEL, on_delete=models.CASCADE, null=True, blank=True, related_name="own_tasks"
    )
    template = models.ForeignKey(TaskTemplate, on_delete=models.SET_NULL, null=True, blank=True, related_name="+")
    title = models.CharField(max_length=120)
    category = models.CharField(max_length=10, choices=Category.choices, default=Category.HOME)
    points = models.PositiveSmallIntegerField(default=10)
    bonus_minutes = models.PositiveSmallIntegerField(default=15)
    requires_photo = models.BooleanField(default=True)
    repeat = models.CharField(max_length=8, choices=Repeat.choices, default=Repeat.ONCE)
    start_date = models.DateField()
    end_date = models.DateField(null=True, blank=True)
    due_time = models.TimeField(null=True, blank=True)
    # An exercise task is handed in by the phone itself once it has counted the target
    # (POST device/workouts/ with the task): no photo, and no "done" button.
    exercise = models.CharField(max_length=12, choices=Exercise.choices, blank=True, default="")
    exercise_target = models.PositiveSmallIntegerField(default=0, help_text="Times, or seconds for the plank.")
    created_by = models.ForeignKey(settings.AUTH_USER_MODEL, on_delete=models.PROTECT, related_name="+")
    is_active = models.BooleanField(default=True)

    class Meta:
        constraints = [
            models.CheckConstraint(
                condition=Q(child__isnull=False, assignee__isnull=True) | Q(child__isnull=True, assignee__isnull=False),
                name="task_for_child_or_adult",
            )
        ]
        indexes = [models.Index(fields=["child", "is_active"]), models.Index(fields=["assignee", "is_active"])]

    def __str__(self):
        return self.title


class TaskSubmission(BaseModel):
    """One day's completion of a task, waiting for or carrying the parent's decision."""

    class Status(models.TextChoices):
        PENDING = "pending", "Waiting for review"
        APPROVED = "approved", "Approved"
        REJECTED = "rejected", "Rejected"

    task = models.ForeignKey(Task, on_delete=models.CASCADE, related_name="submissions")
    for_date = models.DateField()
    status = models.CharField(max_length=8, choices=Status.choices, default=Status.PENDING)
    photo_key = models.CharField(max_length=255, blank=True, help_text="Object key in storage. Deleted after 7 days.")
    submitted_at = models.DateTimeField()
    reviewed_by = models.ForeignKey(settings.AUTH_USER_MODEL, on_delete=models.SET_NULL, null=True, blank=True, related_name="+")
    reviewed_at = models.DateTimeField(null=True, blank=True)
    review_note = models.CharField(max_length=200, blank=True)
    points_awarded = models.PositiveSmallIntegerField(default=0)
    bonus_minutes_awarded = models.PositiveSmallIntegerField(default=0)
    bonus_date = models.DateField(
        null=True, blank=True, help_text="The family's day whose screen time the bonus extended (the day of approval)."
    )

    class Meta:
        constraints = [models.UniqueConstraint(fields=["task", "for_date"], name="one_submission_per_day")]
        indexes = [
            models.Index(fields=["status", "for_date"]),
            # Only rows that still have a photo, so the hourly photo cleanup stays fast at any size.
            models.Index(fields=["submitted_at"], condition=~Q(photo_key=""), name="submission_photo_age"),
        ]

    def __str__(self):
        return f"{self.task} on {self.for_date} ({self.status})"
