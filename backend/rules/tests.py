from families.models import Device
from tasks.tests import TaskTestCase

YOUTUBE = "com.google.android.youtube"
WHATSAPP = "com.whatsapp"


class ScreenRuleTests(TaskTestCase):
    def url(self):
        return f"/api/v1/children/{self.child_id}/screen-rule/"

    def test_defaults_and_change(self):
        rule = self.client.get(self.url()).data
        self.assertEqual((rule["daily_limit_minutes"], rule["task_bonus_enabled"], rule["version"]), (120, True, 1))
        changed = self.client.patch(self.url(), {"daily_limit_minutes": 90}, format="json").data
        self.assertEqual((changed["daily_limit_minutes"], changed["version"]), (90, 2))
        same = self.client.patch(self.url(), {"daily_limit_minutes": 90}, format="json").data
        self.assertEqual(same["version"], 2)  # nothing changed, the phone need not refetch

    def test_no_daily_limit(self):
        self.client.patch(self.url(), {"daily_limit_minutes": None}, format="json")
        rules = self.phone.get("/api/v1/device/rules/").data
        self.assertIsNone(rules["daily_limit_minutes"])
        self.assertIsNone(rules["limit_today_minutes"])

    def test_limits_are_checked(self):
        self.assertEqual(self.client.patch(self.url(), {"daily_limit_minutes": 2000}, format="json").status_code, 400)

    def test_lock_now(self):
        self.client.patch(self.url(), {"locked_until": "2030-01-01T10:00:00Z"}, format="json")
        self.assertEqual(self.phone.get("/api/v1/device/rules/").data["locked_until"], "2030-01-01T10:00:00Z")

    def test_guardian_only_looks(self):
        guardian = self.guardian()
        self.assertEqual(guardian.get(self.url()).status_code, 200)
        self.assertEqual(guardian.patch(self.url(), {"daily_limit_minutes": 10}, format="json").status_code, 403)
        self.assertEqual(self.other_adult().get(self.url()).status_code, 404)


class AppRuleTests(TaskTestCase):
    def url(self):
        return f"/api/v1/children/{self.child_id}/app-rules/"

    def put(self, items):
        return self.client.put(self.url(), items, format="json")

    def test_replace_the_list(self):
        response = self.put([
            {"package_name": YOUTUBE, "label": "YouTube", "mode": "blocked"},
            {"package_name": WHATSAPP, "label": "WhatsApp", "mode": "always"},
        ])
        self.assertEqual(response.status_code, 200, response.data)
        rules = self.phone.get("/api/v1/device/rules/").data
        self.assertEqual((rules["blocked_apps"], rules["always_allowed_apps"]), ([YOUTUBE], [WHATSAPP]))
        version = rules["version"]

        self.put([{"package_name": YOUTUBE, "label": "YouTube", "mode": "blocked"}])
        rules = self.phone.get("/api/v1/device/rules/").data
        self.assertEqual((rules["blocked_apps"], rules["always_allowed_apps"]), ([YOUTUBE], []))
        self.assertEqual(rules["version"], version + 1)

        self.put([{"package_name": YOUTUBE, "label": "YouTube", "mode": "blocked"}])
        self.assertEqual(self.phone.get("/api/v1/device/rules/").data["version"], version + 1)

    def test_duplicates_and_bad_modes_are_refused(self):
        twice = [{"package_name": YOUTUBE, "mode": "blocked"}, {"package_name": YOUTUBE, "mode": "always"}]
        self.assertEqual(self.put(twice).status_code, 400)
        self.assertEqual(self.put([{"package_name": YOUTUBE, "mode": "sometimes"}]).status_code, 400)

    def test_phone_gets_304_when_nothing_changed(self):
        first = self.phone.get("/api/v1/device/rules/")
        etag = first["ETag"]
        again = self.phone.get("/api/v1/device/rules/", HTTP_IF_NONE_MATCH=etag)
        self.assertEqual(again.status_code, 304)
        self.put([{"package_name": YOUTUBE, "mode": "blocked"}])
        changed = self.phone.get("/api/v1/device/rules/", HTTP_IF_NONE_MATCH=etag)
        self.assertEqual(changed.status_code, 200)
        self.assertNotEqual(changed["ETag"], etag)

    def test_installed_apps_with_their_rule(self):
        apps = [{"package": YOUTUBE, "label": "YouTube"}, {"package": "com.android.chrome", "label": "Chrome"}]
        self.assertEqual(self.phone.put("/api/v1/device/apps/", apps, format="json").status_code, 204)
        self.put([{"package_name": YOUTUBE, "label": "YouTube", "mode": "blocked"}])
        listing = self.client.get(f"/api/v1/children/{self.child_id}/apps/").data
        self.assertIsNotNone(listing["updated_at"])
        self.assertEqual(
            [(a["label"], a["mode"]) for a in listing["apps"]], [("Chrome", None), ("YouTube", "blocked")]
        )

    def test_disconnected_phone_apps_are_not_listed(self):
        self.phone.put("/api/v1/device/apps/", [{"package": YOUTUBE, "label": "YouTube"}], format="json")
        Device.objects.update(status=Device.Status.REVOKED)
        self.assertEqual(self.client.get(f"/api/v1/children/{self.child_id}/apps/").data["apps"], [])
