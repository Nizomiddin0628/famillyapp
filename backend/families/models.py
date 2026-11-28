from django.conf import settings
from django.db import models

from common.models import BaseModel


class Family(BaseModel):
    name = models.CharField(max_length=80)
    timezone = models.CharField(max_length=64, default="Asia/Tashkent")
    created_by = models.ForeignKey(settings.AUTH_USER_MODEL, on_delete=models.PROTECT, related_name="created_families")

    class Meta:
        verbose_name_plural = "families"

    def __str__(self):
        return self.name


class Membership(BaseModel):
    """An adult's place in a family. Parents manage everything; guardians (grandparents) only look."""

    class Role(models.TextChoices):
        PARENT = "parent", "Parent"
        GUARDIAN = "guardian", "Guardian (view only)"

    family = models.ForeignKey(Family, on_delete=models.CASCADE, related_name="memberships")
    user = models.ForeignKey(settings.AUTH_USER_MODEL, on_delete=models.CASCADE, related_name="memberships")
    role = models.CharField(max_length=10, choices=Role.choices, default=Role.PARENT)

    class Meta:
        constraints = [models.UniqueConstraint(fields=["family", "user"], name="one_membership_per_family")]

    def __str__(self):
        return f"{self.user} in {self.family} ({self.role})"


class Child(BaseModel):
    family = models.ForeignKey(Family, on_delete=models.CASCADE, related_name="children")
    name = models.CharField(max_length=60)
    birth_year = models.PositiveSmallIntegerField(null=True, blank=True)
    avatar = models.CharField(max_length=32, default="avatar_1", help_text="Key of a built-in avatar picture.")

    class Meta:
        verbose_name_plural = "children"
        ordering = ["created_at"]

    def __str__(self):
        return self.name


class Device(BaseModel):
    """A child's phone with the companion app installed. It signs requests with its own token."""

    class Platform(models.TextChoices):
        ANDROID = "android", "Android"
        IOS = "ios", "iOS"

    child = models.ForeignKey(Child, on_delete=models.CASCADE, related_name="devices")
    platform = models.CharField(max_length=10, choices=Platform.choices, default=Platform.ANDROID)
    manufacturer = models.CharField(max_length=40, blank=True)
    model = models.CharField(max_length=60, blank=True)
    os_version = models.CharField(max_length=20, blank=True)
    app_version = models.CharField(max_length=20, blank=True)
    fcm_token = models.CharField(max_length=255, blank=True)
    token_hash = models.CharField(max_length=64, unique=True)
    is_active = models.BooleanField(default=True)
    last_seen_at = models.DateTimeField(null=True, blank=True)

    def __str__(self):
        return f"{self.manufacturer} {self.model}".strip() or str(self.id)


class PairingCode(BaseModel):
    """One-time 6-digit code a parent shows so the child's phone can join the family."""

    child = models.ForeignKey(Child, on_delete=models.CASCADE, related_name="pairing_codes")
    code = models.CharField(max_length=6, db_index=True)
    created_by = models.ForeignKey(settings.AUTH_USER_MODEL, on_delete=models.CASCADE, related_name="+")
    expires_at = models.DateTimeField()
    used_at = models.DateTimeField(null=True, blank=True)
    device = models.OneToOneField(Device, on_delete=models.SET_NULL, null=True, blank=True, related_name="pairing_code")

    def __str__(self):
        return f"{self.code} for {self.child}"
