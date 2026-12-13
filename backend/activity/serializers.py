from decimal import Decimal

from rest_framework import serializers

MAX_DAY_SECONDS = 86400


class UsageUploadSerializer(serializers.Serializer):
    """The phone's own totals for one day so far. Sending again replaces the earlier numbers."""

    date = serializers.DateField(help_text="The day in the family's time zone.")
    total_seconds = serializers.IntegerField(min_value=0, max_value=MAX_DAY_SECONDS)
    apps = serializers.DictField(
        child=serializers.IntegerField(min_value=0, max_value=MAX_DAY_SECONDS),
        help_text='Seconds per app: {"com.google.android.youtube": 2100}. At most 500 apps.',
    )

    def validate_apps(self, value):
        if len(value) > 500:
            raise serializers.ValidationError("At most 500 apps.", code="too_many_apps")
        if any(len(package) > 200 for package in value):
            raise serializers.ValidationError("Package name too long.", code="invalid_package")
        return value


class AppUsageSerializer(serializers.Serializer):
    package_name = serializers.CharField()
    label = serializers.CharField()
    seconds = serializers.IntegerField()


class ChildUsageSerializer(serializers.Serializer):
    """Screen time of all the child's phones on one day, apps with the most time first."""

    date = serializers.DateField()
    total_seconds = serializers.IntegerField()
    apps = AppUsageSerializer(many=True)
    updated_at = serializers.DateTimeField(allow_null=True, help_text="When a phone last sent numbers for this day.")


class CoordinateField(serializers.FloatField):
    """Phones send coordinates with many decimals; 6 (about 10 cm) are kept."""

    def to_internal_value(self, data):
        return Decimal(str(round(super().to_internal_value(data), 6)))


class LocationInSerializer(serializers.Serializer):
    latitude = CoordinateField(min_value=-90, max_value=90)
    longitude = CoordinateField(min_value=-180, max_value=180)
    accuracy_m = serializers.IntegerField(min_value=0, max_value=100000, required=False, allow_null=True)
    battery_percent = serializers.IntegerField(min_value=0, max_value=100, required=False, allow_null=True)
    recorded_at = serializers.DateTimeField(help_text="When the phone took the fix (the phone may send late).")


class LocationUploadSerializer(serializers.Serializer):
    points = LocationInSerializer(many=True, max_length=100, min_length=1)


class LocationOutSerializer(serializers.Serializer):
    latitude = serializers.FloatField()
    longitude = serializers.FloatField()
    accuracy_m = serializers.IntegerField(allow_null=True)
    battery_percent = serializers.IntegerField(allow_null=True)
    is_sos = serializers.BooleanField()
    recorded_at = serializers.DateTimeField()
    device = serializers.UUIDField(source="device_id")


class LastLocationSerializer(serializers.Serializer):
    location = LocationOutSerializer(allow_null=True, help_text="null = the phone has not sent a location yet.")


class LocationDaySerializer(serializers.Serializer):
    date = serializers.DateField()
    points = LocationOutSerializer(many=True)


class LocateResponseSerializer(serializers.Serializer):
    requested = serializers.BooleanField(help_text="false = asked less than 30 seconds ago; the phone is already on it.")


class SosSerializer(serializers.Serializer):
    """Coordinates are optional: an SOS goes out even when the phone has no location."""

    latitude = CoordinateField(min_value=-90, max_value=90, required=False)
    longitude = CoordinateField(min_value=-180, max_value=180, required=False)
    accuracy_m = serializers.IntegerField(min_value=0, max_value=100000, required=False, allow_null=True)
    battery_percent = serializers.IntegerField(min_value=0, max_value=100, required=False, allow_null=True)

    def validate(self, data):
        if ("latitude" in data) != ("longitude" in data):
            raise serializers.ValidationError("Send both latitude and longitude, or neither.", code="partial_location")
        return data


class DeviceAlertSerializer(serializers.Serializer):
    kind = serializers.ChoiceField(choices=["protection_off", "uninstall_attempt"])
    detail = serializers.CharField(max_length=200, required=False, allow_blank=True, default="",
                                   help_text='For example the permission that was removed: "usage_access".')


class AlertSerializer(serializers.Serializer):
    id = serializers.UUIDField()
    kind = serializers.CharField()
    child = serializers.UUIDField(source="child_id")
    child_name = serializers.CharField(source="child.name")
    device = serializers.UUIDField(source="device_id", allow_null=True)
    data = serializers.DictField()
    created_at = serializers.DateTimeField()
    seen_at = serializers.DateTimeField(allow_null=True)


class AlertPageSerializer(serializers.Serializer):
    unseen_count = serializers.IntegerField()
    alerts = AlertSerializer(many=True)
    next_before = serializers.UUIDField(allow_null=True, help_text="Pass as ?before= for older alerts; null = no more.")


class ZoneChildSerializer(serializers.Serializer):
    child = serializers.UUIDField()
    name = serializers.CharField()
    since = serializers.DateTimeField()


class ZoneSerializer(serializers.Serializer):
    """A place of the family as a circle on the map, with the children who are there now."""

    id = serializers.UUIDField(read_only=True)
    name = serializers.CharField(max_length=60)
    latitude = CoordinateField(min_value=-90, max_value=90)
    longitude = CoordinateField(min_value=-180, max_value=180)
    radius_m = serializers.IntegerField(min_value=50, max_value=5000, required=False, help_text="50 to 5000; 200 when left out.")
    children = ZoneChildSerializer(many=True, read_only=True)

    def validate_name(self, value):
        value = " ".join(value.split())
        if not value:
            raise serializers.ValidationError("Give the place a name.")
        return value


class DeviceZoneSerializer(serializers.Serializer):
    id = serializers.UUIDField()
    latitude = serializers.FloatField()
    longitude = serializers.FloatField()
    radius_m = serializers.IntegerField()
    exit_m = serializers.IntegerField(help_text="The phone wakes when it goes farther than this from the centre.")
