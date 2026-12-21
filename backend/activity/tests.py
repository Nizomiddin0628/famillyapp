from datetime import timedelta

from tasks.tests import TaskTestCase

from .models import DeviceDailyUsage

YOUTUBE = "com.google.android.youtube"
WHATSAPP = "com.whatsapp"


class UsageTests(TaskTestCase):
    def send(self, day, total, apps, client=None):
        body = {"date": day.isoformat(), "total_seconds": total, "apps": apps}
        return (client or self.phone).put("/api/v1/device/usage/", body, format="json")

    def test_phone_sends_and_parent_reads(self):
        self.phone.put("/api/v1/device/apps/", [{"package": YOUTUBE, "label": "YouTube"}], format="json")
        self.assertEqual(self.send(self.today, 600, {YOUTUBE: 500, WHATSAPP: 100}).status_code, 204)
        self.assertEqual(self.send(self.today, 900, {YOUTUBE: 700, WHATSAPP: 200}).status_code, 204)  # replaces
        self.assertEqual(DeviceDailyUsage.objects.count(), 1)
        usage = self.client.get(f"/api/v1/children/{self.child_id}/usage/").data
        self.assertEqual(usage["total_seconds"], 900)
        self.assertEqual(
            [(a["label"], a["seconds"]) for a in usage["apps"]], [("YouTube", 700), (WHATSAPP, 200)]
        )

    def test_only_the_last_week(self):
        self.assertEqual(self.send(self.today - timedelta(days=8), 10, {}).data["code"], "invalid_date")
        self.assertEqual(self.send(self.today - timedelta(days=7), 10, {}).status_code, 204)
        yesterday = self.client.get(
            f"/api/v1/children/{self.child_id}/usage/", {"date": (self.today - timedelta(days=7)).isoformat()}
        ).data
        self.assertEqual(yesterday["total_seconds"], 10)

    def test_numbers_are_checked(self):
        self.assertEqual(self.send(self.today, 90000, {}).status_code, 400)
        self.assertEqual(self.send(self.today, 10, {YOUTUBE: -1}).status_code, 400)

    def test_stranger_cannot_read(self):
        self.assertEqual(self.other_adult().get(f"/api/v1/children/{self.child_id}/usage/").status_code, 404)


from io import StringIO  # noqa: E402

from django.core.management import call_command  # noqa: E402
from django.utils import timezone  # noqa: E402

from billing import services as billing  # noqa: E402
from common.dates import family_today  # noqa: E402
from families.models import Device  # noqa: E402
from push.tests import PushTestCase  # noqa: E402

from .models import Alert, LocationPoint  # noqa: E402


class LocationTests(PushTestCase):
    def send_points(self, *minutes_ago):
        now = timezone.now()
        points = [
            {"latitude": 41.311081 + i / 1000, "longitude": 69.240562, "accuracy_m": 12, "battery_percent": 80,
             "recorded_at": (now - timedelta(minutes=m)).isoformat()}
            for i, m in enumerate(minutes_ago)
        ]
        return self.phone.post("/api/v1/device/locations/", {"points": points}, format="json")

    def test_last_location(self):
        self.assertIsNone(self.client.get(f"/api/v1/children/{self.child_id}/location/").data["location"])
        self.assertEqual(self.send_points(30, 5, 10).status_code, 204)
        location = self.client.get(f"/api/v1/children/{self.child_id}/location/").data["location"]
        self.assertAlmostEqual(location["latitude"], 41.312081, places=6)  # the one taken 5 minutes ago
        self.assertEqual((location["battery_percent"], location["is_sos"]), (80, False))

    def test_points_sent_again_are_stored_once(self):
        """The phone keeps its points until the server answers; after a lost answer it sends them again."""
        now = timezone.now().replace(microsecond=0)
        points = [{"latitude": 41.3, "longitude": 69.2, "recorded_at": (now - timedelta(minutes=m)).isoformat()} for m in (15, 5)]
        twice_in_one = points + [points[0]]
        self.assertEqual(self.phone.post("/api/v1/device/locations/", {"points": twice_in_one}, format="json").status_code, 204)
        self.assertEqual(self.phone.post("/api/v1/device/locations/", {"points": points}, format="json").status_code, 204)
        self.assertEqual(LocationPoint.objects.count(), 2)

    def test_points_too_old_or_from_the_future_are_dropped(self):
        now = timezone.now()
        far = [{"latitude": 1, "longitude": 1, "recorded_at": (now + timedelta(hours=2)).isoformat()},
               {"latitude": 1, "longitude": 1, "recorded_at": (now - timedelta(days=9)).isoformat()}]
        self.phone.post("/api/v1/device/locations/", {"points": far}, format="json")
        self.assertEqual(LocationPoint.objects.count(), 0)
        bad = [{"latitude": 95, "longitude": 1, "recorded_at": now.isoformat()}]
        self.assertEqual(self.phone.post("/api/v1/device/locations/", {"points": bad}, format="json").status_code, 400)

    def test_route_of_the_day_needs_premium(self):
        # Two points a minute apart, asked for by their own day: run just after midnight, "today"
        # would be a new day with no points yet.
        self.send_points(2, 1)
        url = f"/api/v1/children/{self.child_id}/locations/"
        refused = self.client.get(url)
        self.assertEqual((refused.status_code, refused.data["code"], refused.data["allowed"]), (403, "plan_limit", 0))
        billing.grant(self.family, "premium", 30)
        on = family_today(self.family, timezone.now() - timedelta(minutes=2)).isoformat()
        day = self.client.get(url, {"date": on}).data
        self.assertEqual(len(day["points"]), 2)
        too_old = self.client.get(url, {"date": (self.today - timedelta(days=30)).isoformat()})
        self.assertEqual(too_old.status_code, 403)

    def test_update_now_asks_the_phone_once_per_half_minute(self):
        self.phone_token()
        with self.captureOnCommitCallbacks(execute=True):
            first = self.client.post(f"/api/v1/children/{self.child_id}/locate/")
            second = self.client.post(f"/api/v1/children/{self.child_id}/locate/")
        self.assertEqual((first.status_code, first.data["requested"], second.data["requested"]), (202, True, False))
        [message] = self.pushes("locate_now")
        self.assertTrue(message.high_priority)

    def test_update_now_reaches_a_phone_without_push(self):
        self.phone_token()
        self.assertNotIn("X-Locate", self.phone.get("/api/v1/device/rules/"))
        self.client.post(f"/api/v1/children/{self.child_id}/locate/")
        rules = self.phone.get("/api/v1/device/rules/")
        asked = rules["X-Locate"]
        self.assertTrue(asked)
        # A 304 carries it too, and so does the heartbeat: the phone answers the number once.
        again = self.phone.get("/api/v1/device/rules/", HTTP_IF_NONE_MATCH=rules["ETag"])
        self.assertEqual((again.status_code, again["X-Locate"]), (304, asked))
        beat = self.phone.post("/api/v1/device/heartbeat/", {"app_version": "0.11"}, format="json")
        self.assertEqual(beat["X-Locate"], asked)
        # Pressed again within half a minute: the same ask, not a new one.
        self.client.post(f"/api/v1/children/{self.child_id}/locate/")
        self.assertEqual(self.phone.get("/api/v1/device/rules/")["X-Locate"], asked)

    def test_stranger_cannot_see_the_location(self):
        self.send_points(1)
        self.assertEqual(self.other_adult().get(f"/api/v1/children/{self.child_id}/location/").status_code, 404)


class SosTests(PushTestCase):
    def test_sos_reaches_every_adult_once(self):
        self.register_token()
        guardian = self.guardian()
        body = {"latitude": "41.3", "longitude": "69.2", "battery_percent": 15}
        with self.captureOnCommitCallbacks(execute=True):
            self.assertEqual(self.phone.post("/api/v1/device/sos/", body, format="json").status_code, 201)
            self.phone.post("/api/v1/device/sos/", body, format="json")  # pressed again
        [message] = self.pushes("sos")
        self.assertTrue(message.high_priority)
        self.assertEqual((message.title, message.channel), ("SOS: Amir", "sos"))
        self.assertEqual(LocationPoint.objects.filter(is_sos=True).count(), 2)  # both locations kept
        self.assertEqual(Alert.objects.filter(kind="sos").count(), 1)
        feed = guardian.get(f"/api/v1/families/{self.family_id}/alerts/").data
        self.assertEqual((feed["unseen_count"], feed["alerts"][0]["kind"]), (1, "sos"))

    def test_sos_also_goes_to_linked_telegram_chats(self):
        from unittest import mock

        from django.test import override_settings

        from tgbot.models import TelegramLink

        TelegramLink.objects.create(user=self.family.memberships.get().user, chat_id=555)
        with override_settings(TELEGRAM_BOT_TOKEN="test"), mock.patch("tgbot.client.call", return_value={}) as call:
            with self.captureOnCommitCallbacks(execute=True):
                self.phone.post("/api/v1/device/sos/", {"latitude": "41.3", "longitude": "69.2"}, format="json")
                self.phone.post("/api/v1/device/sos/", {"latitude": "41.3", "longitude": "69.2"}, format="json")
            [(method, payload)] = [c.args for c in call.call_args_list]
        self.assertEqual((method, payload["chat_id"]), ("sendMessage", 555))
        self.assertIn("<b>Amir</b>", payload["text"])
        self.assertIn("https://maps.google.com/?q=41.3,69.2", payload["text"])

    def test_sos_without_location_still_goes_out(self):
        self.assertEqual(self.phone.post("/api/v1/device/sos/", {}, format="json").status_code, 201)
        self.assertEqual(Alert.objects.get().data, {"has_location": False})
        self.assertEqual(self.phone.post("/api/v1/device/sos/", {"latitude": "41.3"}, format="json").status_code, 400)

    def test_phone_reports_weakened_protection(self):
        self.register_token()
        with self.captureOnCommitCallbacks(execute=True):
            self.phone.post("/api/v1/device/alerts/", {"kind": "protection_off", "detail": "usage_access"}, format="json")
            self.phone.post("/api/v1/device/alerts/", {"kind": "protection_off", "detail": "usage_access"}, format="json")
            self.phone.post("/api/v1/device/alerts/", {"kind": "uninstall_attempt"}, format="json")
        self.assertEqual([m.data["kind"] for m in self.pushes()], ["protection_off", "uninstall_attempt"])
        self.assertEqual(Alert.objects.count(), 2)

    def test_location_off_is_said_in_plain_words(self):
        self.register_token()
        with self.captureOnCommitCallbacks(execute=True):
            self.phone.post("/api/v1/device/alerts/", {"kind": "protection_off", "detail": "location"}, format="json")
        pushes = self.pushes()
        self.assertEqual([m.data["kind"] for m in pushes], ["location_off"])
        self.assertIn("joylashuv", pushes[0].title)
        self.assertEqual(Alert.objects.get().kind, "protection_off")
        self.assertEqual(Alert.objects.get().data, {"detail": "location"})

    def test_mark_alerts_seen(self):
        self.phone.post("/api/v1/device/sos/", {}, format="json")
        url = f"/api/v1/families/{self.family_id}/alerts/"
        self.assertEqual(self.client.post(f"{url}seen/").status_code, 204)
        feed = self.client.get(url, {"unseen": "true"}).data
        self.assertEqual((feed["unseen_count"], feed["alerts"]), (0, []))
        self.assertEqual(len(self.client.get(url).data["alerts"]), 1)


class SilentPhoneTests(PushTestCase):
    def run_watch(self):
        out = StringIO()
        with self.captureOnCommitCallbacks(execute=True):
            call_command("watch_devices", stdout=out)
        return out.getvalue()

    def go_quiet(self, minutes=45):
        Device.objects.filter(status="active").update(last_seen_at=timezone.now() - timedelta(minutes=minutes))

    def test_parents_hear_once_when_the_phone_goes_quiet_and_when_it_is_back(self):
        self.register_token()
        self.go_quiet()
        self.assertIn("silent phones reported: 1", self.run_watch())
        self.assertIn("silent phones reported: 0", self.run_watch())  # not again
        [message] = self.pushes("device_silent")
        self.assertEqual((message.title, message.body), ("Amir telefoni jim", "45 daqiqadan beri aloqa yo'q."))
        with self.captureOnCommitCallbacks(execute=True):
            self.phone.post("/api/v1/device/heartbeat/", {"battery_percent": 64}, format="json")
        self.assertEqual(len(self.pushes("device_back")), 1)
        device = Device.objects.get(status="active")
        self.assertEqual((device.silent_alerted_at, device.battery_percent), (None, 64))
        self.assertEqual(list(Alert.objects.order_by("created_at").values_list("kind", flat=True)), ["device_silent", "device_back"])

    def test_phone_that_was_switched_off_raises_no_alarm(self):
        self.phone.post("/api/v1/device/heartbeat/", {"event": "shutdown", "battery_percent": 3}, format="json")
        self.go_quiet(minutes=300)
        self.assertIn("silent phones reported: 0", self.run_watch())
        self.phone.post("/api/v1/device/heartbeat/", {}, format="json")  # switched on again
        self.assertIsNone(Device.objects.get(status="active").powered_off_at)
        self.assertEqual(Alert.objects.count(), 0)

    def test_recent_phone_is_left_alone(self):
        self.go_quiet(minutes=10)
        self.assertIn("silent phones reported: 0", self.run_watch())


HOME = (41.311081, 69.240562)


class ZoneTests(PushTestCase):
    """Xavfsiz zonalar: the family's places, and the news when a child comes or leaves."""

    def zone(self, name="Uy", radius=200, client=None):
        body = {"name": name, "latitude": HOME[0], "longitude": HOME[1], "radius_m": radius}
        return (client or self.client).post(f"/api/v1/families/{self.family_id}/zones/", body, format="json")

    def at(self, metres_north, minutes_ago=0, accuracy=12):
        """The phone reports a place this far north of the zone's centre."""
        point = {
            "latitude": round(HOME[0] + metres_north / 111_320, 6), "longitude": HOME[1], "accuracy_m": accuracy,
            "recorded_at": (timezone.now() - timedelta(minutes=minutes_ago)).isoformat(),
        }
        with self.captureOnCommitCallbacks(execute=True):
            return self.phone.post("/api/v1/device/locations/", {"points": [point]}, format="json")

    def here(self):
        [zone] = self.client.get(f"/api/v1/families/{self.family_id}/zones/").data
        return [child["name"] for child in zone["children"]]

    def test_parents_make_places_and_the_free_plan_keeps_two(self):
        made = self.zone()
        self.assertEqual(made.status_code, 201, made.data)
        self.assertEqual((made.data["name"], made.data["radius_m"], made.data["children"]), ("Uy", 200, []))
        self.assertEqual(self.zone("Maktab").status_code, 201)
        third = self.zone("Buvimnikida")
        self.assertEqual((third.status_code, third.data["code"], third.data["limit"]), (403, "plan_limit", "zones"))
        # A grandparent sees the places and changes nothing; a stranger sees nothing.
        guardian = self.guardian()
        self.assertEqual(len(guardian.get(f"/api/v1/families/{self.family_id}/zones/").data), 2)
        self.assertEqual(self.zone("Bogʻ", client=guardian).status_code, 403)
        self.assertEqual(self.other_adult().get(f"/api/v1/families/{self.family_id}/zones/").status_code, 404)
        # A name is needed, and the radius has its bounds.
        self.assertEqual(self.zone(" ").status_code, 400)
        self.assertEqual(self.zone(radius=10).status_code, 400)
        url = f"/api/v1/families/{self.family_id}/zones/{made.data['id']}/"
        self.assertEqual(self.client.patch(url, {"name": "Uyimiz", "radius_m": 300}, format="json").data["radius_m"], 300)
        self.assertEqual(self.client.delete(url).status_code, 204)
        self.assertEqual(self.zone("Buvimnikida").status_code, 201)

    def test_the_adults_hear_when_a_child_comes_and_leaves(self):
        self.register_token()
        self.assertEqual(self.zone().status_code, 201)
        # The first place only says where the child is: nobody came or left yet.
        self.assertEqual(self.at(1500, minutes_ago=4).status_code, 204)
        self.assertEqual((self.pushes("zone_enter"), self.pushes("zone_exit"), self.here()), ([], [], []))
        self.at(40, minutes_ago=3)
        [came] = self.pushes("zone_enter")
        self.assertEqual((came.title, came.body), ("Amir: Uy", "Amir shu yerga yetib keldi."))
        self.assertEqual(self.here(), ["Amir"])
        # On the edge (30 m past the radius) nothing changes, however often the phone reports it.
        self.at(230, minutes_ago=2)
        self.at(190, minutes_ago=1.5)
        self.assertEqual((len(self.pushes("zone_enter")), self.pushes("zone_exit")), (1, []))
        self.at(900, minutes_ago=1)
        [left] = self.pushes("zone_exit")
        self.assertEqual(left.title, "Amir Uydan chiqdi")
        self.assertEqual(self.here(), [])
        feed = self.client.get(f"/api/v1/families/{self.family_id}/alerts/").data["alerts"]
        self.assertEqual([(a["kind"], a["data"]["zone_name"]) for a in feed[:2]], [("zone_exit", "Uy"), ("zone_enter", "Uy")])

    def test_a_phone_sending_its_place_learns_that_somebody_is_watching(self):
        # The parents' app asks again while the child's page is open; the upload's answer carries the ask.
        self.assertNotIn("X-Locate", self.at(0, minutes_ago=2).headers)
        self.assertEqual(self.client.post(f"/api/v1/children/{self.child_id}/locate/").status_code, 202)
        self.assertTrue(self.at(0, minutes_ago=1).headers["X-Locate"].isdigit())

    def test_the_phones_get_the_places_and_hear_when_they_change(self):
        self.phone_token()
        self.assertEqual(self.phone.get("/api/v1/device/zones/").data, [])
        with self.captureOnCommitCallbacks(execute=True):
            made = self.zone(radius=150).data
        self.assertEqual([(m.token, m.data["what"]) for m in self.pushes("sync")], [("child-token", "zones")])
        [zone] = self.phone.get("/api/v1/device/zones/").data
        self.assertEqual((str(zone["id"]), zone["radius_m"], zone["exit_m"]), (str(made["id"]), 150, 210))
        self.assertAlmostEqual(zone["latitude"], HOME[0], places=6)
        url = f"/api/v1/families/{self.family_id}/zones/{made['id']}/"
        with self.captureOnCommitCallbacks(execute=True):
            self.client.patch(url, {"name": "Uyimiz"}, format="json")  # a name: nothing for the phone
            self.client.patch(url, {"radius_m": 300}, format="json")
            self.client.delete(url)
        self.assertEqual(len(self.pushes("sync")), 3)
        self.assertEqual(self.phone.get("/api/v1/device/zones/").data, [])

    def test_a_rough_or_late_location_sends_no_news(self):
        self.register_token()
        self.zone()
        self.at(1500, minutes_ago=50)
        # The mobile network alone (800 m off) decides nothing.
        self.at(20, minutes_ago=45, accuracy=800)
        self.assertEqual(self.here(), [])
        # A place sent late (the phone had no internet): the list is right, but it is no news any more.
        self.at(20, minutes_ago=40)
        self.assertEqual((self.here(), self.pushes("zone_enter")), (["Amir"], []))


class PickupTests(PushTestCase):
    def test_pick_me_up_reaches_the_adults_once_with_the_place(self):
        self.register_token()
        body = {"latitude": "41.3", "longitude": "69.2", "battery_percent": 40}
        with self.captureOnCommitCallbacks(execute=True):
            self.assertEqual(self.phone.post("/api/v1/device/pickup/", body, format="json").status_code, 201)
            self.phone.post("/api/v1/device/pickup/", body, format="json")  # pressed again
        [message] = self.pushes("pickup")
        self.assertTrue(message.high_priority)
        self.assertEqual(message.title, "Amir: meni olib keting")
        self.assertEqual(Alert.objects.filter(kind="pickup").count(), 1)
        location = self.client.get(f"/api/v1/children/{self.child_id}/location/").data["location"]
        self.assertEqual((location["latitude"], location["is_sos"]), (41.3, False))
