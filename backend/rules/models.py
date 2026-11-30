from django.db import models

from common.models import BaseModel


class ScreenRule(BaseModel):
    """Screen-time settings for one child. The child's phone keeps a copy and enforces it offline.

    `version` goes up on every change, so the phone can tell whether its copy is current.
    """

    child = models.OneToOneField("families.Child", on_delete=models.CASCADE, related_name="screen_rule")
    daily_limit_minutes = models.PositiveSmallIntegerField(
        default=120, null=True, blank=True, help_text="Empty = no daily limit (blocked apps still apply)."
    )
    task_bonus_enabled = models.BooleanField(default=True)
    bonus_per_task_minutes = models.PositiveSmallIntegerField(default=15)
    bonus_daily_cap_minutes = models.PositiveSmallIntegerField(default=60)
    locked_until = models.DateTimeField(null=True, blank=True, help_text='Set by the parent\'s "lock now" button.')
    version = models.PositiveIntegerField(default=1)

    def __str__(self):
        limit = "no limit" if self.daily_limit_minutes is None else f"{self.daily_limit_minutes} min/day"
        return f"{self.child}: {limit}"


class AppRule(BaseModel):
    """Per-app exception to the daily limit."""

    class Mode(models.TextChoices):
        BLOCKED = "blocked", "Never allowed"
        ALWAYS_ALLOWED = "always", "Always allowed, not counted"

    child = models.ForeignKey("families.Child", on_delete=models.CASCADE, related_name="app_rules")
    package_name = models.CharField(max_length=200)
    label = models.CharField(max_length=80, blank=True)
    mode = models.CharField(max_length=8, choices=Mode.choices)

    class Meta:
        constraints = [models.UniqueConstraint(fields=["child", "package_name"], name="one_rule_per_app")]

    def __str__(self):
        return f"{self.label or self.package_name}: {self.mode}"
