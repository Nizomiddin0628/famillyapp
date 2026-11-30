from django.contrib import admin

from .models import SupportRequest


@admin.register(SupportRequest)
class SupportRequestAdmin(admin.ModelAdmin):
    """New requests first. Write what was done in the staff note, then set the status."""

    list_display = ["created_at", "kind", "status", "short_message", "user", "family", "app_version"]
    list_filter = ["status", "kind"]
    search_fields = ["message", "user__phone", "contact", "family__name"]
    readonly_fields = ["user", "device", "family", "kind", "message", "contact", "app_version", "phone_model", "created_at"]
    fields = readonly_fields + ["status", "staff_note"]
    ordering = ["status", "-created_at"]
    show_full_result_count = False

    @admin.display(description="Message")
    def short_message(self, obj):
        return obj.message[:80]
