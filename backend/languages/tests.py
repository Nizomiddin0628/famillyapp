"""Tillar: lessons from the phone, passing, points with the daily limit, the parents' settings and view."""
import uuid
from datetime import timedelta

from django.test import override_settings
from django.utils import timezone

from families.models import Child
from push.tests import PushTestCase
from rewards.models import PointEntry

from . import services
from .models import LessonResult


@override_settings(PUSH_BACKEND="push.backends.MemoryBackend")
class LanguagesTestCase(PushTestCase):
    def send(self, lesson="en-be", correct=8, total=8, seconds=90, done_at=None, id=None, lang=None):
        body = {
            "id": str(id or uuid.uuid4()), "lang": lang or lesson[:2], "lesson": lesson, "correct": correct,
            "total": total, "seconds": seconds, "done_at": (done_at or timezone.now()).isoformat(),
        }
        return self.phone.post("/api/v1/device/languages/results/", body, format="json")

    def report(self, client=None):
        answer = (client or self.client).get(f"/api/v1/children/{self.child_id}/languages/")
        self.assertEqual(answer.status_code, 200, answer.data)
        return answer.data

    def balance(self):
        return Child.objects.get(pk=self.child_id).points_balance


class RuleTests(LanguagesTestCase):
    def test_the_rules_match_the_phone(self):
        self.assertTrue(services.passed(7, 8))
        self.assertTrue(services.passed(8, 10))
        self.assertFalse(services.passed(6, 8))
        self.assertTrue(services.too_fast(15, 8))
        self.assertFalse(services.too_fast(16, 8))


class ResultTests(LanguagesTestCase):
    def test_a_new_child_learns_english_by_default(self):
        data = self.phone.get("/api/v1/device/languages/").data
        self.assertEqual((data["enabled"], data["languages"], data["daily_points"], data["lessons"]), (True, ["en"], 10, []))

    def test_a_passed_lesson_earns_points_once_in_full(self):
        first = self.send()
        self.assertEqual(first.status_code, 200, first.data)
        self.assertEqual((first.data["points"], first.data["passed"]), (3, True))
        again = self.send()
        self.assertEqual(again.data["points"], 1)
        self.assertEqual(self.balance(), 4)
        entry = PointEntry.objects.filter(child_id=self.child_id).first()
        self.assertEqual((entry.reason, entry.note), ("lesson", "en-be"))
        lessons = self.phone.get("/api/v1/device/languages/").data["lessons"]
        self.assertEqual([(x["lesson"], x["tries"], x["best"], x["passed"]) for x in lessons], [("en-be", 2, 8, True)])

    def test_the_same_lesson_sent_twice_counts_once(self):
        id = uuid.uuid4()
        self.send(id=id)
        self.send(id=id)
        self.assertEqual(LessonResult.objects.count(), 1)
        self.assertEqual(self.balance(), 3)

    def test_a_poor_or_too_fast_lesson_earns_nothing(self):
        self.assertEqual((self.send(correct=5).data["points"], self.send(seconds=5).data["passed"]), (0, False))
        self.assertEqual(self.balance(), 0)
        self.assertTrue(LessonResult.objects.get(seconds=5).too_fast)

    def test_the_daily_limit_stops_the_points(self):
        got = [self.send(lesson=f"en-l{n}").data["points"] for n in range(5)]
        self.assertEqual(got, [3, 3, 3, 1, 0])
        self.assertEqual(self.balance(), 10)

    def test_lessons_turned_off_give_no_points(self):
        self.client.patch(f"/api/v1/children/{self.child_id}/languages/", {"enabled": False}, format="json")
        self.assertEqual(self.send().data["points"], 0)

    def test_bad_results_are_refused(self):
        self.assertEqual(self.send(done_at=timezone.now() - timedelta(days=8)).data["code"], "too_old")
        self.assertEqual(self.send(done_at=timezone.now() + timedelta(hours=1)).data["code"], "bad_time")
        self.assertEqual(self.send(lesson="ru-eto", lang="en").data["code"], "bad_lesson")
        self.assertEqual(self.send(correct=9, total=8).status_code, 400)
        self.assertEqual(self.send(lesson="EN be").status_code, 400)
        self.assertEqual(self.send(lang="de", lesson="de-x").status_code, 400)


class ParentTests(LanguagesTestCase):
    def test_parents_pick_languages_and_points(self):
        self.phone_token()
        with self.captureOnCommitCallbacks(execute=True):
            answer = self.client.patch(f"/api/v1/children/{self.child_id}/languages/",
                                       {"languages": ["ru", "en"], "daily_points": 20}, format="json")
        self.assertEqual(answer.status_code, 200, answer.data)
        self.assertEqual((answer.data["languages"], answer.data["daily_points"]), (["en", "ru"], 20))
        self.assertTrue(any(m.data.get("what") == "languages" for m in self.pushes("sync")))
        self.assertEqual(self.phone.get("/api/v1/device/languages/").data["languages"], ["en", "ru"])

    def test_a_bad_choice_is_refused(self):
        url = f"/api/v1/children/{self.child_id}/languages/"
        self.assertEqual(self.client.patch(url, {"languages": []}, format="json").status_code, 400)
        self.assertEqual(self.client.patch(url, {"languages": ["de"]}, format="json").status_code, 400)
        self.assertEqual(self.client.patch(url, {"daily_points": 500}, format="json").status_code, 400)

    def test_grandparents_may_look_but_not_change(self):
        grandma = self.guardian()
        self.report(grandma)
        answer = grandma.patch(f"/api/v1/children/{self.child_id}/languages/", {"enabled": False}, format="json")
        self.assertEqual(answer.status_code, 403)

    def test_the_week_in_the_report(self):
        self.send()
        self.send(correct=2)
        data = self.report()
        self.assertEqual(len(data["days"]), 7)
        today = data["days"][0]
        self.assertEqual((today["lessons"], today["passed"], today["points"], today["minutes"]), (2, 1, 3, 3))
