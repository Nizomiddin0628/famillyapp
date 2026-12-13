from django.contrib import admin

from .models import AllowedItem, AppRule, ScreenRule


@admin.register(ScreenRule)
class ScreenRuleAdmin(admin.ModelAdmin):
    list_display = ["child", "daily_limit_minutes", "task_bonus_enabled", "bonus_per_task_minutes", "version"]
    autocomplete_fields = ["child"]


@admin.register(AppRule)
class AppRuleAdmin(admin.ModelAdmin):
    list_display = ["child", "label", "package_name", "mode", "daily_minutes", "subject"]
    list_filter = ["mode"]
    search_fields = ["package_name", "label", "child__name"]
    autocomplete_fields = ["child"]


@admin.register(AllowedItem)
class AllowedItemAdmin(admin.ModelAdmin):
    list_display = ["child", "kind", "title", "ref", "subject"]
    list_filter = ["kind"]
    search_fields = ["ref", "title", "child__name"]
    autocomplete_fields = ["child"]
