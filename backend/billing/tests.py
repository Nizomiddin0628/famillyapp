from datetime import timedelta
from unittest import mock

from django.core.cache import cache
from django.test import TestCase, override_settings
from django.utils import timezone

from accounts.models import User
from families.models import Family
from families.services import create_family

from . import services
from .models import Plan, Subscription


class PlanTests(TestCase):
    def setUp(self):
        cache.clear()
        self.owner = User.objects.create_user("+998901234567")
        self.family = create_family(self.owner, "Xalilovlar")

    def test_starting_plans_exist(self):
        free = Plan.objects.get(code="free")
        premium = Plan.objects.get(code="premium")
        self.assertTrue(free.is_default)
        self.assertEqual((free.max_children, premium.max_children), (1, None))
        self.assertEqual((premium.price_month_uzs, premium.price_year_uzs), (19000, 149000))

    def test_new_family_is_free(self):
        plan = services.current_plan(self.family.pk)
        self.assertEqual((plan.code, plan.ends_at, plan.limit("max_children")), ("free", None, 1))

    def test_grant_for_days(self):
        services.grant(self.family, "premium", 30, by=self.owner)
        plan = services.current_plan(self.family.pk)
        self.assertEqual(plan.code, "premium")
        self.assertAlmostEqual((plan.ends_at - timezone.now()).total_seconds(), 30 * 86400, delta=60)

    def test_grants_add_up(self):
        services.grant(self.family, "premium", 30)
        services.grant(self.family, "premium", 30)
        ends_at = services.current_plan(self.family.pk).ends_at
        self.assertAlmostEqual((ends_at - timezone.now()).total_seconds(), 60 * 86400, delta=60)

    def test_grant_without_end_wins_over_dated(self):
        services.grant(self.family, "premium", 30)
        services.grant(self.family, "premium", None)
        self.assertIsNone(services.current_plan(self.family.pk).ends_at)

    def test_ended_subscription_means_free_again(self):
        services.grant(self.family, "premium", 30)
        self.assertEqual(services.current_plan(self.family.pk).code, "premium")  # now cached
        later = timezone.now() + timedelta(days=30, minutes=1)
        with mock.patch("billing.services.timezone.now", return_value=later):
            # The cached entry runs out together with the subscription, so this read is fresh.
            self.assertEqual(services.current_plan(self.family.pk).code, "free")

    def test_future_subscription_does_not_count_yet(self):
        Subscription.objects.create(family=self.family, plan=Plan.objects.get(code="premium"),
                                    starts_at=timezone.now() + timedelta(days=1))
        self.assertEqual(services.current_plan(self.family.pk).code, "free")

    def test_back_to_free_cancels_and_keeps_history(self):
        services.grant(self.family, "premium", None)
        self.assertEqual(services.end_paid_plans(self.family), 1)
        self.assertEqual(services.current_plan(self.family.pk).code, "free")
        self.assertEqual(Subscription.objects.get().status, "canceled")

    def test_editing_a_plan_takes_effect_for_cached_families(self):
        self.assertEqual(services.current_plan(self.family.pk).limit("max_children"), 1)
        free = Plan.objects.get(code="free")
        free.max_children = 2
        free.save()
        self.assertEqual(services.current_plan(self.family.pk).limit("max_children"), 2)

    def test_reads_come_from_the_cache(self):
        services.current_plan(self.family.pk)
        with self.assertNumQueries(0):
            services.current_plan(self.family.pk)

    def test_only_one_default_plan(self):
        from django.db import IntegrityError

        with self.assertRaises(IntegrityError):
            Plan.objects.filter(code="premium").update(is_default=True)


class TeamNumberTests(TestCase):
    """UNLIMITED_PHONES: the team's own families have every feature and no plan limits."""

    def setUp(self):
        cache.clear()

    @override_settings(UNLIMITED_PHONES=["88 820 00 00"])
    def test_a_team_number_lifts_every_limit(self):
        owner = User.objects.create_user("+998888200000")
        family = create_family(owner, "Jamoa")
        plan = services.current_plan(family.pk)
        self.assertTrue(plan.unlimited)
        self.assertEqual(plan.code, "premium")
        self.assertTrue(plan.geofences and plan.per_app_limits and plan.ai_photo_check)
        self.assertEqual(plan.limit("max_devices_per_child"), 50)
        self.assertEqual(plan.limit("max_children"), 50)

    @override_settings(UNLIMITED_PHONES=["+998888200000", "not a number"])
    def test_other_families_stay_on_their_plan(self):
        other = create_family(User.objects.create_user("+998901112233"), "Boshqa")
        plan = services.current_plan(other.pk)
        self.assertEqual((plan.code, plan.unlimited, plan.limit("max_devices_per_child")), ("free", False, 1))

    @override_settings(UNLIMITED_PHONES=["+998888200000"])
    def test_a_team_number_as_guardian_does_not_lift_the_family(self):
        from families.models import Membership

        family = create_family(User.objects.create_user("+998901112233"), "Boshqa")
        guest = User.objects.create_user("+998888200000")
        Membership.objects.create(family=family, user=guest, role=Membership.Role.GUARDIAN)
        self.assertFalse(services.current_plan(family.pk).unlimited)

    @override_settings(PLAN_LIMITS=False)
    def test_with_plans_off_every_family_has_premium_within_the_safety_caps(self):
        family = create_family(User.objects.create_user("+998901112233"), "Boshqa")
        plan = services.current_plan(family.pk)
        self.assertEqual((plan.code, plan.unlimited, plan.geofences), ("premium", False, True))
        self.assertEqual((plan.limit("max_devices_per_child"), plan.limit("max_children")), (5, 10))

    @override_settings(UNLIMITED_PHONES=[])
    def test_the_test_family_has_no_limits(self):
        from families import demo

        family = create_family(User.objects.create_user(demo.PARENT_PHONE), demo.FAMILY_NAME)
        self.assertTrue(services.current_plan(family.pk).unlimited)


class PlanApiTests(TestCase):
    def test_plans_list_for_the_upgrade_screen(self):
        from rest_framework.test import APIClient

        client = APIClient()
        client.force_authenticate(User.objects.create_user("+998901234567"))
        plans = client.get("/api/v1/plans/").data
        self.assertEqual([p["code"] for p in plans], ["free", "premium"])
        premium = plans[1]
        self.assertEqual(premium["price_month_uzs"], 19000)
        self.assertEqual(premium["limits"]["children"], None)
        self.assertTrue(premium["features"]["youtube_whitelist"])


class AdminTests(TestCase):
    """The plan actions as staff use them on the Families page."""

    def setUp(self):
        cache.clear()
        self.staff = User.objects.create_superuser("+998900000001", "a-long-staff-password")
        self.client.force_login(self.staff)
        owner = User.objects.create_user("+998901234567")
        self.family = create_family(owner, "Xalilovlar")

    def run_action(self, action):
        return self.client.post(
            "/admin/families/family/", {"action": action, "_selected_action": [str(self.family.pk)]}, follow=True
        )

    def test_give_premium_for_30_days_then_back_to_free(self):
        response = self.run_action("premium_30_days")
        self.assertContains(response, "Premium (30 days) given to 1 families.")
        self.assertEqual(services.current_plan(self.family.pk).code, "premium")
        subscription = Subscription.objects.get()
        self.assertEqual((subscription.source, subscription.created_by), ("admin", self.staff))

        response = self.run_action("back_to_free")
        self.assertContains(response, "1 families are on Free now")
        self.assertEqual(services.current_plan(self.family.pk).code, "free")

    def test_subscription_added_on_the_family_page_records_who_added_it(self):
        premium = Plan.objects.get(code="premium")
        page = f"/admin/families/family/{self.family.pk}/change/"
        data = {
            "name": "Xalilovlar", "timezone": "Asia/Tashkent", "created_by": str(self.family.created_by_id),
            "memberships-TOTAL_FORMS": "1", "memberships-INITIAL_FORMS": "1",
            "memberships-0-id": str(self.family.memberships.get().pk), "memberships-0-family": str(self.family.pk),
            "memberships-0-user": str(self.family.created_by_id), "memberships-0-role": "parent",
            "children-TOTAL_FORMS": "0", "children-INITIAL_FORMS": "0",
            "subscriptions-TOTAL_FORMS": "1", "subscriptions-INITIAL_FORMS": "0",
            "subscriptions-0-plan": str(premium.pk), "subscriptions-0-status": "active",
            "subscriptions-0-starts_at_0": timezone.now().strftime("%Y-%m-%d"), "subscriptions-0-starts_at_1": "00:00:00",
            "subscriptions-0-source": "promo", "subscriptions-0-note": "Pilot family",
        }
        response = self.client.post(page, data)
        self.assertEqual(response.status_code, 302, getattr(response, "context", None) and response.context.get("errors"))
        subscription = Subscription.objects.get()
        self.assertEqual((subscription.created_by, subscription.source), (self.staff, "promo"))
        self.assertEqual(services.current_plan(self.family.pk).code, "premium")

    def test_premium_with_no_end(self):
        self.run_action("premium_no_end")
        self.assertIsNone(Subscription.objects.get().ends_at)

    def test_family_page_and_search_by_phone(self):
        response = self.client.get("/admin/families/family/", {"q": "901234567"})
        self.assertContains(response, "Xalilovlar")
        self.assertContains(response, "Free")
        self.assertEqual(self.client.get(f"/admin/families/family/{self.family.pk}/change/").status_code, 200)

    def test_admin_pages_open(self):
        for url in ["/admin/billing/plan/", "/admin/billing/subscription/", "/admin/accounts/authsession/",
                    "/admin/families/device/", "/admin/activity/devicedailyusage/"]:
            self.assertEqual(self.client.get(url).status_code, 200, url)
