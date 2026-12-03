from django.contrib import admin

from .models import DailySteps, Workout


@admin.register(DailySteps)
class DailyStepsAdmin(admin.ModelAdmin):
    list_display = ["date", "child", "user", "steps"]
    list_filter = ["date"]
    raw_id_fields = ["child", "user"]


@admin.register(Workout)
class WorkoutAdmin(admin.ModelAdmin):
    list_display = ["started_at", "kind", "child", "user", "count", "seconds", "distance_m", "method"]
    list_filter = ["kind", "method"]
    raw_id_fields = ["child", "user", "task", "submission"]
