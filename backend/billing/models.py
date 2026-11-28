from django.conf import settings
from django.db import models
from django.db.models import Q
from django.utils import timezone

from common.models import BaseModel

UNLIMITED_HELP = "Empty = no plan limit (the safety cap in settings still applies)."


class Plan(models.Model):
    """What a family may use. Limits are edited in the admin and take effect within seconds.

    The apps look at `code`, so keep the codes "free" and "premium" stable; names and limits may change.
    """

    code = models.SlugField(max_length=30, unique=True)
    name = models.CharField(max_length=60)
    rank = models.PositiveSmallIntegerField(
        default=0, help_text="When a family has several active subscriptions, the highest rank wins."
    )
    is_default = models.BooleanField(
        default=False, help_text="Families without an active subscription get this plan. Exactly one plan has it."
    )
    price_month_uzs = models.PositiveIntegerField(null=True, blank=True)
    price_year_uzs = models.PositiveIntegerField(null=True, blank=True)

    # Limits
    max_children = models.PositiveSmallIntegerField(null=True, blank=True, help_text=UNLIMITED_HELP)
    max_adults = models.PositiveSmallIntegerField(null=True, blank=True, help_text=UNLIMITED_HELP)
    max_devices_per_child = models.PositiveSmallIntegerField(null=True, blank=True, help_text=UNLIMITED_HELP)
    location_history_days = models.PositiveSmallIntegerField(default=0, help_text="0 = current location only.")

    # Features
    per_app_limits = models.BooleanField(default=False, help_text="A separate time limit for each app.")
    youtube_whitelist = models.BooleanField(default=False, help_text="Only parent-approved YouTube channels.")
    geofences = models.BooleanField(default=False, help_text="Alerts when the child leaves or reaches a place.")
    ai_photo_check = models.BooleanField(default=False, help_text="Task photos checked automatically.")
    all_parent_lessons = models.BooleanField(default=False, help_text="Every parent lesson, not only the free ones.")

    updated_at = models.DateTimeField(auto_now=True)

    class Meta:
        ordering = ["rank"]
        constraints = [models.UniqueConstraint(fields=["is_default"], condition=Q(is_default=True), name="one_default_plan")]

    def __str__(self):
        return self.name


class Subscription(BaseModel):
    """A plan given to a family for a period. Rows are never edited away, so the history stays.

    Today staff create them in the admin. Payme and Click will create them the same way (source,
    external_id) once the bank integration is done.
    """

    class Status(models.TextChoices):
        ACTIVE = "active", "Active"
        CANCELED = "canceled", "Canceled"

    class Source(models.TextChoices):
        ADMIN = "admin", "Given by staff"
        PROMO = "promo", "Promo code"
        TRIAL = "trial", "Trial"
        PAYME = "payme", "Payme"
        CLICK = "click", "Click"

    family = models.ForeignKey("families.Family", on_delete=models.CASCADE, related_name="subscriptions")
    plan = models.ForeignKey(Plan, on_delete=models.PROTECT, related_name="subscriptions")
    status = models.CharField(max_length=8, choices=Status.choices, default=Status.ACTIVE)
    starts_at = models.DateTimeField(default=timezone.now)
    ends_at = models.DateTimeField(null=True, blank=True, help_text="Empty = no end date.")
    source = models.CharField(max_length=8, choices=Source.choices, default=Source.ADMIN)
    external_id = models.CharField(max_length=100, blank=True, help_text="Payment id from the bank, when paid.")
    note = models.CharField(max_length=200, blank=True)
    created_by = models.ForeignKey(
        settings.AUTH_USER_MODEL, on_delete=models.SET_NULL, null=True, blank=True, related_name="+"
    )
    canceled_at = models.DateTimeField(null=True, blank=True)

    class Meta:
        indexes = [models.Index(fields=["family", "status", "ends_at"], name="subscription_family_live")]
        constraints = [
            models.CheckConstraint(
                condition=Q(ends_at__isnull=True) | Q(ends_at__gt=models.F("starts_at")),
                name="subscription_ends_after_start",
            )
        ]

    def __str__(self):
        until = f" until {self.ends_at:%Y-%m-%d}" if self.ends_at else ""
        return f"{self.plan} for {self.family}{until}"

    def is_live(self, now=None) -> bool:
        now = now or timezone.now()
        return (
            self.status == self.Status.ACTIVE
            and self.starts_at <= now
            and (self.ends_at is None or self.ends_at > now)
        )
