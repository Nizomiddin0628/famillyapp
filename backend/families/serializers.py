import zoneinfo
from datetime import date

from rest_framework import serializers

from .models import Child, Device, Family, Membership


class MemberSerializer(serializers.ModelSerializer):
    user_id = serializers.UUIDField(source="user.id", read_only=True)
    full_name = serializers.CharField(source="user.full_name", read_only=True)
    phone = serializers.CharField(source="user.phone", read_only=True)

    class Meta:
        model = Membership
        fields = ["user_id", "full_name", "phone", "role"]


class ChildSerializer(serializers.ModelSerializer):
    is_paired = serializers.SerializerMethodField(help_text="True when at least one phone is connected.")
    last_seen_at = serializers.SerializerMethodField(help_text="Last contact from any of the child's phones.")

    class Meta:
        model = Child
        fields = ["id", "name", "birth_year", "avatar", "is_paired", "last_seen_at"]
        read_only_fields = ["id"]

    def _devices(self, child) -> list[Device]:
        return [d for d in child.devices.all() if d.is_active]

    def get_is_paired(self, child) -> bool:
        return bool(self._devices(child))

    def get_last_seen_at(self, child) -> str | None:
        seen = [d.last_seen_at for d in self._devices(child) if d.last_seen_at]
        return serializers.DateTimeField().to_representation(max(seen)) if seen else None

    def validate_birth_year(self, value):
        if value is not None and not date.today().year - 18 <= value <= date.today().year:
            raise serializers.ValidationError("The child must be under 18.", code="invalid_birth_year")
        return value


class FamilySerializer(serializers.ModelSerializer):
    role = serializers.SerializerMethodField(help_text="The signed-in adult's role in this family.")
    members = MemberSerializer(source="memberships", many=True, read_only=True)
    children = ChildSerializer(many=True, read_only=True)

    class Meta:
        model = Family
        fields = ["id", "name", "timezone", "role", "members", "children"]
        read_only_fields = ["id"]

    def get_role(self, family) -> str:
        user_id = self.context["request"].user.id
        return next((m.role for m in family.memberships.all() if m.user_id == user_id), "")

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


class DeviceSerializer(serializers.ModelSerializer):
    class Meta:
        model = Device
        fields = ["id", "platform", "manufacturer", "model", "os_version", "app_version", "last_seen_at"]


class DeviceChildSerializer(serializers.ModelSerializer):
    class Meta:
        model = Child
        fields = ["id", "name", "avatar"]


class DeviceFamilySerializer(serializers.ModelSerializer):
    class Meta:
        model = Family
        fields = ["id", "name", "timezone"]


class DeviceContextSerializer(serializers.Serializer):
    """What the child app needs to know about itself."""

    device = DeviceSerializer()
    child = DeviceChildSerializer()
    family = DeviceFamilySerializer()
    server_time = serializers.DateTimeField()


class PairResponseSerializer(DeviceContextSerializer):
    device_token = serializers.CharField(help_text="Store securely. It is never shown again.")


class HeartbeatSerializer(serializers.Serializer):
    fcm_token = serializers.CharField(max_length=255, required=False, allow_blank=True)
    app_version = serializers.CharField(max_length=20, required=False, allow_blank=True)
    os_version = serializers.CharField(max_length=20, required=False, allow_blank=True)


class HeartbeatResponseSerializer(serializers.Serializer):
    server_time = serializers.DateTimeField()
