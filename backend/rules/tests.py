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


from datetime import timedelta  # noqa: E402

from django.utils import timezone  # noqa: E402

from billing import services as billing  # noqa: E402
from common.dates import family_today  # noqa: E402

ROBLOX = "com.roblox.client"
MATH = "com.photomath"


class AppLimitTests(TaskTestCase):
    def url(self):
        return f"/api/v1/children/{self.child_id}/app-rules/"

    def put(self, items):
        return self.client.put(self.url(), items, format="json")

    def test_a_limit_of_its_own_needs_premium(self):
        response = self.put([{"package_name": ROBLOX, "label": "Roblox", "mode": "limited", "daily_minutes": 30}])
        self.assertEqual(response.status_code, 403)
        self.assertEqual((response.data["code"], response.data["limit"]), ("plan_limit", "per_app_limits"))

        billing.grant(self.family, "premium", 30)
        response = self.put([{"package_name": ROBLOX, "label": "Roblox", "mode": "limited", "daily_minutes": 30}])
        self.assertEqual(response.status_code, 200, response.data)
        self.assertEqual(self.phone.get("/api/v1/device/rules/").data["app_limits"], {ROBLOX: 30})

    def test_limit_needs_minutes_and_other_modes_drop_them(self):
        billing.grant(self.family, "premium", 30)
        self.assertEqual(self.put([{"package_name": ROBLOX, "mode": "limited"}]).status_code, 400)
        self.assertEqual(self.put([{"package_name": ROBLOX, "mode": "limited", "daily_minutes": 2000}]).status_code, 400)
        saved = self.put([{"package_name": ROBLOX, "mode": "blocked", "daily_minutes": 30}]).data
        self.assertIsNone(saved[0]["daily_minutes"])

    def test_limits_stop_when_premium_ends(self):
        billing.grant(self.family, "premium", 30)
        self.put([{"package_name": ROBLOX, "mode": "limited", "daily_minutes": 45}])
        billing.end_paid_plans(self.family)
        self.assertEqual(self.phone.get("/api/v1/device/rules/").data["app_limits"], {})
        # Keeping the same limit is not a new one: the parent can still change other apps.
        response = self.put([
            {"package_name": ROBLOX, "mode": "limited", "daily_minutes": 45},
            {"package_name": YOUTUBE, "mode": "blocked"},
        ])
        self.assertEqual(response.status_code, 200, response.data)

    def test_normal_app_is_kept_only_for_its_subject(self):
        saved = self.put([
            {"package_name": MATH, "label": "Photomath", "mode": "normal", "subject": " Matematika "},
            {"package_name": WHATSAPP, "mode": "normal"},
        ]).data
        self.assertEqual([(a["package_name"], a["subject"]) for a in saved], [(MATH, "Matematika")])

    def test_listing_shows_limit_subject_and_time_today(self):
        billing.grant(self.family, "premium", 30)
        self.phone.put("/api/v1/device/apps/", [{"package": ROBLOX, "label": "Roblox"}], format="json")
        today = family_today(self.family).isoformat()
        self.phone.put(
            "/api/v1/device/usage/", {"date": today, "total_seconds": 600, "apps": {ROBLOX: 600}}, format="json"
        )
        self.put([{"package_name": ROBLOX, "label": "Roblox", "mode": "limited", "daily_minutes": 30, "subject": ""}])
        app = self.client.get(f"/api/v1/children/{self.child_id}/apps/").data["apps"][0]
        self.assertEqual(
            (app["mode"], app["daily_minutes"], app["subject"], app["seconds_today"]), ("limited", 30, "", 600)
        )


class AllowedItemTests(TaskTestCase):
    def url(self):
        return f"/api/v1/children/{self.child_id}/allowed/"

    def put(self, items):
        return self.client.put(self.url(), items, format="json")

    def test_sites_are_free_and_cleaned(self):
        response = self.put([
            {"kind": "site", "ref": "https://www.Kitob.uz/kitoblar?page=2", "subject": "Ona tili"},
            {"kind": "site", "ref": "ziyonet.uz"},
        ])
        self.assertEqual(response.status_code, 200, response.data)
        self.assertEqual(
            [(i["ref"], i["title"], i["subject"]) for i in response.data],
            # Listed by subject: the ones with none first, then each subject's.
            [("ziyonet.uz", "ziyonet.uz", ""), ("kitob.uz", "kitob.uz", "Ona tili")],
        )
        rules = self.phone.get("/api/v1/device/rules/").data
        self.assertEqual([s["ref"] for s in rules["allowed_sites"]], ["ziyonet.uz", "kitob.uz"])
        self.assertEqual(rules["allowed_videos"], [])

    def test_bad_addresses_and_twins_are_refused(self):
        self.assertEqual(self.put([{"kind": "site", "ref": "not a site"}]).status_code, 400)
        self.assertEqual(self.put([{"kind": "site", "ref": "localhost"}]).status_code, 400)
        twins = [{"kind": "site", "ref": "kitob.uz"}, {"kind": "site", "ref": "https://kitob.uz/"}]
        self.assertEqual(self.put(twins).status_code, 400)
        billing.grant(self.family, "premium", 30)
        self.assertEqual(self.put([{"kind": "video", "ref": "too-short"}]).status_code, 400)
        self.assertEqual(self.put([{"kind": "channel", "ref": "PL1234567890abcdef"}]).status_code, 400)

    def test_videos_need_premium(self):
        video = {"kind": "video", "ref": "dQw4w9WgXcQ", "title": "Sanash 1 dan 10 gacha", "subject": "Matematika"}
        response = self.put([video])
        self.assertEqual((response.status_code, response.data["limit"]), (403, "youtube_whitelist"))
        billing.grant(self.family, "premium", 30)
        channel = {"kind": "channel", "ref": "UC" + "a" * 22, "title": "Bolajon"}
        self.assertEqual(self.put([video, channel]).status_code, 200)
        rules = self.phone.get("/api/v1/device/rules/").data
        self.assertEqual([v["ref"] for v in rules["allowed_videos"]], ["UC" + "a" * 22, "dQw4w9WgXcQ"])
        billing.end_paid_plans(self.family)
        self.assertEqual(self.phone.get("/api/v1/device/rules/").data["allowed_videos"], [])

    def test_guardian_cannot_change(self):
        self.assertEqual(self.guardian().put(self.url(), [{"kind": "site", "ref": "kitob.uz"}], format="json").status_code, 403)


class SafeWebAndStudyTests(TaskTestCase):
    def rule(self, body):
        return self.client.patch(f"/api/v1/children/{self.child_id}/screen-rule/", body, format="json")

    def test_filters_reach_the_phone(self):
        before = self.phone.get("/api/v1/device/rules/").data
        self.assertEqual((before["web_filter"], before["youtube_filter"]), (False, False))
        changed = self.rule({"web_filter": True, "youtube_filter": True}).data
        self.assertEqual(changed["version"], before["version"] + 1)
        rules = self.phone.get("/api/v1/device/rules/").data
        self.assertEqual((rules["web_filter"], rules["youtube_filter"]), (True, True))

    def test_study_time_opens_only_that_subject(self):
        self.client.put(f"/api/v1/children/{self.child_id}/app-rules/", [
            {"package_name": MATH, "mode": "always", "subject": "Matematika"},
            {"package_name": "com.duolingo", "mode": "normal", "subject": "Ingliz tili"},
            {"package_name": YOUTUBE, "mode": "blocked", "subject": "Matematika"},
        ], format="json")
        until = (timezone.now() + timedelta(hours=1)).isoformat()
        self.assertEqual(self.rule({"study_subject": "matematika", "study_until": until}).status_code, 200)
        rules = self.phone.get("/api/v1/device/rules/").data
        self.assertEqual((rules["study_subject"], rules["study_apps"]), ("matematika", [MATH]))
        self.assertIsNotNone(rules["study_until"])

        self.rule({"study_subject": "", "study_until": until})
        self.assertEqual(self.phone.get("/api/v1/device/rules/").data["study_apps"], ["com.duolingo", MATH])

        self.rule({"study_until": (timezone.now() - timedelta(minutes=1)).isoformat()})
        rules = self.phone.get("/api/v1/device/rules/").data
        self.assertEqual((rules["study_until"], rules["study_apps"]), (None, []))
