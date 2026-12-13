from django.contrib import admin

from .models import LessonRead


@admin.register(LessonRead)
class LessonReadAdmin(admin.ModelAdmin):
    list_display = ["user", "lesson", "created_at"]
    list_filter = ["lesson"]
    raw_id_fields = ["user"]
