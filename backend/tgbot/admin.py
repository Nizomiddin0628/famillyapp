from django.contrib import admin

from .models import TelegramLink


@admin.register(TelegramLink)
class TelegramLinkAdmin(admin.ModelAdmin):
    list_display = ["user", "username", "chat_id", "weekly_report", "created_at"]
    list_filter = ["weekly_report"]
    search_fields = ["user__phone", "username"]
    autocomplete_fields = ["user"]
