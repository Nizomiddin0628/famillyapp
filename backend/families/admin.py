from django.contrib import admin, messages

from billing import services as billing
from billing.admin import SubscriptionInline
from billing.models import Subscription

from .models import Child, Device, Family, Membership, PairingCode


class MembershipInline(admin.TabularInline):
    model = Membership
    extra = 0
    autocomplete_fields = ["user"]


class ChildInline(admin.TabularInline):
    model = Child
    extra = 0
    fields = ["name", "birth_year", "avatar", "points_balance"]
    readonly_fields = ["points_balance"]


@admin.register(Family)
class FamilyAdmin(admin.ModelAdmin):
    """Find a family by name or by a member's phone, then use an action to change its plan."""

    list_display = ["name", "created_by", "plan", "plan_until", "created_at"]
    search_fields = ["name", "created_by__phone", "memberships__user__phone"]
    autocomplete_fields = ["created_by"]
    inlines = [MembershipInline, ChildInline, SubscriptionInline]
    show_full_result_count = False
    actions = ["premium_30_days", "premium_1_year", "premium_no_end", "back_to_free"]

    def save_formset(self, request, form, formset, change):
        """Subscriptions added on the family page record who added them."""
        instances = formset.save(commit=False)
        for obj in instances:
            if isinstance(obj, Subscription) and obj.created_by_id is None:
                obj.created_by = request.user
            obj.save()
        for obj in formset.deleted_objects:
            obj.delete()
        formset.save_m2m()

    @admin.display(description="Plan now")
    def plan(self, obj):
        return billing.current_plan(obj.pk).name

    @admin.display(description="Until")
    def plan_until(self, obj):
        ends_at = billing.current_plan(obj.pk).ends_at
        return ends_at.strftime("%Y-%m-%d") if ends_at else "-"

    def _grant(self, request, queryset, days, label):
        for family in queryset:
            billing.grant(family, "premium", days, by=request.user, note=f"Admin: {label}")
        self.message_user(request, f"Premium ({label}) given to {queryset.count()} families.", messages.SUCCESS)

    @admin.action(description="Give Premium for 30 days")
    def premium_30_days(self, request, queryset):
        self._grant(request, queryset, 30, "30 days")

    @admin.action(description="Give Premium for 1 year")
    def premium_1_year(self, request, queryset):
        self._grant(request, queryset, 365, "1 year")

    @admin.action(description="Give Premium with no end date")
    def premium_no_end(self, request, queryset):
        self._grant(request, queryset, None, "no end date")

    @admin.action(description="Back to Free now (cancel all subscriptions)")
    def back_to_free(self, request, queryset):
        canceled = sum(billing.end_paid_plans(family, by=request.user) for family in queryset)
        self.message_user(request, f"{queryset.count()} families are on Free now ({canceled} subscriptions canceled).", messages.SUCCESS)


@admin.register(Child)
class ChildAdmin(admin.ModelAdmin):
    list_display = ["name", "family", "birth_year", "points_balance", "created_at"]
    search_fields = ["name", "family__name"]
    autocomplete_fields = ["family"]
    readonly_fields = ["points_balance"]
    show_full_result_count = False


@admin.register(Device)
class DeviceAdmin(admin.ModelAdmin):
    list_display = ["__str__", "child", "status", "platform", "app_version", "last_seen_at"]
    list_filter = ["status", "platform", "manufacturer"]
    search_fields = ["child__name", "model", "manufacturer"]
    autocomplete_fields = ["child"]
    readonly_fields = ["token_hash", "approved_by", "approved_at", "revoked_at", "installed_apps_updated_at", "created_at", "updated_at"]
    show_full_result_count = False


@admin.register(PairingCode)
class PairingCodeAdmin(admin.ModelAdmin):
    list_display = ["code", "child", "created_by", "expires_at", "closed_at"]
    autocomplete_fields = ["child", "created_by", "device"]
    show_full_result_count = False
