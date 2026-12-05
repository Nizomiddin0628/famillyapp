import zoneinfo
from datetime import date

from drf_spectacular.utils import extend_schema_field
from rest_framework import serializers

from billing import services as billing
from billing.serializers import FamilyPlanSerializer

from .models import Child, Device, Family, FamilyInvite, Membership


class MemberSerializer(serializers.ModelSerializer):
    user_id = serializers.UUIDField(source="user.id", read_only=True)
    full_name = serializers.CharField(source="user.full_name", read_only=True)
    phone = serializers.CharField(source="user.phone", read_only=True)
    avatar = serializers.IntegerField(source="user.avatar", read_only=True, help_text="Colour of the letter avatar: 0 to 4.")

    class Meta:
        model = Membership
        fields = ["user_id", "full_name", "phone", "role", "avatar"]


class ChildSerializer(serializers.ModelSerializer):
    is_paired = serializers.SerializerMethodField(help_text="True when at least one approved phone is connected.")
    last_seen_at = serializers.SerializerMethodField(help_text="Last contact from any of the child's phones.")

    class Meta:
        model = Child
        fields = [
            "id", "name", "birth_year", "avatar", "points_balance", "is_paired", "last_seen_at", "steps_goal", "run_goal_m",
            "weight_kg", "height_cm",
        ]
        read_only_fields = ["id", "points_balance"]
        extra_kwargs = {
            "steps_goal": {"min_value": 500, "max_value": 50_000, "help_text": "Steps a day (Sog'lom hayot)."},
            "run_goal_m": {"min_value": 100, "max_value": 42_195, "help_text": "Metres to run a day."},
            "weight_kg": {"min_value": 5, "max_value": 200, "help_text": "For the calorie estimates only; null = the usual for the age."},
            "height_cm": {"min_value": 50, "max_value": 230, "help_text": "For the walking distance and calories only; null = the usual for the age."},
        }

    def _active_devices(self, child) -> list[Device]:
        return [d for d in child.devices.all() if d.status == Device.Status.ACTIVE]

    def get_is_paired(self, child) -> bool:
        return bool(self._active_devices(child))

    def get_last_seen_at(self, child) -> str | None:
        seen = [d.last_seen_at for d in self._active_devices(child) if d.last_seen_at]
        return serializers.DateTimeField().to_representation(max(seen)) if seen else None

    def validate_birth_year(self, value):
        if value is not None and not date.today().year - 18 <= value <= date.today().year:
            raise serializers.ValidationError("The child must be under 18.", code="invalid_birth_year")
        return value


class FamilySerializer(serializers.ModelSerializer):
    role = serializers.SerializerMethodField(help_text="The signed-in adult's role in this family.")
    plan = serializers.SerializerMethodField()
    members = MemberSerializer(source="memberships", many=True, read_only=True)
    children = ChildSerializer(many=True, read_only=True)

    class Meta:
        model = Family
        fields = ["id", "name", "timezone", "role", "plan", "members", "children"]
        read_only_fields = ["id"]

    def get_role(self, family) -> str:
        user_id = self.context["request"].user.id
        return next((m.role for m in family.memberships.all() if m.user_id == user_id), "")

    @extend_schema_field(FamilyPlanSerializer)
    def get_plan(self, family) -> dict:
        return FamilyPlanSerializer(billing.current_plan(family.pk)).data

    def validate_timezone(self, value):
        if value not in zoneinfo.available_timezones():
            raise serializers.ValidationError("Unknown time zone.", code="invalid_timezone")
        return value


class PairingCodeSerializer(serializers.Serializer):
    code = serializers.CharField()
    expires_at = serializers.DateTimeField()
    expires_in = serializers.IntegerField(help_text="Seconds until the code stops working.")


class PairRequestSerializer(serializers.Serializer):
    code = serializers.RegexField(r"^\d{6}$")
    platform = serializers.ChoiceField(choices=Device.Platform.choices, default=Device.Platform.ANDROID)
    manufacturer = serializers.CharField(max_length=40, required=False, allow_blank=True, default="")
    model = serializers.CharField(max_length=60, required=False, allow_blank=True, default="")
    os_version = serializers.CharField(max_length=20, required=False, allow_blank=True, default="")
    app_version = serializers.CharField(max_length=20, required=False, allow_blank=True, default="")


class PairResponseSerializer(serializers.Serializer):
    device_token = serializers.CharField(help_text="Store securely. It is never shown again.")
    status = serializers.ChoiceField(choices=Device.Status.choices, help_text='Always "pending" here.')
    server_time = serializers.DateTimeField()


class DeviceSerializer(serializers.ModelSerializer):
    class Meta:
        model = Device
        fields = ["id", "status", "platform", "manufacturer", "model", "os_version", "app_version", "last_seen_at"]


class ParentDeviceSerializer(serializers.ModelSerializer):
    """A child's phone as the parent sees it, including phones waiting for approval."""

    class Meta:
        model = Device
        fields = [
            "id",
            "status",
            "platform",
            "manufacturer",
            "model",
            "os_version",
            "app_version",
            "created_at",
            "approved_at",
            "last_seen_at",
        ]


class DeviceChildSerializer(serializers.ModelSerializer):
    class Meta:
        model = Child
        fields = ["id", "name", "avatar"]


class DeviceFamilySerializer(serializers.ModelSerializer):
    class Meta:
        model = Family
        fields = ["id", "name", "timezone"]


class DeviceMeSerializer(serializers.Serializer):
    """What the child app knows about itself. Child and family stay hidden until a parent approves."""

    status = serializers.ChoiceField(choices=Device.Status.choices)
    device = DeviceSerializer(allow_null=True)
    child = DeviceChildSerializer(allow_null=True)
    family = DeviceFamilySerializer(allow_null=True)
    server_time = serializers.DateTimeField()


class HeartbeatSerializer(serializers.Serializer):
    fcm_token = serializers.CharField(max_length=255, required=False, allow_blank=True)
    app_version = serializers.CharField(max_length=20, required=False, allow_blank=True)
    os_version = serializers.CharField(max_length=20, required=False, allow_blank=True)
    battery_percent = serializers.IntegerField(min_value=0, max_value=100, required=False)
    event = serializers.ChoiceField(
        choices=["shutdown"],
        required=False,
        help_text='"shutdown" when the phone is being switched off: no "silent phone" alert follows.',
    )


class HeartbeatResponseSerializer(serializers.Serializer):
    server_time = serializers.DateTimeField()


class FamilyUpdateSerializer(serializers.ModelSerializer):
    class Meta:
        model = Family
        fields = ["name", "timezone"]

    validate_timezone = FamilySerializer.validate_timezone


class InviteCreateSerializer(serializers.Serializer):
    role = serializers.ChoiceField(choices=Membership.Role.choices, default=Membership.Role.PARENT)


class InviteSerializer(serializers.ModelSerializer):
    class Meta:
        model = FamilyInvite
        fields = ["id", "code", "role", "expires_at", "created_at"]


class InviteAcceptSerializer(serializers.Serializer):
    code = serializers.RegexField(r"^[A-Za-z0-9]{8}$")


class InviteAcceptResponseSerializer(serializers.Serializer):
    family = serializers.UUIDField()
    role = serializers.CharField()


class MemberRoleSerializer(serializers.Serializer):
    role = serializers.ChoiceField(choices=Membership.Role.choices)
