from rest_framework import serializers

from .models import User
from .phone import normalize_phone


class PhoneField(serializers.CharField):
    """Accepts any common way of typing a number and returns it in E.164 form."""

    def __init__(self, **kwargs):
        kwargs.setdefault("max_length", 24)
        super().__init__(**kwargs)

    def to_internal_value(self, data):
        value = super().to_internal_value(data)
        try:
            return normalize_phone(value)
        except ValueError as exc:
            raise serializers.ValidationError("Enter a valid phone number.", code="invalid_phone") from exc


class RequestCodeSerializer(serializers.Serializer):
    phone = PhoneField()


class RequestCodeResponseSerializer(serializers.Serializer):
    expires_in = serializers.IntegerField(help_text="Seconds until the code stops working.")
    resend_in = serializers.IntegerField(help_text="Seconds before another code may be requested.")
    debug_code = serializers.CharField(required=False, help_text="Only present when OTP_DEBUG_ECHO is on.")


class VerifyCodeSerializer(serializers.Serializer):
    phone = PhoneField()
    code = serializers.RegexField(r"^\d{4,8}$")
    full_name = serializers.CharField(max_length=120, required=False, allow_blank=True, default="")
    language = serializers.ChoiceField(choices=User.Language.choices, required=False)


class NotificationsSerializer(serializers.Serializer):
    """Which notifications this adult gets. SOS is not here: it always comes."""

    protection = serializers.BooleanField(source="notify_protection", required=False, help_text="Protection off, uninstall attempt.")
    silent = serializers.BooleanField(source="notify_silent", required=False, help_text="A child's phone went silent or came back.")
    tasks = serializers.BooleanField(source="notify_tasks", required=False, help_text="A task was handed in.")
    rewards = serializers.BooleanField(source="notify_rewards", required=False, help_text="A reward was reached.")
    pairing = serializers.BooleanField(source="notify_pairing", required=False, help_text="A new phone waits for approval.")
    members = serializers.BooleanField(source="notify_members", required=False, help_text="An adult joined the family.")
    kinder = serializers.BooleanField(source="notify_kinder", required=False, help_text="Bog'cha va maktab: answers, arrived, picked up.")
    health = serializers.BooleanField(source="notify_health", required=False, help_text="Medicine not taken, a doctor's visit or vaccine soon.")
    quiet_hours = serializers.BooleanField(required=False, help_text="22:00 to 07:00 (family time): only SOS.")


class UserSerializer(serializers.ModelSerializer):
    # source="*": the switches are columns of the user; a PATCH may send any of them.
    notifications = NotificationsSerializer(source="*", required=False)

    class Meta:
        model = User
        # is_staff: the team's own accounts ("Staff status" in the admin). The app shows them its
        # developer's mode; it gives nothing in the API itself.
        fields = ["id", "phone", "full_name", "language", "is_staff", "steps_goal", "avatar", "notifications", "weight_kg", "height_cm"]
        read_only_fields = ["id", "phone", "is_staff"]
        extra_kwargs = {
            "steps_goal": {"min_value": 500, "max_value": 50_000},
            "avatar": {"min_value": 0, "max_value": 4},
            "weight_kg": {"min_value": 20, "max_value": 300, "help_text": "For the calorie estimates only; null = an adult's usual."},
            "height_cm": {"min_value": 100, "max_value": 250, "help_text": "For the walking distance only; null = an adult's usual."},
        }


class RefreshSerializer(serializers.Serializer):
    refresh = serializers.CharField()


class AccessSerializer(serializers.Serializer):
    access = serializers.CharField()
    refresh = serializers.CharField(
        required=False,
        help_text="Only when the refresh token sent is in the second half of its life: keep this one instead of it.",
    )


class SessionSerializer(serializers.Serializer):
    access = serializers.CharField()
    refresh = serializers.CharField()
    is_new = serializers.BooleanField(help_text="True when this sign-in created the account.")
    user = UserSerializer()


class PushTokenSerializer(serializers.Serializer):
    fcm_token = serializers.CharField(max_length=255, allow_blank=True, help_text="Empty = stop notifications here.")


class DeleteAccountSerializer(serializers.Serializer):
    confirm = serializers.BooleanField(help_text="Must be true.")

    def validate_confirm(self, value):
        if not value:
            raise serializers.ValidationError("Confirm the deletion.", code="not_confirmed")
        return value
