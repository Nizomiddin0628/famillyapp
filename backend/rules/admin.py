from django.contrib import admin

from .models import AppRule, ScreenRule


@admin.register(ScreenRule)
class ScreenRuleAdmin(admin.ModelAdmin):
    list_display = ["child", "daily_limit_minutes", "task_bonus_enabled", "bonus_per_task_minutes", "version"]
    autocomplete_fields = ["child"]


@admin.register(AppRule)
class AppRuleAdmin(admin.ModelAdmin):
    list_display = ["child", "label", "package_name", "mode"]
    list_filter = ["mode"]
    search_fields = ["package_name", "label", "child__name"]
    autocomplete_fields = ["child"]
