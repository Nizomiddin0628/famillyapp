from django.contrib import admin

from .models import GameProgress, GameRound, GameSettings


@admin.register(GameSettings)
class GameSettingsAdmin(admin.ModelAdmin):
    list_display = ["child", "enabled", "daily_points"]
    raw_id_fields = ["child"]


@admin.register(GameProgress)
class GameProgressAdmin(admin.ModelAdmin):
    list_display = ["child", "game", "level", "rounds", "passed", "last_played_at"]
    raw_id_fields = ["child"]


@admin.register(GameRound)
class GameRoundAdmin(admin.ModelAdmin):
    list_display = ["child", "game", "level", "correct", "total", "points", "played_at"]
    list_filter = ["game"]
    raw_id_fields = ["child"]
