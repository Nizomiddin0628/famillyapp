from datetime import timedelta

from django.utils import timezone
from rest_framework.test import APIClient

from accounts.models import User
from accounts.tests import ApiTestCase

from .models import Child, Device, Family, Membership, PairingCode

OTHER_PHONE = "+998935556677"


class FamilyTestCase(ApiTestCase):
    def setUp(self):
        super().setUp()
        self.sign_in(full_name="Dilnoza")
        self.family_id = self.client.post("/api/v1/families/", {"name": "Xalilovlar"}, format="json").data["id"]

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

    def other_adult(self) -> APIClient:
        """A second signed-in adult who is not in the family."""
        user = User.objects.create_user(OTHER_PHONE)
        client = APIClient()
        client.force_authenticate(user)
        return client


class FamilyTests(FamilyTestCase):
    def test_creator_becomes_parent(self):
        families = self.client.get("/api/v1/families/").data
        self.assertEqual(len(families), 1)
        self.assertEqual(families[0]["name"], "Xalilovlar")
        self.assertEqual(families[0]["role"], "parent")
        self.assertEqual(families[0]["timezone"], "Asia/Tashkent")
        self.assertEqual([m["full_name"] for m in families[0]["members"]], ["Dilnoza"])

    def test_unknown_timezone_is_rejected(self):
        response = self.client.post("/api/v1/families/", {"name": "X", "timezone": "Mars/Olympus"}, format="json")
        self.assertEqual(response.status_code, 400)
        self.assertIn("timezone", response.data["fields"])

    def test_children_are_listed_with_pairing_state(self):
        child_id = self.add_child(birth_year=timezone.now().year - 9, avatar="avatar_3")
        children = self.client.get("/api/v1/families/").data[0]["children"]
        self.assertEqual(children, [
            {"id": child_id, "name": "Amir", "birth_year": timezone.now().year - 9, "avatar": "avatar_3",
             "is_paired": False, "last_seen_at": None}
        ])

    def test_child_can_be_renamed_and_removed(self):
        child_id = self.add_child()
        response = self.client.patch(f"/api/v1/children/{child_id}/", {"name": "Amirjon"}, format="json")
        self.assertEqual(response.data["name"], "Amirjon")
        self.assertEqual(self.client.delete(f"/api/v1/children/{child_id}/").status_code, 204)
        self.assertEqual(Child.objects.count(), 0)

    def test_adult_child_is_rejected(self):
        url = f"/api/v1/families/{self.family_id}/children/"
        response = self.client.post(url, {"name": "Katta", "birth_year": 1990}, format="json")
        self.assertEqual(response.status_code, 400)
        self.assertIn("birth_year", response.data["fields"])

    def test_outsider_sees_nothing(self):
        child_id = self.add_child()
        outsider = self.other_adult()
        self.assertEqual(outsider.get("/api/v1/families/").data, [])
        self.assertEqual(outsider.get(f"/api/v1/families/{self.family_id}/children/").status_code, 404)
        self.assertEqual(outsider.get(f"/api/v1/children/{child_id}/").status_code, 404)
        self.assertEqual(outsider.patch(f"/api/v1/children/{child_id}/", {"name": "X"}, format="json").status_code, 404)
        self.assertEqual(outsider.post(f"/api/v1/children/{child_id}/pairing-code/").status_code, 404)

    def test_guardian_can_look_but_not_change(self):
        child_id = self.add_child()
        guardian = self.other_adult()
        Membership.objects.create(
            family=Family.objects.get(), user=User.objects.get(phone=OTHER_PHONE), role=Membership.Role.GUARDIAN
        )
        self.assertEqual(guardian.get("/api/v1/families/").data[0]["role"], "guardian")
        self.assertEqual(guardian.get(f"/api/v1/children/{child_id}/").status_code, 200)
        url = f"/api/v1/families/{self.family_id}/children/"
        self.assertEqual(guardian.post(url, {"name": "Zarina"}, format="json").status_code, 403)
        self.assertEqual(guardian.delete(f"/api/v1/children/{child_id}/").status_code, 403)
        self.assertEqual(guardian.post(f"/api/v1/children/{child_id}/pairing-code/").status_code, 403)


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

    def test_pairing_connects_the_phone(self):
        response = self.pair(self.pairing_code(self.child_id))
        self.assertEqual(response.status_code, 201, response.data)
        self.assertEqual(response.data["child"]["name"], "Amir")
        self.assertEqual(response.data["family"]["name"], "Xalilovlar")
        self.assertEqual(response.data["device"]["model"], "Redmi 12")
        token = response.data["device_token"]
        self.assertNotIn(token, Device.objects.get().token_hash)  # only a hash is stored

        device = APIClient()
        device.credentials(HTTP_AUTHORIZATION=f"Device {token}")
        me = device.get("/api/v1/device/me/")
        self.assertEqual(me.status_code, 200)
        self.assertEqual(me.data["child"]["id"], self.child_id)

        child = self.client.get(f"/api/v1/children/{self.child_id}/").data
        self.assertTrue(child["is_paired"])
        self.assertIsNotNone(child["last_seen_at"])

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

    def test_wrong_code_is_rejected(self):
        code = self.pairing_code(self.child_id)
        wrong = "000000" if code != "000000" else "111111"
        self.assertEqual(self.pair(wrong).data["code"], "invalid_pairing_code")
        self.assertEqual(self.pair("12ab").data["code"], "validation_error")

    def test_guessing_codes_is_throttled(self):
        self.pairing_code(self.child_id)
        statuses = [self.pair("999999").status_code for _ in range(12)]
        self.assertEqual(statuses[:10], [400] * 10)
        self.assertEqual(statuses[10:], [429, 429])

    def test_throttle_counts_the_address_added_by_the_proxy(self):
        """A client-supplied X-Forwarded-For must not give a fresh allowance."""
        self.pairing_code(self.child_id)
        statuses = [
            APIClient().post("/api/v1/pair/", {"code": "999999"}, format="json",
                             HTTP_X_FORWARDED_FOR=f"10.0.0.{n}, 203.0.113.7").status_code
            for n in range(12)
        ]
        self.assertEqual(statuses[10:], [429, 429])

    def test_device_endpoints_need_a_device_token(self):
        self.assertEqual(APIClient().get("/api/v1/device/me/").status_code, 401)
        bad = APIClient()
        bad.credentials(HTTP_AUTHORIZATION="Device not-a-real-token")
        response = bad.get("/api/v1/device/me/")
        self.assertEqual(response.status_code, 401)
        self.assertEqual(response.data["code"], "device_not_paired")
        # A parent's token is not a device token, and the other way round.
        self.assertEqual(self.client.get("/api/v1/device/me/").status_code, 401)
        token = self.pair(self.pairing_code(self.child_id)).data["device_token"]
        device = APIClient()
        device.credentials(HTTP_AUTHORIZATION=f"Device {token}")
        self.assertEqual(device.get("/api/v1/families/").status_code, 401)

    def test_heartbeat_updates_the_device(self):
        token = self.pair(self.pairing_code(self.child_id)).data["device_token"]
        Device.objects.update(last_seen_at=timezone.now() - timedelta(hours=1))
        device = APIClient()
        device.credentials(HTTP_AUTHORIZATION=f"Device {token}")
        body = {"fcm_token": "fcm-abc", "app_version": "0.1.1"}
        response = device.post("/api/v1/device/heartbeat/", body, format="json")
        self.assertEqual(response.status_code, 200, response.data)
        saved = Device.objects.get()
        self.assertEqual((saved.fcm_token, saved.app_version, saved.model), ("fcm-abc", "0.1.1", "Redmi 12"))
        self.assertLess(timezone.now() - saved.last_seen_at, timedelta(seconds=5))

    def test_removing_the_child_unpairs_the_phone(self):
        token = self.pair(self.pairing_code(self.child_id)).data["device_token"]
        self.client.delete(f"/api/v1/children/{self.child_id}/")
        device = APIClient()
        device.credentials(HTTP_AUTHORIZATION=f"Device {token}")
        self.assertEqual(device.get("/api/v1/device/me/").status_code, 401)
