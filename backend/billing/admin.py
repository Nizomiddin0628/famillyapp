from django.contrib import admin, messages
from django.utils import timezone

from . import services
from .models import Plan, Subscription


@admin.register(Plan)
class PlanAdmin(admin.ModelAdmin):
    list_display = [
        "name",
        "code",
        "is_default",
        "price_month_uzs",
        "price_year_uzs",
        "max_children",
        "max_adults",
        "max_devices_per_child",
        "location_history_days",
    ]
    fieldsets = [
        (None, {"fields": ["name", "code", "rank", "is_default"]}),
        ("Price (so'm)", {"fields": ["price_month_uzs", "price_year_uzs"]}),
        ("Limits", {"fields": ["max_children", "max_adults", "max_devices_per_child", "location_history_days"]}),
        ("Features", {"fields": ["per_app_limits", "youtube_whitelist", "geofences", "ai_photo_check", "all_parent_lessons"]}),
    ]

    def has_delete_permission(self, request, obj=None):
        return False  # families and history point at plans; change limits instead


@admin.register(Subscription)
class SubscriptionAdmin(admin.ModelAdmin):
    list_display = ["family", "plan", "status", "starts_at", "ends_at", "source", "created_by", "live"]
    list_filter = ["plan", "status", "source"]
    search_fields = ["family__name", "family__memberships__user__phone", "external_id"]
    autocomplete_fields = ["family"]
    readonly_fields = ["created_by", "created_at", "canceled_at"]
    show_full_result_count = False
    actions = ["cancel"]
    fields = ["family", "plan", "starts_at", "ends_at", "source", "external_id", "note", "status", "created_by", "canceled_at"]

    @admin.display(boolean=True, description="Running now")
    def live(self, obj):
        return obj.is_live()

    def save_model(self, request, obj, form, change):
        if not change:
            obj.created_by = request.user
        if obj.status == Subscription.Status.CANCELED and obj.canceled_at is None:
            obj.canceled_at = timezone.now()
        super().save_model(request, obj, form, change)

    @admin.action(description="Cancel selected subscriptions")
    def cancel(self, request, queryset):
        families = set()
        for subscription in queryset.filter(status=Subscription.Status.ACTIVE):
            subscription.status = Subscription.Status.CANCELED
            subscription.canceled_at = timezone.now()
            subscription.save(update_fields=["status", "canceled_at", "updated_at"])
            families.add(subscription.family_id)
        self.message_user(request, f"Canceled. Families affected: {len(families)}.", messages.SUCCESS)


class SubscriptionInline(admin.TabularInline):
    """Shown on each family's page: its plan history, newest first."""

    model = Subscription
    extra = 0
    fields = ["plan", "status", "starts_at", "ends_at", "source", "note", "created_by"]
    readonly_fields = ["created_by"]
    ordering = ["-starts_at"]
    show_change_link = True
