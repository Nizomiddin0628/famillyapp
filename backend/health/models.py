"""Sog'lom hayot: steps, runs and exercises of every member of the family.

A child's records come from the child's phone (device token), an adult's from the adult's own
phone (sign-in). Each record belongs to exactly one of the two.
"""

from django.conf import settings
from django.db import models
from django.db.models import Q

from common.models import BaseModel
from tasks.models import TIMED, Exercise


class Kind(models.TextChoices):
    RUN = "run", "Run"
    WALK = "walk", "Walk"  # 0.9.1: a walk with GPS and its route, as a run
    PUSHUP = Exercise.PUSHUP.value, Exercise.PUSHUP.label
    SQUAT = Exercise.SQUAT.value, Exercise.SQUAT.label
    JUMPING_JACK = Exercise.JUMPING_JACK.value, Exercise.JUMPING_JACK.label
    PULLUP = Exercise.PULLUP.value, Exercise.PULLUP.label
    PLANK = Exercise.PLANK.value, Exercise.PLANK.label
    LUNGE = Exercise.LUNGE.value, Exercise.LUNGE.label
    HIGH_KNEES = Exercise.HIGH_KNEES.value, Exercise.HIGH_KNEES.label
    SITUP = Exercise.SITUP.value, Exercise.SITUP.label
    GLUTE_BRIDGE = Exercise.GLUTE_BRIDGE.value, Exercise.GLUTE_BRIDGE.label
    TOE_TOUCH = Exercise.TOE_TOUCH.value, Exercise.TOE_TOUCH.label
    WALL_SIT = Exercise.WALL_SIT.value, Exercise.WALL_SIT.label
    JUMP_ROPE = Exercise.JUMP_ROPE.value, Exercise.JUMP_ROPE.label
    ONE_LEG = Exercise.ONE_LEG.value, Exercise.ONE_LEG.label


# A walk or a run: distance by GPS, a route on the map.
MOVES = {Kind.RUN, Kind.WALK}


class Method(models.TextChoices):
    SENSOR = "sensor", "Phone sensor"
    CAMERA = "camera", "Camera (AI)"
    GPS = "gps", "GPS"
    MANUAL = "manual", "Typed in"


ONE_OWNER = Q(child__isnull=False, user__isnull=True) | Q(child__isnull=True, user__isnull=False)


class DailySteps(BaseModel):
    """One person's steps on one day: the phone's step counter, sent as the day's total."""

    child = models.ForeignKey("families.Child", on_delete=models.CASCADE, null=True, blank=True, related_name="daily_steps")
    user = models.ForeignKey(settings.AUTH_USER_MODEL, on_delete=models.CASCADE, null=True, blank=True, related_name="daily_steps")
    date = models.DateField()
    steps = models.PositiveIntegerField(default=0)

    class Meta:
        verbose_name_plural = "daily steps"
        constraints = [
            models.CheckConstraint(condition=ONE_OWNER, name="steps_for_child_or_adult"),
            models.UniqueConstraint(fields=["child", "date"], condition=Q(child__isnull=False), name="steps_once_per_child_day"),
            models.UniqueConstraint(fields=["user", "date"], condition=Q(user__isnull=False), name="steps_once_per_adult_day"),
        ]

    def __str__(self):
        return f"{self.child or self.user} {self.date}: {self.steps}"


class Workout(BaseModel):
    """A walk, a run or one set of an exercise, as the phone counted it."""

    child = models.ForeignKey("families.Child", on_delete=models.CASCADE, null=True, blank=True, related_name="workouts")
    user = models.ForeignKey(settings.AUTH_USER_MODEL, on_delete=models.CASCADE, null=True, blank=True, related_name="workouts")
    client_id = models.UUIDField(help_text="Made by the phone, so a retry after a lost answer saves nothing twice.")
    kind = models.CharField(max_length=12, choices=Kind.choices)
    method = models.CharField(max_length=6, choices=Method.choices, default=Method.SENSOR)
    date = models.DateField(help_text="The day it was done, on the phone.")
    started_at = models.DateTimeField()
    count = models.PositiveIntegerField(default=0, help_text="Times (exercises).")
    seconds = models.PositiveIntegerField(default=0, help_text="How long; for the plank, the hold.")
    distance_m = models.PositiveIntegerField(default=0, help_text="Walks and runs.")
    steps = models.PositiveIntegerField(default=0, help_text="Steps taken during a walk or run.")
    route = models.JSONField(
        default=list, blank=True,
        help_text="Walks and runs: [[latitude, longitude, seconds from the start], ...] as the phone's GPS gave them.",
    )
    kcal = models.PositiveIntegerField(default=0, help_text="Estimated when saved, from the weight of that day.")
    task = models.ForeignKey("tasks.Task", on_delete=models.SET_NULL, null=True, blank=True, related_name="workouts")
    submission = models.ForeignKey(
        "tasks.TaskSubmission", on_delete=models.SET_NULL, null=True, blank=True, related_name="workouts",
        help_text="The hand-in this workout made for an exercise task.",
    )

    class Meta:
        constraints = [
            models.CheckConstraint(condition=ONE_OWNER, name="workout_for_child_or_adult"),
            models.UniqueConstraint(fields=["child", "client_id"], condition=Q(child__isnull=False), name="workout_once_per_child"),
            models.UniqueConstraint(fields=["user", "client_id"], condition=Q(user__isnull=False), name="workout_once_per_adult"),
        ]
        indexes = [models.Index(fields=["child", "date"]), models.Index(fields=["user", "date"])]

    def __str__(self):
        return f"{self.kind} {self.count or self.distance_m} ({self.child or self.user}, {self.date})"

    @property
    def achieved(self) -> int:
        """What counts against an exercise task's target: times, or seconds for a held move."""
        return self.seconds if self.kind in TIMED else self.count
