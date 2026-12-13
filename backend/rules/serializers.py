import re

from rest_framework import serializers

from .models import AllowedItem, AppRule, ScreenRule

# kitob.uz, ziyonet.uz, xn--80ak6aa92e.com: letters, digits and dashes between the dots.
DOMAIN = re.compile(r"^(?=.{4,120}$)([a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\.)+(?:[a-z]{2,63}|xn--[a-z0-9-]{2,59})$")
YOUTUBE_REF = {
    AllowedItem.Kind.VIDEO: re.compile(r"^[A-Za-z0-9_-]{11}$"),
    AllowedItem.Kind.PLAYLIST: re.compile(r"^(?:PL|UU|OL|FL)[A-Za-z0-9_-]{10,64}$"),
    AllowedItem.Kind.CHANNEL: re.compile(r"^UC[A-Za-z0-9_-]{22}$"),
}


def site_domain(text: str) -> str:
    """ "https://www.Kitob.uz/page?x=1" -> "kitob.uz": the site itself, without the page or "www"."""
    value = text.strip().lower()
    value = re.sub(r"^[a-z][a-z0-9+.-]*://", "", value)
    value = re.split(r"[/?#]", value, maxsplit=1)[0]
    value = value.rsplit("@", 1)[-1].split(":", 1)[0].rstrip(".")
    return value.removeprefix("www.")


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
            "web_filter",
            "youtube_filter",
            "study_subject",
            "study_until",
            "version",
            "updated_at",
        ]
        read_only_fields = ["version", "updated_at"]
        extra_kwargs = {
            "daily_limit_minutes": {"min_value": 0, "max_value": 1440, "allow_null": True},
            "bonus_per_task_minutes": {"max_value": 240},
            "bonus_daily_cap_minutes": {"max_value": 600},
            "locked_until": {"help_text": 'The "lock now" button: no apps until this moment. null = not locked.'},
            "study_until": {"help_text": "Study time: until this moment only the study_subject apps, sites and videos open."},
        }

    def validate_study_subject(self, value):
        return " ".join(value.split())


class AppRuleSerializer(serializers.ModelSerializer):
    """mode: normal = counts toward the daily limit (kept only for its subject), blocked = never
    allowed, always = allowed and not counted, limited = daily_minutes a day (Premium), also counted.
    subject: the app opens during study time of that subject."""

    class Meta:
        model = AppRule
        fields = ["package_name", "label", "mode", "daily_minutes", "subject"]
        extra_kwargs = {
            "label": {"required": False},
            "subject": {"required": False},
            "daily_minutes": {"required": False, "min_value": 1, "max_value": 1440},
        }
        # The list is replaced as a whole, so the per-row unique check of the model does not apply here.
        validators = []

    def validate_subject(self, value):
        return " ".join(value.split())

    def validate(self, data):
        if data["mode"] == AppRule.Mode.LIMITED:
            if not data.get("daily_minutes"):
                raise serializers.ValidationError({"daily_minutes": "A limited app needs its minutes."}, code="required")
        else:
            data["daily_minutes"] = None
        return data


class AppRuleListSerializer(serializers.ListSerializer):
    child = AppRuleSerializer()

    def validate(self, items):
        packages = [item["package_name"] for item in items]
        if len(packages) != len(set(packages)):
            raise serializers.ValidationError("Each app may appear only once.", code="duplicate_app")
        return items


class AllowedItemSerializer(serializers.ModelSerializer):
    """kind site: ref is the site (kitob.uz; its pages and subdomains open too). kind video,
    playlist or channel: ref is YouTube's id (Premium)."""

    class Meta:
        model = AllowedItem
        fields = ["kind", "ref", "title", "subject"]
        extra_kwargs = {"title": {"required": False}, "subject": {"required": False}}
        validators = []

    def validate_title(self, value):
        return " ".join(value.split())

    def validate_subject(self, value):
        return " ".join(value.split())

    def validate(self, data):
        ref = data["ref"].strip()
        if data["kind"] == AllowedItem.Kind.SITE:
            ref = site_domain(ref)
            if not DOMAIN.match(ref):
                raise serializers.ValidationError({"ref": "Not a site address."}, code="invalid_site")
        elif not YOUTUBE_REF[data["kind"]].match(ref):
            raise serializers.ValidationError({"ref": "Not a YouTube id of this kind."}, code="invalid_youtube")
        data["ref"] = ref
        if not data.get("title"):
            data["title"] = ref if data["kind"] == AllowedItem.Kind.SITE else ""
        return data


class AllowedItemListSerializer(serializers.ListSerializer):
    child = AllowedItemSerializer()

    def validate(self, items):
        keys = [(item["kind"], item["ref"]) for item in items]
        if len(keys) != len(set(keys)):
            raise serializers.ValidationError("Each site or video may appear only once.", code="duplicate_item")
        return items


class InstalledAppSerializer(serializers.Serializer):
    package = serializers.CharField(max_length=200)
    label = serializers.CharField(max_length=80, allow_blank=True, required=False, default="")


class ChildAppSerializer(serializers.Serializer):
    """An app on any of the child's phones, with the parent's rule for it (null = normal limit)."""

    package_name = serializers.CharField()
    label = serializers.CharField()
    mode = serializers.ChoiceField(choices=AppRule.Mode.choices, allow_null=True)
    daily_minutes = serializers.IntegerField(allow_null=True)
    subject = serializers.CharField(allow_blank=True)
    seconds_today = serializers.IntegerField(help_text="Time in the app today, on all the child's phones.")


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
    app_limits = serializers.DictField(
        child=serializers.IntegerField(), help_text='Minutes a day per app: {"com.roblox.client": 30}. Empty without Premium.'
    )
    web_filter = serializers.BooleanField(help_text="Close the browsers; open only allowed_sites inside Birga.")
    youtube_filter = serializers.BooleanField(help_text="Close the YouTube app; play only allowed_videos inside Birga.")
    allowed_sites = AllowedItemSerializer(many=True)
    allowed_videos = AllowedItemSerializer(many=True, help_text="Videos, playlists and channels. Empty without Premium.")
    study_until = serializers.DateTimeField(
        allow_null=True, help_text="Until then only study_apps, and the sites and videos of study_subject, open."
    )
    study_subject = serializers.CharField(allow_blank=True)
    study_apps = serializers.ListField(child=serializers.CharField())
    server_time = serializers.DateTimeField()
