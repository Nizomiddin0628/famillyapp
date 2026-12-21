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
    web_filter = models.BooleanField(
        default=False, help_text="Browsers are closed; the child opens only the allowed sites, inside Birga."
    )
    # On from the start: the YouTube app shows whatever its account is used to (on a parent's phone
    # in the child part, the parent's own feed, grown-up videos too). The child's videos are the
    # video lessons and the parents' list, inside Birga. The parents can open YouTube again.
    youtube_filter = models.BooleanField(
        default=True, help_text="The YouTube app is closed; the child watches only the allowed videos, inside Birga."
    )
    study_subject = models.CharField(
        max_length=40, blank=True, help_text="Study time: only the apps, sites and videos of this subject open."
    )
    study_until = models.DateTimeField(null=True, blank=True, help_text="Study time ends at this moment. Empty = off.")
    version = models.PositiveIntegerField(default=1)

    def __str__(self):
        limit = "no limit" if self.daily_limit_minutes is None else f"{self.daily_limit_minutes} min/day"
        return f"{self.child}: {limit}"


class AppRule(BaseModel):
    """Per-app exception to the daily limit, and the app's subject for study time."""

    class Mode(models.TextChoices):
        NORMAL = "normal", "Counts toward the daily limit"
        BLOCKED = "blocked", "Never allowed"
        ALWAYS_ALLOWED = "always", "Always allowed, not counted"
        LIMITED = "limited", "Its own daily limit, also counted"

    child = models.ForeignKey("families.Child", on_delete=models.CASCADE, related_name="app_rules")
    package_name = models.CharField(max_length=200)
    label = models.CharField(max_length=80, blank=True)
    mode = models.CharField(max_length=8, choices=Mode.choices)
    daily_minutes = models.PositiveSmallIntegerField(null=True, blank=True, help_text="Limited apps: minutes a day.")
    subject = models.CharField(max_length=40, blank=True, help_text="Opens during study time of this subject.")

    class Meta:
        constraints = [models.UniqueConstraint(fields=["child", "package_name"], name="one_rule_per_app")]

    def __str__(self):
        return f"{self.label or self.package_name}: {self.mode}"


class AllowedItem(BaseModel):
    """A site or a YouTube video, playlist or channel the child may open inside Birga.

    It matters when the parent closes the browsers (web_filter) or the YouTube app (youtube_filter).
    """

    class Kind(models.TextChoices):
        SITE = "site", "Website"
        VIDEO = "video", "YouTube video"
        PLAYLIST = "playlist", "YouTube playlist"
        CHANNEL = "channel", "YouTube channel"

    child = models.ForeignKey("families.Child", on_delete=models.CASCADE, related_name="allowed_items")
    kind = models.CharField(max_length=8, choices=Kind.choices)
    ref = models.CharField(max_length=120, help_text="site: kitob.uz; video: the 11-letter id; playlist: PL...; channel: UC...")
    title = models.CharField(max_length=120, blank=True)
    subject = models.CharField(max_length=40, blank=True)

    class Meta:
        constraints = [models.UniqueConstraint(fields=["child", "kind", "ref"], name="one_allowed_item")]

    def __str__(self):
        return f"{self.kind} {self.ref}"
