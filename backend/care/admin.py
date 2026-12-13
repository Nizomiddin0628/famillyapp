from django.contrib import admin

from .models import Appointment, DoseLog, Medicine


@admin.register(Medicine)
class MedicineAdmin(admin.ModelAdmin):
    list_display = ["name", "child", "start_date", "end_date", "stopped_at"]
    raw_id_fields = ["child"]


@admin.register(DoseLog)
class DoseLogAdmin(admin.ModelAdmin):
    list_display = ["medicine", "date", "time", "taken_at", "by"]
    raw_id_fields = ["child", "medicine"]


@admin.register(Appointment)
class AppointmentAdmin(admin.ModelAdmin):
    list_display = ["title", "kind", "child", "at", "done_at"]
    raw_id_fields = ["child"]
