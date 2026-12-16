"""The home screen's one request: each child's day and what waits for the adults."""

import uuid
from datetime import timedelta

from django.utils import timezone

from tasks.tests import TaskTestCase


class OverviewTests(TaskTestCase):
    def overview(self, client=None):
        answer = (client or self.client).get(f"/api/v1/families/{self.family_id}/overview/")
        self.assertEqual(answer.status_code, 200, answer.data)
        return answer.data

    def test_a_childs_day(self):
        approved = self.give_task(title="Kitob", points=5, bonus_minutes=15)
        waiting = self.give_task(title="Xona")
        self.give_task(title="Idish")
        self.approve(self.hand_in(approved["id"]))
        self.hand_in(waiting["id"])
        self.client.patch(f"/api/v1/children/{self.child_id}/screen-rule/", {"daily_limit_minutes": 60}, format="json")
        usage = {"date": self.today.isoformat(), "total_seconds": 1500, "apps": {"com.google.android.youtube": 1500}}
        self.phone.put("/api/v1/device/usage/", usage, format="json")

        page = self.overview()
        self.assertEqual(page["date"], self.today.isoformat())
        self.assertEqual(page["pending_reviews"], 1)
        (child,) = page["children"]
        self.assertEqual(child["name"], "Amir")
        self.assertEqual((child["tasks_total"], child["tasks_done"], child["tasks_waiting"]), (3, 1, 1))
        self.assertEqual(child["used_seconds"], 1500)
        self.assertEqual((child["limit_minutes"], child["bonus_minutes"]), (75, 15))  # 60 + the task's 15
        self.assertEqual(child["points_balance"], 5)
        self.assertTrue(child["is_paired"])
        self.assertIsNone(child["locked_until"])

    def test_no_limit_and_the_lock(self):
        rule = f"/api/v1/children/{self.child_id}/screen-rule/"
        self.assertEqual(self.overview()["children"][0]["limit_minutes"], 120)  # the default limit
        self.client.patch(rule, {"daily_limit_minutes": None}, format="json")
        self.assertIsNone(self.overview()["children"][0]["limit_minutes"])
        self.client.patch(rule, {"locked_until": (timezone.now() + timedelta(minutes=30)).isoformat()}, format="json")
        self.assertIsNotNone(self.overview()["children"][0]["locked_until"])
        # A lock that is over is not shown.
        self.client.patch(rule, {"locked_until": (timezone.now() - timedelta(minutes=1)).isoformat()}, format="json")
        self.assertIsNone(self.overview()["children"][0]["locked_until"])

    def test_unseen_alerts(self):
        self.phone.post("/api/v1/device/sos/", {}, format="json")
        self.assertEqual(self.overview()["unseen_alerts"], 1)
        self.client.post(f"/api/v1/families/{self.family_id}/alerts/seen/")
        self.assertEqual(self.overview()["unseen_alerts"], 0)

    def test_first_steps(self):
        """The home screen's "Boshlash" list: a task and a reward count once they were ever made."""
        page = self.overview()
        self.assertEqual((page["has_tasks"], page["has_rewards"]), (False, False))
        # An adult's own task is not a task for a child.
        own = {"title": "Yugurish", "assignee": self.client.get("/api/v1/me/").data["id"]}
        self.assertEqual(self.client.post(f"/api/v1/families/{self.family_id}/tasks/", own, format="json").status_code, 201)
        self.assertFalse(self.overview()["has_tasks"])
        task = self.give_task(title="Kitob")
        reward = self.client.post(f"/api/v1/children/{self.child_id}/rewards/", {"title": "Muzqaymoq", "cost_points": 5}, format="json")
        self.assertEqual(reward.status_code, 201, reward.data)
        page = self.overview()
        self.assertEqual((page["has_tasks"], page["has_rewards"]), (True, True))
        # Taken away again: the step stays done.
        self.assertEqual(self.client.delete(f"/api/v1/tasks/{task['id']}/").status_code, 204)
        self.assertTrue(self.overview()["has_tasks"])

    def test_who_may_look(self):
        self.assertEqual(len(self.overview(self.guardian())["children"]), 1)  # a grandparent sees it too
        self.assertEqual(self.other_adult().get(f"/api/v1/families/{self.family_id}/overview/").status_code, 404)

    def test_queries_do_not_grow_with_tasks(self):
        for i in range(5):
            self.give_task(title=f"Vazifa {i}")
        with self.assertNumQueries(self._queries()):
            self.overview()
        for i in range(10):
            self.give_task(title=f"Yana {i}")
        with self.assertNumQueries(self._queries()):
            self.overview()

    def _queries(self) -> int:
        from django.db import connection
        from django.test.utils import CaptureQueriesContext

        with CaptureQueriesContext(connection) as seen:
            self.overview()
        return len(seen)


class DashboardTests(TaskTestCase):
    def test_the_last_seven_days(self):
        task = self.give_task(title="Kitob", points=5)
        self.approve(self.hand_in(task["id"]))
        usage = {"date": self.today.isoformat(), "total_seconds": 1800, "apps": {"com.google.android.youtube": 1800}}
        self.phone.put("/api/v1/device/usage/", usage, format="json")
        played = {
            "id": str(uuid.uuid4()), "game": "count", "level": 3, "correct": 8, "total": 10,
            "seconds": 60, "played_at": timezone.now().isoformat(),
        }
        self.assertEqual(self.phone.post("/api/v1/device/games/rounds/", played, format="json").status_code, 200)

        answer = self.guardian().get(f"/api/v1/families/{self.family_id}/dashboard/")
        self.assertEqual(answer.status_code, 200, answer.data)
        (child,) = answer.data["children"]
        self.assertEqual(child["name"], "Amir")
        days = child["days"]
        self.assertEqual(len(days), 7)
        self.assertEqual(days[-1]["date"], self.today.isoformat())
        today = days[-1]
        self.assertEqual((today["screen_seconds"], today["tasks_done"], today["tasks_total"]), (1800, 1, 1))
        self.assertEqual((today["game_rounds"], today["game_correct"], today["game_total"]), (1, 8, 10))
        self.assertEqual(days[0]["screen_seconds"], 0)
        self.assertEqual(self.other_adult().get(f"/api/v1/families/{self.family_id}/dashboard/").status_code, 404)
