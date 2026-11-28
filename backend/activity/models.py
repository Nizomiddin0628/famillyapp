from django.db import models

from common.models import BaseModel


class InstalledApp(BaseModel):
    """An app found on the child's phone, so the parent can pick it in the rules screen."""

    device = models.ForeignKey("families.Device", on_delete=models.CASCADE, related_name="installed_apps")
    package_name = models.CharField(max_length=200)
    label = models.CharField(max_length=80)
    is_removed = models.BooleanField(default=False)

    class Meta:
        constraints = [models.UniqueConstraint(fields=["device", "package_name"], name="one_row_per_installed_app")]

    def __str__(self):
        return self.label


class AppUsage(BaseModel):
    """Seconds an app was in front during one hour of one day, as counted by the child's phone."""

    device = models.ForeignKey("families.Device", on_delete=models.CASCADE, related_name="usage")
    child = models.ForeignKey("families.Child", on_delete=models.CASCADE, related_name="usage")
    package_name = models.CharField(max_length=200)
    date = models.DateField()
    hour = models.PositiveSmallIntegerField()
    seconds = models.PositiveIntegerField()

    class Meta:
        verbose_name_plural = "app usage"
        constraints = [
            models.UniqueConstraint(fields=["device", "package_name", "date", "hour"], name="one_usage_row_per_hour"),
            models.CheckConstraint(condition=models.Q(hour__lte=23), name="usage_hour_0_23"),
        ]
        indexes = [models.Index(fields=["child", "date"])]

    def __str__(self):
        return f"{self.package_name} {self.date} {self.hour:02d}:00 = {self.seconds}s"


class LocationPoint(BaseModel):
    """Where the child's phone was. Rows older than 30 days are deleted."""

    device = models.ForeignKey("families.Device", on_delete=models.CASCADE, related_name="locations")
    child = models.ForeignKey("families.Child", on_delete=models.CASCADE, related_name="locations")
    latitude = models.DecimalField(max_digits=9, decimal_places=6)
    longitude = models.DecimalField(max_digits=9, decimal_places=6)
    accuracy_m = models.PositiveIntegerField(null=True, blank=True)
    battery_percent = models.PositiveSmallIntegerField(null=True, blank=True)
    is_sos = models.BooleanField(default=False)
    recorded_at = models.DateTimeField()

    class Meta:
        indexes = [models.Index(fields=["child", "-recorded_at"])]

    def __str__(self):
        return f"{self.child} @ {self.recorded_at:%Y-%m-%d %H:%M}"
