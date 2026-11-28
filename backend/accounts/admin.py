from django.contrib import admin, messages
from django.contrib.auth.admin import UserAdmin as DjangoUserAdmin

from . import services
from .models import AuthSession, PhoneCode, User


@admin.register(User)
class UserAdmin(DjangoUserAdmin):
    ordering = ["-date_joined"]
    list_display = ["phone", "full_name", "language", "is_active", "is_staff", "date_joined"]
    list_filter = ["is_active", "is_staff", "language"]
    search_fields = ["phone", "full_name"]
    readonly_fields = ["date_joined", "updated_at", "last_login"]
    show_full_result_count = False
    actions = ["sign_out_everywhere"]
    fieldsets = [
        (None, {"fields": ["phone", "password"]}),
        ("Profile", {"fields": ["full_name", "language"]}),
        ("Access", {"fields": ["is_active", "is_staff", "is_superuser", "groups", "user_permissions"]}),
        ("Dates", {"fields": ["date_joined", "updated_at", "last_login"]}),
    ]
    add_fieldsets = [(None, {"classes": ["wide"], "fields": ["phone", "password1", "password2"]})]

    @admin.action(description="Sign out of every phone")
    def sign_out_everywhere(self, request, queryset):
        ended = sum(services.end_all_sessions(user) for user in queryset)
        self.message_user(request, f"Ended {ended} sign-ins.", messages.SUCCESS)


@admin.register(AuthSession)
class AuthSessionAdmin(admin.ModelAdmin):
    list_display = ["user", "created_at", "last_used_at", "revoked_at", "user_agent"]
    list_filter = ["revoked_at"]
    search_fields = ["user__phone"]
    readonly_fields = ["user", "created_at", "last_used_at", "revoked_at", "user_agent"]
    show_full_result_count = False
    actions = ["end_sessions"]

    def has_add_permission(self, request):
        return False

    @admin.action(description="End selected sign-ins")
    def end_sessions(self, request, queryset):
        for session in queryset:
            services.end_session(session.pk)
        self.message_user(request, "Selected sign-ins ended.", messages.SUCCESS)


@admin.register(PhoneCode)
class PhoneCodeAdmin(admin.ModelAdmin):
    list_display = ["phone", "created_at", "expires_at", "attempts", "consumed_at"]
    search_fields = ["phone"]
    readonly_fields = ["phone", "code_hash", "created_at", "expires_at", "attempts", "consumed_at"]
    show_full_result_count = False
