from django.contrib import admin

from .models import Announcement, Attendance, Enrollment, Group, Menu, Note, Reply, StandingNote, Teacher


class TeacherInline(admin.TabularInline):
    model = Teacher
    extra = 0
    raw_id_fields = ["user"]


@admin.register(Group)
class GroupAdmin(admin.ModelAdmin):
    list_display = ["name", "place", "kind", "code", "is_active", "created_at"]
    search_fields = ["name", "place", "code"]
    inlines = [TeacherInline]


@admin.register(Enrollment)
class EnrollmentAdmin(admin.ModelAdmin):
    list_display = ["child", "group", "contact_name", "status", "created_at"]
    list_filter = ["status"]
    raw_id_fields = ["child", "group", "requested_by"]


@admin.register(Note)
class NoteAdmin(admin.ModelAdmin):
    list_display = ["enrollment", "kind", "span", "date", "seen_at", "done_at", "sms_sent_at"]
    list_filter = ["kind", "span"]
    raw_id_fields = ["enrollment", "author", "seen_by", "done_by"]


admin.site.register([StandingNote, Reply, Attendance, Menu, Announcement])
