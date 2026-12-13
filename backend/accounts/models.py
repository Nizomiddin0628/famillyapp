from django.contrib.auth.models import AbstractBaseUser, BaseUserManager, PermissionsMixin
from django.db import models
from django.utils import timezone

from common.ids import uuid7

from .phone import normalize_phone


class UserManager(BaseUserManager):
    use_in_migrations = True

    def _create(self, phone, password, **extra):
        user = self.model(phone=normalize_phone(phone), **extra)
        if password:
            user.set_password(password)
        else:
            user.set_unusable_password()
        user.save(using=self._db)
        return user

    def get_by_natural_key(self, phone):
        """Lets staff type the number in any common form on the admin sign-in page."""
        try:
            phone = normalize_phone(phone)
        except ValueError:
            pass
        return super().get_by_natural_key(phone)

    def create_user(self, phone, password=None, **extra):
        extra.setdefault("is_staff", False)
        extra.setdefault("is_superuser", False)
        return self._create(phone, password, **extra)

    def create_superuser(self, phone, password=None, **extra):
        extra["is_staff"] = True
        extra["is_superuser"] = True
        return self._create(phone, password, **extra)


class User(AbstractBaseUser, PermissionsMixin):
    """An adult using the parent app. Signs in with a phone number and an SMS code."""

    class Language(models.TextChoices):
        UZBEK = "uz", "O'zbekcha"
        RUSSIAN = "ru", "Русский"
        ENGLISH = "en", "English"

    id = models.UUIDField(primary_key=True, default=uuid7, editable=False)
    phone = models.CharField(max_length=16, unique=True)
    full_name = models.CharField(max_length=120, blank=True)
    language = models.CharField(max_length=2, choices=Language.choices, default=Language.UZBEK)
    is_active = models.BooleanField(default=True)
    is_staff = models.BooleanField(default=False)
    steps_goal = models.PositiveIntegerField(default=8000, help_text="Steps a day (Sog'lom hayot).")
    # For the calorie and walking estimates only; empty = an adult's usual.
    weight_kg = models.PositiveSmallIntegerField(null=True, blank=True)
    height_cm = models.PositiveSmallIntegerField(null=True, blank=True)
    avatar = models.PositiveSmallIntegerField(default=0, help_text="Colour of the letter avatar in the app: 0 to 4.")
    # Which notifications reach this adult's phones (Profil, Bildirishnomalar). SOS has no switch:
    # it always comes. The alert itself is recorded for the family either way; these only stop the push.
    notify_protection = models.BooleanField(default=True, help_text="Protection switched off, uninstall attempt.")
    notify_silent = models.BooleanField(default=True, help_text="A child's phone went silent or came back.")
    notify_tasks = models.BooleanField(default=True, help_text="A task was handed in.")
    notify_rewards = models.BooleanField(default=True, help_text="A child reached a reward.")
    notify_pairing = models.BooleanField(default=True, help_text="A new phone waits for approval.")
    notify_members = models.BooleanField(default=True, help_text="An adult joined the family.")
    notify_kinder = models.BooleanField(default=True, help_text="Bog'cha va maktab: the teacher's answers, arrived, picked up.")
    notify_health = models.BooleanField(default=True, help_text="Medicine not taken, a doctor's visit or vaccine soon.")
    quiet_hours = models.BooleanField(default=False, help_text="22:00 to 07:00, family time: only SOS comes.")
    date_joined = models.DateTimeField(default=timezone.now)
    updated_at = models.DateTimeField(auto_now=True)

    objects = UserManager()

    USERNAME_FIELD = "phone"
    REQUIRED_FIELDS = []

    def __str__(self):
        return self.full_name or self.phone


class PhoneCode(models.Model):
    """One SMS sign-in code. Only a hash of the code is stored; rows older than a day are deleted."""

    phone = models.CharField(max_length=16)
    code_hash = models.CharField(max_length=64)
    created_at = models.DateTimeField(auto_now_add=True, db_index=True)
    expires_at = models.DateTimeField()
    attempts = models.PositiveSmallIntegerField(default=0)
    consumed_at = models.DateTimeField(null=True, blank=True)

    class Meta:
        indexes = [models.Index(fields=["phone", "-created_at"], name="phonecode_phone_recent")]

    def __str__(self):
        return f"{self.phone} @ {self.created_at:%Y-%m-%d %H:%M}"


class AuthSession(models.Model):
    """One signed-in parent app. Its id travels inside the tokens, so it can be ended on its own.

    Ending a session (logout, lost phone, admin action) stops its refresh token at once; an access
    token already issued keeps working until it expires (ACCESS_TOKEN_MINUTES).
    """

    id = models.UUIDField(primary_key=True, default=uuid7, editable=False)
    user = models.ForeignKey(User, on_delete=models.CASCADE, related_name="auth_sessions")
    created_at = models.DateTimeField(auto_now_add=True)
    last_used_at = models.DateTimeField(default=timezone.now)
    revoked_at = models.DateTimeField(null=True, blank=True)
    user_agent = models.CharField(max_length=200, blank=True)
    fcm_token = models.CharField(max_length=255, blank=True, help_text="Push token of the parent app on this phone.")

    class Meta:
        indexes = [
            models.Index(fields=["user", "revoked_at"], name="authsession_user_open"),
            models.Index(fields=["fcm_token"], name="authsession_push_token"),
        ]

    def __str__(self):
        return f"{self.user} since {self.created_at:%Y-%m-%d}"
