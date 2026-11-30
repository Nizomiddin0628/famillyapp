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
