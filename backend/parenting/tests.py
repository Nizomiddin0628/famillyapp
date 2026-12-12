from billing import services as billing
from push.tests import PushTestCase

from .content import LANGUAGES, LESSONS
from .models import LessonRead


class ParentLessonTests(PushTestCase):
    def url(self, key=""):
        base = f"/api/v1/families/{self.family_id}/lessons/"
        return f"{base}{key}/" if key else base

    def first(self, free):
        return next(lesson["key"] for lesson in LESSONS if lesson["free"] is free)

    def test_every_lesson_is_whole_in_every_language(self):
        keys = [lesson["key"] for lesson in LESSONS]
        self.assertEqual(len(keys), len(set(keys)))
        self.assertGreaterEqual(sum(1 for lesson in LESSONS if lesson["free"]), 1)
        for lesson in LESSONS:
            for lang in LANGUAGES:
                text = lesson[lang]
                self.assertTrue(text["title"] and text["intro"] and text["try"], (lesson["key"], lang))
                self.assertEqual(len(text["points"]), 4, (lesson["key"], lang))

    def test_a_free_family_sees_every_lesson_with_the_paid_ones_locked(self):
        data = self.client.get(self.url()).data
        self.assertEqual((data["total"], data["read"], data["all_open"]), (len(LESSONS), 0, False))
        locked = {row["key"]: row["locked"] for row in data["lessons"]}
        self.assertFalse(locked[self.first(True)])
        self.assertTrue(locked[self.first(False)])

    def test_a_free_lesson_opens_and_a_paid_one_needs_premium(self):
        response = self.client.get(self.url(self.first(True)))
        self.assertEqual(response.status_code, 200, response.data)
        self.assertEqual(len(response.data["points"]), 4)
        self.assertTrue(response.data["try_today"])

        response = self.client.get(self.url(self.first(False)))
        self.assertEqual(response.status_code, 403)
        self.assertEqual((response.data["code"], response.data["limit"]), ("plan_limit", "all_parent_lessons"))
        response = self.client.post(self.url(self.first(False)) + "read/")
        self.assertEqual(response.status_code, 403)

    def test_premium_opens_every_lesson(self):
        billing.grant(self.family, "premium", 30)
        data = self.client.get(self.url()).data
        self.assertTrue(data["all_open"])
        self.assertFalse(any(row["locked"] for row in data["lessons"]))
        self.assertEqual(self.client.get(self.url(self.first(False))).status_code, 200)

    def test_reading_counts_once_for_this_adult(self):
        key = self.first(True)
        self.assertTrue(self.client.post(self.url(key) + "read/").data["read"])
        self.client.post(self.url(key) + "read/")
        self.assertEqual(LessonRead.objects.filter(lesson=key).count(), 1)
        self.assertEqual(self.client.get(self.url()).data["read"], 1)
        self.assertEqual(self.guardian().get(self.url()).data["read"], 0)

    def test_the_language_follows_the_question(self):
        key = self.first(True)
        lesson = next(item for item in LESSONS if item["key"] == key)
        for lang in LANGUAGES:
            response = self.client.get(self.url(key), {"lang": lang})
            self.assertEqual(response.data["title"], lesson[lang]["title"])
        self.assertEqual(self.client.get(self.url(key), {"lang": "de"}).data["title"], lesson["uz"]["title"])

    def test_an_unknown_lesson_is_not_found(self):
        self.assertEqual(self.client.get(self.url("nothing_here")).status_code, 404)

    def test_someone_outside_the_family_sees_nothing(self):
        stranger = self.adult_client()
        self.assertEqual(stranger.get(self.url()).status_code, 404)
        self.assertEqual(stranger.get(self.url(self.first(True))).status_code, 404)
