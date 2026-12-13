from django.conf import settings
from django.db import models

from common.models import BaseModel


class Reward(BaseModel):
    """Something the parent promises once the child has collected enough points."""

    class Status(models.TextChoices):
        ACTIVE = "active", "Collecting points"
        REACHED = "reached", "Points collected"
        GIVEN = "given", "Given to the child"

    child = models.ForeignKey("families.Child", on_delete=models.CASCADE, related_name="rewards")
    title = models.CharField(max_length=80)
    cost_points = models.PositiveIntegerField()
    status = models.CharField(max_length=8, choices=Status.choices, default=Status.ACTIVE)
    created_by = models.ForeignKey(settings.AUTH_USER_MODEL, on_delete=models.PROTECT, related_name="+")
    reached_at = models.DateTimeField(null=True, blank=True)
    given_at = models.DateTimeField(null=True, blank=True)

    def __str__(self):
        return f"{self.title} ({self.cost_points})"


class PointEntry(BaseModel):
    """Ledger of points. A child's balance is the sum of the amounts, so it can always be re-checked."""

    class Reason(models.TextChoices):
        TASK = "task", "Task approved"
        REWARD = "reward", "Spent on a reward"
        ADJUSTMENT = "adjustment", "Changed by a parent"
        GAME = "game", "Brain game round"
        WORDS = "words", "Word practice"
        LESSON = "lesson", "Language lesson"

    child = models.ForeignKey("families.Child", on_delete=models.CASCADE, related_name="point_entries")
    amount = models.IntegerField(help_text="Positive when earned, negative when spent.")
    reason = models.CharField(max_length=10, choices=Reason.choices)
    submission = models.OneToOneField(
        "tasks.TaskSubmission", on_delete=models.SET_NULL, null=True, blank=True, related_name="point_entry"
    )
    reward = models.ForeignKey(Reward, on_delete=models.SET_NULL, null=True, blank=True, related_name="point_entries")
    note = models.CharField(max_length=120, blank=True, help_text="For a game round: the game's code (count, memory...). For word practice: the word. For a lesson: its key.")

    class Meta:
        verbose_name_plural = "point entries"
        indexes = [models.Index(fields=["child", "created_at"])]

    def __str__(self):
        return f"{self.amount:+d} for {self.child}"
