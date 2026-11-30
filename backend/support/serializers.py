from rest_framework import serializers

from .models import SupportRequest


class SupportRequestSerializer(serializers.ModelSerializer):
    class Meta:
        model = SupportRequest
        fields = ["id", "kind", "message", "contact", "app_version", "phone_model", "family", "status", "created_at"]
        read_only_fields = ["id", "status", "created_at"]
        extra_kwargs = {"family": {"required": False, "help_text": "The family it is about, if any."}}
