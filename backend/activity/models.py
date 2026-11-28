from django.db import models

from common.models import BaseModel


class DeviceDailyUsage(BaseModel):
    """Screen time of one phone on one day: the total and the seconds per app, in a single row.

    One row per phone per day (instead of one per app per hour) keeps this table about 100 times
    smaller: a million phones give a million rows a day. Rows older than USAGE_RETENTION_DAYS are deleted.
    """

    device = models.ForeignKey("families.Device", on_delete=models.CASCADE, related_name="daily_usage")
    child = models.ForeignKey("families.Child", on_delete=models.CASCADE, related_name="daily_usage")
    date = models.DateField()
    total_seconds = models.PositiveIntegerField(default=0)
    apps = models.JSONField(default=dict, blank=True, help_text='{"com.google.android.youtube": 2100, ...}')

    class Meta:
        verbose_name_plural = "daily usage"
        constraints = [models.UniqueConstraint(fields=["device", "date"], name="one_usage_row_per_device_day")]
        indexes = [models.Index(fields=["child", "date"], name="usage_child_date")]

    def __str__(self):
        return f"{self.device} {self.date}: {self.total_seconds}s"


class LocationPoint(BaseModel):
    """Where the child's phone was. Rows older than LOCATION_RETENTION_DAYS are deleted."""

    device = models.ForeignKey("families.Device", on_delete=models.CASCADE, related_name="locations")
    child = models.ForeignKey("families.Child", on_delete=models.CASCADE, related_name="locations")
    latitude = models.DecimalField(max_digits=9, decimal_places=6)
    longitude = models.DecimalField(max_digits=9, decimal_places=6)
    accuracy_m = models.PositiveIntegerField(null=True, blank=True)
    battery_percent = models.PositiveSmallIntegerField(null=True, blank=True)
    is_sos = models.BooleanField(default=False)
    recorded_at = models.DateTimeField()

    class Meta:
        indexes = [
            models.Index(fields=["child", "-recorded_at"], name="location_child_recent"),
            models.Index(fields=["recorded_at"], name="location_recorded"),  # for the cleanup job
        ]

    def __str__(self):
        return f"{self.child} @ {self.recorded_at:%Y-%m-%d %H:%M}"
