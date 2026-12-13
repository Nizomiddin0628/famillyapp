from django.contrib import admin

from .models import Word, WordList, WordReview, WordSettings, WordState


class WordInline(admin.TabularInline):
    model = Word
    extra = 0
    fields = ["text", "meaning", "meanings", "position"]


@admin.register(WordList)
class WordListAdmin(admin.ModelAdmin):
    list_display = ["title", "lang", "key", "child", "min_age", "max_age", "position"]
    list_filter = ["lang"]
    raw_id_fields = ["child"]
    inlines = [WordInline]


@admin.register(WordSettings)
class WordSettingsAdmin(admin.ModelAdmin):
    list_display = ["child", "enabled", "daily_points", "new_per_day"]
    raw_id_fields = ["child"]


@admin.register(WordState)
class WordStateAdmin(admin.ModelAdmin):
    list_display = ["child", "word", "box", "due_on", "right", "wrong", "learned_at"]
    raw_id_fields = ["child", "word"]


@admin.register(WordReview)
class WordReviewAdmin(admin.ModelAdmin):
    list_display = ["child", "word", "right", "way", "counted", "points", "at"]
    list_filter = ["way", "right"]
    raw_id_fields = ["child", "word"]
