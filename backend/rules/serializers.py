from rest_framework import serializers

from .models import AppRule, ScreenRule


class ScreenRuleSerializer(serializers.ModelSerializer):
    """Daily screen time. Every change raises `version`, which tells the phone to fetch the rules again."""

    class Meta:
        model = ScreenRule
        fields = [
            "daily_limit_minutes",
            "task_bonus_enabled",
            "bonus_per_task_minutes",
            "bonus_daily_cap_minutes",
            "locked_until",
            "version",
            "updated_at",
        ]
        read_only_fields = ["version", "updated_at"]
        extra_kwargs = {
            "daily_limit_minutes": {"min_value": 0, "max_value": 1440, "allow_null": True},
            "bonus_per_task_minutes": {"max_value": 240},
            "bonus_daily_cap_minutes": {"max_value": 600},
            "locked_until": {"help_text": 'The "lock now" button: no apps until this moment. null = not locked.'},
        }


class AppRuleSerializer(serializers.ModelSerializer):
    """mode: blocked = never allowed, always = allowed and not counted against the limit."""

    class Meta:
        model = AppRule
        fields = ["package_name", "label", "mode"]
        extra_kwargs = {"label": {"required": False}}
        # The list is replaced as a whole, so the per-row unique check of the model does not apply here.
        validators = []


class AppRuleListSerializer(serializers.ListSerializer):
    child = AppRuleSerializer()

    def validate(self, items):
        packages = [item["package_name"] for item in items]
        if len(packages) != len(set(packages)):
            raise serializers.ValidationError("Each app may appear only once.", code="duplicate_app")
        return items


class InstalledAppSerializer(serializers.Serializer):
    package = serializers.CharField(max_length=200)
    label = serializers.CharField(max_length=80, allow_blank=True, required=False, default="")


class ChildAppSerializer(serializers.Serializer):
    """An app on any of the child's phones, with the parent's rule for it (null = normal limit)."""

    package_name = serializers.CharField()
    label = serializers.CharField()
    mode = serializers.ChoiceField(choices=AppRule.Mode.choices, allow_null=True)


class ChildAppsSerializer(serializers.Serializer):
    updated_at = serializers.DateTimeField(allow_null=True, help_text="When a phone last sent its app list.")
    apps = ChildAppSerializer(many=True)


class DeviceRulesSerializer(serializers.Serializer):
    """What the phone enforces, also without the internet.

    limit_today_minutes = daily_limit_minutes + bonus_minutes_today (null = no daily limit).
    Send the ETag back as If-None-Match to get 304 when nothing changed.
    """

    version = serializers.IntegerField()
    date = serializers.DateField(help_text="Today in the family's time zone.")
    timezone = serializers.CharField()
    daily_limit_minutes = serializers.IntegerField(allow_null=True)
    bonus_minutes_today = serializers.IntegerField()
    limit_today_minutes = serializers.IntegerField(allow_null=True)
    locked_until = serializers.DateTimeField(allow_null=True)
    blocked_apps = serializers.ListField(child=serializers.CharField())
    always_allowed_apps = serializers.ListField(child=serializers.CharField())
    server_time = serializers.DateTimeField()
