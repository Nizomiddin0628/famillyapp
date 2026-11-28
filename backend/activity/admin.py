from django.contrib import admin

from .models import AppUsage, InstalledApp, LocationPoint


@admin.register(InstalledApp)
class InstalledAppAdmin(admin.ModelAdmin):
    list_display = ["label", "package_name", "device", "is_removed"]
    search_fields = ["label", "package_name"]
    autocomplete_fields = ["device"]


@admin.register(AppUsage)
class AppUsageAdmin(admin.ModelAdmin):
    list_display = ["child", "package_name", "date", "hour", "seconds"]
    date_hierarchy = "date"
    autocomplete_fields = ["device", "child"]


@admin.register(LocationPoint)
class LocationPointAdmin(admin.ModelAdmin):
    list_display = ["child", "recorded_at", "latitude", "longitude", "accuracy_m", "is_sos"]
    list_filter = ["is_sos"]
    autocomplete_fields = ["device", "child"]
