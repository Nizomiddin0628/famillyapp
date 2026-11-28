from django.contrib import admin

from .models import Child, Device, Family, Membership, PairingCode


class MembershipInline(admin.TabularInline):
    model = Membership
    extra = 0
    autocomplete_fields = ["user"]


class ChildInline(admin.TabularInline):
    model = Child
    extra = 0


@admin.register(Family)
class FamilyAdmin(admin.ModelAdmin):
    list_display = ["name", "created_by", "timezone", "created_at"]
    search_fields = ["name", "created_by__phone"]
    autocomplete_fields = ["created_by"]
    inlines = [MembershipInline, ChildInline]


@admin.register(Child)
class ChildAdmin(admin.ModelAdmin):
    list_display = ["name", "family", "birth_year", "created_at"]
    search_fields = ["name", "family__name"]
    autocomplete_fields = ["family"]


@admin.register(Device)
class DeviceAdmin(admin.ModelAdmin):
    list_display = ["__str__", "child", "platform", "app_version", "is_active", "last_seen_at"]
    list_filter = ["platform", "is_active", "manufacturer"]
    search_fields = ["child__name", "model", "manufacturer"]
    autocomplete_fields = ["child"]
    readonly_fields = ["token_hash", "created_at", "updated_at"]


@admin.register(PairingCode)
class PairingCodeAdmin(admin.ModelAdmin):
    list_display = ["code", "child", "created_by", "expires_at", "used_at"]
    autocomplete_fields = ["child", "created_by", "device"]
