from datetime import timedelta
from io import StringIO
from unittest import mock

from django.core.management import call_command
from django.test import override_settings
from django.utils import timezone
from rest_framework.settings import api_settings
from rest_framework.test import APIClient

from accounts.models import AuthSession, PhoneCode, User
from accounts.tests import ApiTestCase
from activity.models import DeviceDailyUsage, LocationPoint
from billing import services as billing

from .models import Child, Device, Family, Membership, PairingCode

OTHER_PHONE = "+998935556677"


class FamilyTestCase(ApiTestCase):
    def setUp(self):
        super().setUp()
        self.sign_in(full_name="Dilnoza")
        self.family_id = self.client.post("/api/v1/families/", {"name": "Xalilovlar"}, format="json").data["id"]

    @property
    def family(self) -> Family:
        return Family.objects.get(pk=self.family_id)

    def add_child(self, name="Amir", **extra):
        url = f"/api/v1/families/{self.family_id}/children/"
        response = self.client.post(url, {"name": name, **extra}, format="json")
        self.assertEqual(response.status_code, 201, response.data)
        return response.data["id"]

    def pairing_code(self, child_id):
        response = self.client.post(f"/api/v1/children/{child_id}/pairing-code/")
        self.assertEqual(response.status_code, 201, response.data)
        return response.data["code"]

    def pair(self, code, **device):
        body = {"code": code, "manufacturer": "Xiaomi", "model": "Redmi 12", "os_version": "14", **device}
        return APIClient().post("/api/v1/pair/", body, format="json")

    def device_client(self, token) -> APIClient:
        client = APIClient()
        client.credentials(HTTP_AUTHORIZATION=f"Device {token}")
        return client

    def connect_phone(self, child_id, **device):
        """Pair and approve a phone; returns a client signed in as that phone."""
        response = self.pair(self.pairing_code(child_id), **device)
        self.assertEqual(response.status_code, 201, response.data)
        device_id = Device.objects.filter(status="pending").order_by("-created_at").first().pk
        self.assertEqual(self.client.post(f"/api/v1/devices/{device_id}/approve/").status_code, 200)
        return self.device_client(response.data["device_token"])

    def other_adult(self) -> APIClient:
        """A second signed-in adult who is not in the family."""
        user = User.objects.create_user(OTHER_PHONE)
        client = APIClient()
        client.force_authenticate(user)
        return client


class FamilyTests(FamilyTestCase):
    def test_creator_becomes_parent_on_the_free_plan(self):
        families = self.client.get("/api/v1/families/").data
        self.assertEqual(len(families), 1)
        family = families[0]
        self.assertEqual(family["name"], "Xalilovlar")
        self.assertEqual(family["role"], "parent")
        self.assertEqual(family["timezone"], "Asia/Tashkent")
        self.assertEqual([m["full_name"] for m in family["members"]], ["Dilnoza"])
        self.assertEqual(family["plan"]["code"], "free")
        self.assertIsNone(family["plan"]["ends_at"])
        self.assertEqual(family["plan"]["limits"]["children"], 1)
        self.assertFalse(family["plan"]["features"]["per_app_limits"])

    def test_an_adult_starts_one_family(self):
        again = self.client.post("/api/v1/families/", {"name": "Ikkinchi oila"}, format="json")
        self.assertEqual((again.status_code, again.data["code"]), (409, "family_exists"))
        self.assertEqual(again.data["family"], self.family_id)
        self.assertEqual(Family.objects.count(), 1)

    def test_a_guardian_elsewhere_may_start_a_family_of_her_own(self):
        grandma = User.objects.create_user(OTHER_PHONE, full_name="Buvi")
        Membership.objects.create(family=self.family, user=grandma, role="guardian")
        client = APIClient()
        client.force_authenticate(grandma)
        own = client.post("/api/v1/families/", {"name": "Buvining oilasi"}, format="json")
        self.assertEqual(own.status_code, 201, own.data)
        self.assertEqual(sorted(f["role"] for f in client.get("/api/v1/families/").data), ["guardian", "parent"])
        self.assertEqual(client.post("/api/v1/families/", {"name": "Yana"}, format="json").data["code"], "family_exists")

    def test_unknown_timezone_is_rejected(self):
        response = self.client.post("/api/v1/families/", {"name": "X", "timezone": "Mars/Olympus"}, format="json")
        self.assertEqual(response.status_code, 400)
        self.assertIn("timezone", response.data["fields"])

    def test_children_are_listed_with_pairing_state(self):
        child_id = self.add_child(birth_year=timezone.now().year - 9, avatar="avatar_3")
        children = self.client.get("/api/v1/families/").data[0]["children"]
        self.assertEqual(children, [
            {"id": child_id, "name": "Amir", "birth_year": timezone.now().year - 9, "avatar": "avatar_3",
             "points_balance": 0, "is_paired": False, "last_seen_at": None, "steps_goal": 6000, "run_goal_m": 2000,
         "weight_kg": None, "height_cm": None}
        ])

    def test_child_can_be_renamed_and_removed(self):
        child_id = self.add_child()
        response = self.client.patch(f"/api/v1/children/{child_id}/", {"name": "Amirjon"}, format="json")
        self.assertEqual(response.data["name"], "Amirjon")
        self.assertEqual(self.client.delete(f"/api/v1/children/{child_id}/").status_code, 204)
        self.assertEqual(Child.objects.count(), 0)

    def test_points_balance_cannot_be_set_by_the_app(self):
        child_id = self.add_child()
        self.client.patch(f"/api/v1/children/{child_id}/", {"points_balance": 9999}, format="json")
        self.assertEqual(Child.objects.get().points_balance, 0)

    def test_adult_child_is_rejected(self):
        url = f"/api/v1/families/{self.family_id}/children/"
        response = self.client.post(url, {"name": "Katta", "birth_year": 1990}, format="json")
        self.assertEqual(response.status_code, 400)
        self.assertIn("birth_year", response.data["fields"])

    def test_every_answer_names_the_api_level(self):
        from config.middleware import API_LEVEL

        self.assertEqual(self.client.get("/api/v1/me/")["X-Birga-Api"], str(API_LEVEL))

    def test_refused_field_says_why(self):
        """The apps word a refusal from its code: too long, empty, out of range."""
        url = f"/api/v1/families/{self.family_id}/children/"
        response = self.client.post(url, {"name": "A" * 61, "steps_goal": 10}, format="json")
        self.assertEqual(response.status_code, 400)
        self.assertEqual(response.data["problems"], {"name": "max_length", "steps_goal": "min_value"})

    def test_outsider_sees_nothing(self):
        child_id = self.add_child()
        outsider = self.other_adult()
        self.assertEqual(outsider.get("/api/v1/families/").data, [])
        self.assertEqual(outsider.get(f"/api/v1/families/{self.family_id}/children/").status_code, 404)
        self.assertEqual(outsider.get(f"/api/v1/children/{child_id}/").status_code, 404)
        self.assertEqual(outsider.patch(f"/api/v1/children/{child_id}/", {"name": "X"}, format="json").status_code, 404)
        self.assertEqual(outsider.post(f"/api/v1/children/{child_id}/pairing-code/").status_code, 404)
        self.assertEqual(outsider.get(f"/api/v1/children/{child_id}/devices/").status_code, 404)

    def test_guardian_can_look_but_not_change(self):
        child_id = self.add_child()
        guardian = self.other_adult()
        Membership.objects.create(family=self.family, user=User.objects.get(phone=OTHER_PHONE), role=Membership.Role.GUARDIAN)
        self.assertEqual(guardian.get("/api/v1/families/").data[0]["role"], "guardian")
        self.assertEqual(guardian.get(f"/api/v1/children/{child_id}/").status_code, 200)
        url = f"/api/v1/families/{self.family_id}/children/"
        self.assertEqual(guardian.post(url, {"name": "Zarina"}, format="json").status_code, 403)
        self.assertEqual(guardian.delete(f"/api/v1/children/{child_id}/").status_code, 403)
        self.assertEqual(guardian.post(f"/api/v1/children/{child_id}/pairing-code/").status_code, 403)

    def test_family_list_query_count_does_not_grow_with_children(self):
        self.add_child()
        billing.grant(self.family, "premium", None)
        for name in ["Zarina", "Bobur", "Malika"]:
            self.add_child(name)
        self.client.get("/api/v1/families/")  # warm the plan cache
        with self.assertNumQueries(6):  # user, families, memberships, their users, children, devices
            response = self.client.get("/api/v1/families/")
        self.assertEqual(len(response.data[0]["children"]), 4)


class PlanLimitTests(FamilyTestCase):
    def test_free_plan_allows_one_child(self):
        self.add_child()
        response = self.client.post(f"/api/v1/families/{self.family_id}/children/", {"name": "Zarina"}, format="json")
        self.assertEqual(response.status_code, 403)
        self.assertEqual(response.data["code"], "plan_limit")
        self.assertEqual((response.data["limit"], response.data["allowed"], response.data["plan"]), ("children", 1, "free"))

    def test_premium_allows_more_children_and_ending_it_stops_new_ones(self):
        self.add_child()
        billing.grant(self.family, "premium", 30)
        self.add_child("Zarina")
        plan = self.client.get("/api/v1/families/").data[0]["plan"]
        self.assertEqual(plan["code"], "premium")
        self.assertIsNone(plan["limits"]["children"])
        self.assertIsNotNone(plan["ends_at"])

        billing.end_paid_plans(self.family)
        response = self.client.post(f"/api/v1/families/{self.family_id}/children/", {"name": "Bobur"}, format="json")
        self.assertEqual(response.data["code"], "plan_limit")
        self.assertEqual(Child.objects.count(), 2)  # children made on Premium stay

    def test_safety_cap_holds_on_an_unlimited_plan(self):
        billing.grant(self.family, "premium", None)
        with override_settings(MAX_CHILDREN_PER_FAMILY=2):
            self.add_child()
            self.add_child("Zarina")
            response = self.client.post(f"/api/v1/families/{self.family_id}/children/", {"name": "B"}, format="json")
        self.assertEqual((response.data["code"], response.data["allowed"]), ("plan_limit", 2))

    def test_free_plan_allows_one_phone_per_child(self):
        child_id = self.add_child()
        self.connect_phone(child_id)
        self.pair(self.pairing_code(child_id), model="Galaxy A15")
        second = Device.objects.get(status="pending")
        response = self.client.post(f"/api/v1/devices/{second.pk}/approve/")
        self.assertEqual(response.status_code, 403)
        self.assertEqual(response.data["limit"], "devices_per_child")
        billing.grant(self.family, "premium", 30)
        self.assertEqual(self.client.post(f"/api/v1/devices/{second.pk}/approve/").status_code, 200)


class PairingTests(FamilyTestCase):
    def setUp(self):
        super().setUp()
        self.child_id = self.add_child()

    def test_code_is_six_digits_and_lasts_ten_minutes(self):
        response = self.client.post(f"/api/v1/children/{self.child_id}/pairing-code/")
        self.assertRegex(response.data["code"], r"^\d{6}$")
        self.assertEqual(response.data["expires_in"], 600)
        left = PairingCode.objects.get().expires_at - timezone.now()
        self.assertTrue(timedelta(minutes=9) < left <= timedelta(minutes=10))

    def test_phone_waits_for_approval_and_sees_nothing_until_then(self):
        response = self.pair(self.pairing_code(self.child_id))
        self.assertEqual(response.status_code, 201, response.data)
        self.assertEqual(response.data["status"], "pending")
        self.assertNotIn("child", response.data)
        token = response.data["device_token"]
        self.assertNotIn(token, Device.objects.get().token_hash)  # only a hash is stored

        phone = self.device_client(token)
        me = phone.get("/api/v1/device/me/").data
        self.assertEqual((me["status"], me["child"], me["family"], me["device"]), ("pending", None, None, None))
        response = phone.post("/api/v1/device/heartbeat/", {}, format="json")
        self.assertEqual((response.status_code, response.data["code"]), (403, "device_pending"))
        self.assertFalse(self.client.get(f"/api/v1/children/{self.child_id}/").data["is_paired"])

    def test_parent_sees_the_waiting_phone_and_approves_it(self):
        token = self.pair(self.pairing_code(self.child_id)).data["device_token"]
        devices = self.client.get(f"/api/v1/children/{self.child_id}/devices/").data
        self.assertEqual([(d["status"], d["model"]) for d in devices], [("pending", "Redmi 12")])

        response = self.client.post(f"/api/v1/devices/{devices[0]['id']}/approve/")
        self.assertEqual(response.status_code, 200)
        self.assertEqual(response.data["status"], "active")

        me = self.device_client(token).get("/api/v1/device/me/").data
        self.assertEqual(me["status"], "active")
        self.assertEqual(me["child"]["name"], "Amir")
        self.assertEqual(me["family"]["name"], "Xalilovlar")
        child = self.client.get(f"/api/v1/children/{self.child_id}/").data
        self.assertTrue(child["is_paired"])
        self.assertIsNotNone(child["last_seen_at"])

    def test_guardian_cannot_approve(self):
        self.pair(self.pairing_code(self.child_id))
        guardian = self.other_adult()
        Membership.objects.create(family=self.family, user=User.objects.get(phone=OTHER_PHONE), role=Membership.Role.GUARDIAN)
        device = Device.objects.get()
        self.assertEqual(guardian.post(f"/api/v1/devices/{device.pk}/approve/").status_code, 403)
        self.assertEqual(self.other_adult_outsider().post(f"/api/v1/devices/{device.pk}/approve/").status_code, 404)

    def other_adult_outsider(self) -> APIClient:
        client = APIClient()
        client.force_authenticate(User.objects.create_user("+998971112233"))
        return client

    def test_waiting_too_long_needs_a_new_code(self):
        token = self.pair(self.pairing_code(self.child_id)).data["device_token"]
        Device.objects.update(created_at=timezone.now() - timedelta(minutes=16))
        device = Device.objects.get()
        self.assertEqual(self.client.post(f"/api/v1/devices/{device.pk}/approve/").data["code"], "pairing_expired")
        self.assertEqual(self.device_client(token).get("/api/v1/device/me/").status_code, 401)
        self.assertEqual(self.client.get(f"/api/v1/children/{self.child_id}/devices/").data, [])

    def test_parent_can_refuse_or_disconnect_a_phone(self):
        phone = self.connect_phone(self.child_id)
        device = Device.objects.get()
        self.assertEqual(self.client.delete(f"/api/v1/devices/{device.pk}/").status_code, 204)
        self.assertEqual(phone.get("/api/v1/device/me/").status_code, 401)
        self.assertEqual(self.client.post(f"/api/v1/devices/{device.pk}/approve/").data["code"], "device_revoked")
        self.assertFalse(self.client.get(f"/api/v1/children/{self.child_id}/").data["is_paired"])

    def test_code_works_once(self):
        code = self.pairing_code(self.child_id)
        self.assertEqual(self.pair(code).status_code, 201)
        response = self.pair(code)
        self.assertEqual(response.status_code, 400)
        self.assertEqual(response.data["code"], "invalid_pairing_code")
        self.assertEqual(Device.objects.count(), 1)

    def test_expired_code_is_rejected(self):
        code = self.pairing_code(self.child_id)
        PairingCode.objects.update(expires_at=timezone.now() - timedelta(seconds=1))
        self.assertEqual(self.pair(code).data["code"], "invalid_pairing_code")

    def test_new_code_cancels_the_old_one(self):
        old = self.pairing_code(self.child_id)
        new = self.pairing_code(self.child_id)
        self.assertEqual(self.pair(old).status_code, 400)
        self.assertEqual(self.pair(new).status_code, 201)

    def test_two_open_codes_never_share_digits(self):
        """When the random digits are taken by another open code, a different code is issued."""
        other_child = Child.objects.create(family=self.family, name="Zarina")
        with mock.patch("families.services.secrets.randbelow", side_effect=[123456, 123456, 654321]):
            first = self.pairing_code(self.child_id)
            second = self.pairing_code(other_child.pk)
        self.assertEqual((first, second), ("123456", "654321"))

    def test_digits_of_an_expired_code_come_free(self):
        other_child = Child.objects.create(family=self.family, name="Zarina")
        with mock.patch("families.services.secrets.randbelow", side_effect=[123456, 123456, 123456]):
            self.pairing_code(self.child_id)
            PairingCode.objects.update(expires_at=timezone.now() - timedelta(seconds=1))
            self.assertEqual(self.pairing_code(other_child.pk), "123456")
        self.assertEqual(PairingCode.objects.filter(closed_at__isnull=True).count(), 1)

    def test_wrong_code_is_rejected(self):
        code = self.pairing_code(self.child_id)
        wrong = "000000" if code != "000000" else "111111"
        self.assertEqual(self.pair(wrong).data["code"], "invalid_pairing_code")
        self.assertEqual(self.pair("12ab").data["code"], "validation_error")

    def test_guessing_codes_is_throttled(self):
        rate = int(api_settings.DEFAULT_THROTTLE_RATES["pair"].split("/")[0])
        statuses = [self.pair("999999").status_code for _ in range(rate + 2)]
        self.assertEqual(statuses[:rate], [400] * rate)
        self.assertEqual(statuses[rate:], [429, 429])

    def test_throttle_counts_the_address_added_by_the_proxy(self):
        """A client-supplied X-Forwarded-For must not give a fresh allowance."""
        rate = int(api_settings.DEFAULT_THROTTLE_RATES["pair"].split("/")[0])
        statuses = [
            APIClient().post("/api/v1/pair/", {"code": "999999"}, format="json",
                             HTTP_X_FORWARDED_FOR=f"10.0.{n // 250}.{n % 250}, 203.0.113.7").status_code
            for n in range(rate + 2)
        ]
        self.assertEqual(statuses[rate:], [429, 429])

    def test_device_endpoints_need_a_device_token(self):
        self.assertEqual(APIClient().get("/api/v1/device/me/").status_code, 401)
        response = self.device_client("not-a-real-token").get("/api/v1/device/me/")
        self.assertEqual(response.status_code, 401)
        self.assertEqual(response.data["code"], "device_not_paired")
        # A parent's token is not a device token, and the other way round.
        self.assertEqual(self.client.get("/api/v1/device/me/").status_code, 401)
        phone = self.connect_phone(self.child_id)
        self.assertEqual(phone.get("/api/v1/families/").status_code, 401)

    def test_heartbeat_saves_changes_at_once_and_otherwise_writes_rarely(self):
        phone = self.connect_phone(self.child_id)
        device = Device.objects.get()
        hour_ago = timezone.now() - timedelta(hours=1)
        Device.objects.update(last_seen_at=hour_ago)

        phone.post("/api/v1/device/heartbeat/", {"fcm_token": "fcm-abc", "app_version": "0.1.1"}, format="json")
        device.refresh_from_db()
        self.assertEqual((device.fcm_token, device.app_version, device.model), ("fcm-abc", "0.1.1", "Redmi 12"))
        first_seen = device.last_seen_at
        self.assertLess(timezone.now() - first_seen, timedelta(seconds=5))

        # Nothing new a moment later: no write at all.
        with self.assertNumQueries(1):  # only the token lookup
            response = phone.post("/api/v1/device/heartbeat/", {"fcm_token": "fcm-abc"}, format="json")
        self.assertEqual(response.status_code, 200)
        device.refresh_from_db()
        self.assertEqual(device.last_seen_at, first_seen)

        # A new push token is written even right away.
        phone.post("/api/v1/device/heartbeat/", {"fcm_token": "fcm-new"}, format="json")
        device.refresh_from_db()
        self.assertEqual(device.fcm_token, "fcm-new")

    def test_removing_the_child_disconnects_the_phone(self):
        phone = self.connect_phone(self.child_id)
        self.client.delete(f"/api/v1/children/{self.child_id}/")
        self.assertEqual(phone.get("/api/v1/device/me/").status_code, 401)


class CleanupTests(FamilyTestCase):
    def test_cleanup_removes_only_what_is_no_longer_needed(self):
        child_id = self.add_child()
        child = Child.objects.get(pk=child_id)
        now = timezone.now()

        self.pair(self.pairing_code(child_id))  # a phone left waiting
        Device.objects.update(created_at=now - timedelta(hours=1))
        stale_code = PairingCode.objects.create(child=child, code="111111", created_by=User.objects.first(),
                                                expires_at=now - timedelta(minutes=1))
        PhoneCode.objects.update(created_at=now - timedelta(days=2))
        connected = self.connect_phone(child_id)  # noqa: F841  (kept: must survive)
        active = Device.objects.get(status="active")
        LocationPoint.objects.create(device=active, child=child, latitude=41.3, longitude=69.2, recorded_at=now - timedelta(days=31))
        LocationPoint.objects.create(device=active, child=child, latitude=41.3, longitude=69.2, recorded_at=now)
        DeviceDailyUsage.objects.create(device=active, child=child, date=(now - timedelta(days=200)).date(), total_seconds=60)
        DeviceDailyUsage.objects.create(device=active, child=child, date=now.date(), total_seconds=60)
        AuthSession.objects.create(user=User.objects.first(), revoked_at=now - timedelta(days=40))

        out = StringIO()
        call_command("cleanup", stdout=out)

        self.assertEqual(PhoneCode.objects.count(), 0)
        stale_code.refresh_from_db()
        self.assertIsNotNone(stale_code.closed_at)
        self.assertEqual(list(Device.objects.order_by("status").values_list("status", flat=True)), ["active", "revoked"])
        self.assertEqual(LocationPoint.objects.count(), 1)
        self.assertEqual(DeviceDailyUsage.objects.count(), 1)
        self.assertEqual(AuthSession.objects.filter(revoked_at__isnull=False).count(), 0)
        self.assertEqual(AuthSession.objects.count(), 1)  # the live sign-in stays
        self.assertIn("old locations deleted: 1", out.getvalue())
