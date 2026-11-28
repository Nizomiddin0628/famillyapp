from rest_framework import serializers

from .models import Plan


class LimitsSerializer(serializers.Serializer):
    """Numbers the family may use. null = no limit."""

    children = serializers.IntegerField(allow_null=True, source="max_children")
    adults = serializers.IntegerField(allow_null=True, source="max_adults")
    devices_per_child = serializers.IntegerField(allow_null=True, source="max_devices_per_child")
    location_history_days = serializers.IntegerField()


class FeaturesSerializer(serializers.Serializer):
    per_app_limits = serializers.BooleanField()
    youtube_whitelist = serializers.BooleanField()
    geofences = serializers.BooleanField()
    ai_photo_check = serializers.BooleanField()
    all_parent_lessons = serializers.BooleanField()


class FamilyPlanSerializer(serializers.Serializer):
    """The plan the family has now. The app shows or hides features by these values."""

    code = serializers.CharField(help_text='"free" or "premium". The app should switch on this, not on name.')
    name = serializers.CharField()
    ends_at = serializers.DateTimeField(allow_null=True, help_text="null = no end date (or the free plan).")
    limits = LimitsSerializer(source="*")
    features = FeaturesSerializer(source="*")


class PlanSerializer(serializers.ModelSerializer):
    """A plan as offered on the upgrade screen."""

    limits = LimitsSerializer(source="*")
    features = FeaturesSerializer(source="*")

    class Meta:
        model = Plan
        fields = ["code", "name", "price_month_uzs", "price_year_uzs", "limits", "features"]
