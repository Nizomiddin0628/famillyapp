from django.contrib import admin

from .models import Grade, HiddenVideo, Homework, Subject, TimetableLesson


@admin.register(Subject)
class SubjectAdmin(admin.ModelAdmin):
    list_display = ["child", "name", "mark", "low_interest", "topic"]
    raw_id_fields = ["child"]


@admin.register(TimetableLesson)
class TimetableLessonAdmin(admin.ModelAdmin):
    list_display = ["child", "weekday", "position", "subject"]
    raw_id_fields = ["child", "subject"]


@admin.register(Homework)
class HomeworkAdmin(admin.ModelAdmin):
    list_display = ["child", "subject", "due_date", "done", "by_child"]
    list_filter = ["done", "by_child"]
    raw_id_fields = ["child", "subject"]


@admin.register(Grade)
class GradeAdmin(admin.ModelAdmin):
    list_display = ["child", "subject", "date", "value", "by_child"]
    list_filter = ["value", "by_child"]
    raw_id_fields = ["child", "subject"]


@admin.register(HiddenVideo)
class HiddenVideoAdmin(admin.ModelAdmin):
    list_display = ["child", "video", "title"]
    raw_id_fields = ["child"]
