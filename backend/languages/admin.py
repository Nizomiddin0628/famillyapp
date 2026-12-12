from django.contrib import admin

from .models import LanguageSettings, LessonResult


@admin.register(LanguageSettings)
class LanguageSettingsAdmin(admin.ModelAdmin):
    list_display = ["child", "enabled", "daily_points", "languages"]
    raw_id_fields = ["child"]


@admin.register(LessonResult)
class LessonResultAdmin(admin.ModelAdmin):
    list_display = ["child", "lesson", "correct", "total", "passed", "points", "done_at"]
    list_filter = ["lang", "passed"]
    raw_id_fields = ["child"]
