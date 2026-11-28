from django.contrib import admin

from .models import PointEntry, Reward


@admin.register(Reward)
class RewardAdmin(admin.ModelAdmin):
    list_display = ["title", "child", "cost_points", "status", "created_at"]
    list_filter = ["status"]
    search_fields = ["title", "child__name"]
    autocomplete_fields = ["child", "created_by"]


@admin.register(PointEntry)
class PointEntryAdmin(admin.ModelAdmin):
    list_display = ["child", "amount", "reason", "created_at"]
    list_filter = ["reason"]
    autocomplete_fields = ["child", "submission", "reward"]
