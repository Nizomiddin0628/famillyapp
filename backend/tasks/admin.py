from django.contrib import admin

from .models import Task, TaskSubmission, TaskTemplate


@admin.register(TaskTemplate)
class TaskTemplateAdmin(admin.ModelAdmin):
    list_display = ["title_uz", "audience", "category", "points", "bonus_minutes", "requires_photo", "is_active"]
    list_filter = ["audience", "category", "is_active"]
    search_fields = ["title_uz", "title_ru", "title_en"]


@admin.register(Task)
class TaskAdmin(admin.ModelAdmin):
    list_display = ["title", "family", "child", "assignee", "repeat", "points", "is_active"]
    list_filter = ["category", "repeat", "is_active"]
    search_fields = ["title", "family__name", "child__name"]
    autocomplete_fields = ["family", "child", "assignee", "created_by"]


@admin.register(TaskSubmission)
class TaskSubmissionAdmin(admin.ModelAdmin):
    list_display = ["task", "for_date", "status", "submitted_at", "reviewed_by"]
    list_filter = ["status"]
    search_fields = ["task__title"]
    autocomplete_fields = ["task", "reviewed_by"]
