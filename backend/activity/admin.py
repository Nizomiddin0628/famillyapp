from django.contrib import admin

from .models import DeviceDailyUsage, LocationPoint


@admin.register(DeviceDailyUsage)
class DeviceDailyUsageAdmin(admin.ModelAdmin):
    list_display = ["child", "device", "date", "total_seconds"]
    date_hierarchy = "date"
    autocomplete_fields = ["device", "child"]
    show_full_result_count = False


@admin.register(LocationPoint)
class LocationPointAdmin(admin.ModelAdmin):
    list_display = ["child", "recorded_at", "latitude", "longitude", "accuracy_m", "is_sos"]
    list_filter = ["is_sos"]
    autocomplete_fields = ["device", "child"]
    show_full_result_count = False
