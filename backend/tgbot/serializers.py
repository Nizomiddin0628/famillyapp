from rest_framework import serializers


class TelegramStatusSerializer(serializers.Serializer):
    linked = serializers.BooleanField()
    username = serializers.CharField(allow_blank=True, help_text="The Telegram @name, when it has one.")
    weekly_report = serializers.BooleanField()


class TelegramLinkSerializer(serializers.Serializer):
    link = serializers.URLField(help_text="Open it (Telegram starts) and press Start. Works once, for 10 minutes.")
    expires_in = serializers.IntegerField()


class TelegramSettingsSerializer(serializers.Serializer):
    weekly_report = serializers.BooleanField()
