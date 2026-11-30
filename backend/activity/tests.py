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
