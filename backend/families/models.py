from django.conf import settings
from django.db import models
from django.db.models import Q

from common.models import BaseModel


class Family(BaseModel):
    """The unit everything belongs to, and the unit a plan (Free, Premium) is given to."""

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
    # Running total of the points ledger (rewards.PointEntry). Kept here so reading a balance is one
    # row, not a sum over years of entries; it changes only together with a ledger entry.
    points_balance = models.IntegerField(default=0)
    # Sog'lom hayot: the parents set them on the child's page.
    steps_goal = models.PositiveIntegerField(default=6000)
    run_goal_m = models.PositiveIntegerField(default=2000)
    # For the calorie and walking estimates only (Sog'lom hayot); empty = the usual for the age.
    weight_kg = models.PositiveSmallIntegerField(null=True, blank=True)
    height_cm = models.PositiveSmallIntegerField(null=True, blank=True)

    class Meta:
        verbose_name_plural = "children"
        ordering = ["created_at"]

    def __str__(self):
        return self.name


class Device(BaseModel):
    """A child's phone with the companion app. It signs requests with its own token.

    A phone that used a pairing code stays "pending" until a parent approves it in the parent app,
    so a guessed code alone never gives access to a family.
    """

    class Platform(models.TextChoices):
        ANDROID = "android", "Android"
        IOS = "ios", "iOS"

    class Status(models.TextChoices):
        PENDING = "pending", "Waiting for a parent"
        ACTIVE = "active", "Connected"
        REVOKED = "revoked", "Disconnected"

    child = models.ForeignKey(Child, on_delete=models.CASCADE, related_name="devices")
    status = models.CharField(max_length=8, choices=Status.choices, default=Status.PENDING)
    platform = models.CharField(max_length=10, choices=Platform.choices, default=Platform.ANDROID)
    manufacturer = models.CharField(max_length=40, blank=True)
    model = models.CharField(max_length=60, blank=True)
    os_version = models.CharField(max_length=20, blank=True)
    app_version = models.CharField(max_length=20, blank=True)
    fcm_token = models.CharField(max_length=255, blank=True)
    token_hash = models.CharField(max_length=64, unique=True)
    approved_at = models.DateTimeField(null=True, blank=True)
    approved_by = models.ForeignKey(settings.AUTH_USER_MODEL, on_delete=models.SET_NULL, null=True, blank=True, related_name="+")
    revoked_at = models.DateTimeField(null=True, blank=True)
    last_seen_at = models.DateTimeField(null=True, blank=True)
    # The phone sends its app list now and then; one JSON value per phone instead of a row per app.
    installed_apps = models.JSONField(default=list, blank=True, help_text='[{"package": "...", "label": "..."}]')
    installed_apps_updated_at = models.DateTimeField(null=True, blank=True)
    # "Silent phone" watch: when parents were told the phone went quiet, and when the phone said it
    # was switching off (then a quiet phone is expected and nobody is alarmed).
    silent_alerted_at = models.DateTimeField(null=True, blank=True)
    powered_off_at = models.DateTimeField(null=True, blank=True)
    battery_percent = models.PositiveSmallIntegerField(null=True, blank=True)

    class Meta:
        indexes = [
            models.Index(fields=["child", "status"], name="device_child_status"),
            models.Index(fields=["status", "last_seen_at"], name="device_status_seen"),
        ]

    def __str__(self):
        return f"{self.manufacturer} {self.model}".strip() or str(self.id)


class PairingCode(BaseModel):
    """One-time 6-digit code a parent shows so the child's phone can ask to join the family.

    A code is "open" until it is used, replaced or expired. Two open codes never share digits, which
    the database enforces, so a code always points at exactly one child.
    """

    child = models.ForeignKey(Child, on_delete=models.CASCADE, related_name="pairing_codes")
    code = models.CharField(max_length=6)
    created_by = models.ForeignKey(settings.AUTH_USER_MODEL, on_delete=models.CASCADE, related_name="+")
    expires_at = models.DateTimeField()
    closed_at = models.DateTimeField(null=True, blank=True)
    device = models.OneToOneField(Device, on_delete=models.SET_NULL, null=True, blank=True, related_name="pairing_code")

    class Meta:
        constraints = [
            models.UniqueConstraint(fields=["code"], condition=Q(closed_at__isnull=True), name="one_open_code_per_value")
        ]

    def __str__(self):
        return f"{self.code} for {self.child}"


class FamilyInvite(BaseModel):
    """An 8-character code a parent shares (Telegram, SMS) so another adult can join the family.

    It works once, for 7 days, and gives the role the parent chose. The plan's adult limit is
    checked when the code is used.
    """

    family = models.ForeignKey(Family, on_delete=models.CASCADE, related_name="invites")
    code = models.CharField(max_length=8)
    role = models.CharField(max_length=10, choices=Membership.Role.choices, default=Membership.Role.PARENT)
    created_by = models.ForeignKey(settings.AUTH_USER_MODEL, on_delete=models.CASCADE, related_name="+")
    expires_at = models.DateTimeField()
    closed_at = models.DateTimeField(null=True, blank=True)
    used_by = models.ForeignKey(settings.AUTH_USER_MODEL, on_delete=models.SET_NULL, null=True, blank=True, related_name="+")

    class Meta:
        constraints = [
            models.UniqueConstraint(fields=["code"], condition=Q(closed_at__isnull=True), name="one_open_invite_per_code")
        ]

    def __str__(self):
        return f"{self.code} to {self.family} as {self.role}"
