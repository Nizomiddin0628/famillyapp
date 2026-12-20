"""Kundalik: subjects, the week, homework and marks; who may change what; the phone's queue."""
import uuid
from datetime import timedelta
from unittest.mock import patch

from django.test import SimpleTestCase, override_settings

from push.tests import PushTestCase

from . import focus, videos
from .models import Grade, Homework, Subject


@override_settings(PUSH_BACKEND="push.backends.MemoryBackend")
class DiaryTestCase(PushTestCase):
    def url(self, rest=""):
        return f"/api/v1/children/{self.child_id}/diary/{rest}"

    def diary(self, client=None):
        answer = (client or self.client).get(self.url())
        self.assertEqual(answer.status_code, 200, answer.data)
        return answer.data

    def subject(self, name="Matematika"):
        answer = self.client.post(self.url("subjects/"), {"name": name}, format="json")
        self.assertEqual(answer.status_code, 200, answer.data)
        return next(s["id"] for s in answer.data["subjects"] if s["name"] == " ".join(name.split()))

    def phone_grade(self, subject, value=5, date=None, id=None):
        body = {"id": str(id or uuid.uuid4()), "subject": str(subject), "value": value, "date": (date or self.today).isoformat(), "note": "Nazorat ishi"}
        return self.phone.post("/api/v1/device/diary/grades/", body, format="json")


class SubjectAndTimetableTests(DiaryTestCase):
    def test_an_empty_diary(self):
        page = self.diary()
        self.assertEqual(page["today"], self.today.isoformat())
        self.assertEqual((page["subjects"], page["timetable"], page["homework"], page["grades"]), ([], [], [], []))

    def test_subjects_are_added_renamed_and_removed(self):
        math = self.subject("  Matematika ")
        self.assertEqual(self.client.post(self.url("subjects/"), {"name": "matematika"}, format="json").data["code"], "exists")
        renamed = self.client.patch(self.url(f"subjects/{math}/"), {"name": "Algebra"}, format="json")
        self.assertEqual([s["name"] for s in renamed.data["subjects"]], ["Algebra"])
        self.assertEqual(self.client.delete(self.url(f"subjects/{math}/")).data["subjects"], [])

    def test_the_week_is_set_at_once(self):
        math, english = self.subject(), self.subject("Ingliz tili")
        lessons = [
            {"weekday": 1, "position": 1, "subject": math},
            {"weekday": 1, "position": 2, "subject": english},
            {"weekday": 3, "position": 1, "subject": english},
        ]
        page = self.client.put(self.url("timetable/"), {"lessons": lessons}, format="json").data
        self.assertEqual([(lesson["weekday"], lesson["position"]) for lesson in page["timetable"]], [(1, 1), (1, 2), (3, 1)])
        page = self.client.put(self.url("timetable/"), {"lessons": lessons[:1]}, format="json").data
        self.assertEqual(len(page["timetable"]), 1)

    def test_a_bad_week_is_refused(self):
        math = self.subject()
        twice = [{"weekday": 2, "position": 1, "subject": math}, {"weekday": 2, "position": 1, "subject": math}]
        self.assertEqual(self.client.put(self.url("timetable/"), {"lessons": twice}, format="json").data["code"], "twice")
        sunday = [{"weekday": 7, "position": 1, "subject": math}]
        self.assertEqual(self.client.put(self.url("timetable/"), {"lessons": sunday}, format="json").status_code, 400)
        stranger = [{"weekday": 2, "position": 1, "subject": str(uuid.uuid4())}]
        self.assertEqual(self.client.put(self.url("timetable/"), {"lessons": stranger}, format="json").data["code"], "bad_subject")

    def test_grandparents_may_look_but_not_change(self):
        self.subject()
        grandma = self.guardian()
        self.assertEqual(len(self.diary(grandma)["subjects"]), 1)
        self.assertEqual(grandma.post(self.url("subjects/"), {"name": "Fizika"}, format="json").status_code, 403)


class HomeworkTests(DiaryTestCase):
    def test_parents_add_tick_and_remove_homework(self):
        math = self.subject()
        body = {"subject": math, "due_date": (self.today + timedelta(days=1)).isoformat(), "text": "  12-mashq "}
        (homework,) = self.client.post(self.url("homework/"), body, format="json").data["homework"]
        self.assertEqual((homework["text"], homework["done"], homework["by_child"]), ("12-mashq", False, False))
        (homework,) = self.client.patch(self.url(f"homework/{homework['id']}/"), {"done": True}, format="json").data["homework"]
        self.assertTrue(homework["done"])
        self.assertIsNotNone(homework["done_at"])
        self.assertEqual(self.client.delete(self.url(f"homework/{homework['id']}/")).data["homework"], [])

    def test_old_homework_leaves_the_view(self):
        math = self.subject()
        for days in (-8, -7, 2):
            body = {"subject": math, "due_date": (self.today + timedelta(days=days)).isoformat(), "text": str(days)}
            self.client.post(self.url("homework/"), body, format="json")
        self.assertEqual([h["text"] for h in self.diary()["homework"]], ["-7", "2"])

    def test_the_child_writes_homework_down_once(self):
        math = self.subject()
        body = {"id": str(uuid.uuid4()), "subject": math, "due_date": self.today.isoformat(), "text": "Sheʼr yodlash"}
        first = self.phone.post("/api/v1/device/diary/homework/", body, format="json")
        again = self.phone.post("/api/v1/device/diary/homework/", body, format="json")
        self.assertEqual(first.status_code, 200, first.data)
        self.assertEqual(first.data["id"], again.data["id"])
        self.assertTrue(first.data["by_child"])
        self.assertEqual(Homework.objects.count(), 1)
        done = self.phone.post("/api/v1/device/diary/homework/done/", {"homework": body["id"], "done": True}, format="json")
        self.assertEqual((done.data["id"], done.data["done"]), (first.data["id"], True))

    def test_the_child_ticks_homework_off(self):
        math = self.subject()
        body = {"subject": math, "due_date": self.today.isoformat(), "text": "Misollar"}
        homework = self.client.post(self.url("homework/"), body, format="json").data["homework"][0]
        done = self.phone.post("/api/v1/device/diary/homework/done/", {"homework": homework["id"], "done": True}, format="json")
        self.assertTrue(done.data["done"])
        back = self.phone.post("/api/v1/device/diary/homework/done/", {"homework": homework["id"], "done": False}, format="json")
        self.assertEqual((back.data["done"], back.data["done_at"]), (False, None))
        missing = self.phone.post("/api/v1/device/diary/homework/done/", {"homework": str(uuid.uuid4()), "done": True}, format="json")
        self.assertEqual(missing.status_code, 404)

    def test_the_phone_sees_the_diary(self):
        math = self.subject()
        self.client.put(self.url("timetable/"), {"lessons": [{"weekday": 1, "position": 1, "subject": math}]}, format="json")
        page = self.phone.get("/api/v1/device/diary/").data
        self.assertEqual([s["name"] for s in page["subjects"]], ["Matematika"])
        self.assertEqual(len(page["timetable"]), 1)


class GradeTests(DiaryTestCase):
    def test_a_mark_from_the_child_tells_the_parents_once(self):
        self.register_token()
        math = self.subject()
        id = uuid.uuid4()
        with self.captureOnCommitCallbacks(execute=True):
            first = self.phone_grade(math, 4, id=id)
            again = self.phone_grade(math, 4, id=id)
        self.assertEqual(first.status_code, 200, first.data)
        self.assertEqual(first.data["id"], again.data["id"])
        (message,) = self.pushes("grade_new")
        self.assertEqual((message.title, message.body), ("Amir: yangi baho", "Matematika fanidan 4"))
        self.assertEqual(Grade.objects.get().by_child, True)

    def test_a_mark_from_the_future_or_long_ago_is_refused(self):
        math = self.subject()
        self.assertEqual(self.phone_grade(math, date=self.today + timedelta(days=1)).data["code"], "bad_date")
        self.assertEqual(self.phone_grade(math, date=self.today - timedelta(days=61)).data["code"], "too_old")
        self.assertEqual(self.phone_grade(math, value=6).status_code, 400)
        self.assertEqual(self.phone_grade(uuid.uuid4()).data["code"], "bad_subject")

    def test_averages_per_subject(self):
        math, music = self.subject(), self.subject("Musiqa")
        for value in (5, 4, 4):
            body = {"subject": math, "date": self.today.isoformat(), "value": value}
            self.client.post(self.url("grades/"), body, format="json")
        page = self.diary()
        averages = {s["name"]: (s["average"], s["grades"]) for s in page["subjects"]}
        self.assertEqual(averages, {"Matematika": (4.3, 3), "Musiqa": (None, 0)})
        self.assertEqual(len(page["grades"]), 3)
        grade = page["grades"][0]["id"]
        self.assertEqual(len(self.client.delete(self.url(f"grades/{grade}/")).data["grades"]), 2)
        self.assertIsNotNone(music)

    def test_a_change_reaches_the_phone(self):
        self.phone_token()
        with self.captureOnCommitCallbacks(execute=True):
            self.subject()
        self.assertTrue(any(m.data.get("what") == "diary" for m in self.pushes("sync")))


class FocusRuleTests(SimpleTestCase):
    def test_weaker_subjects_get_more(self):
        self.assertEqual(focus.shares([2, 3, 4]), [59, 30, 11])
        self.assertEqual(sum(focus.shares([2.4, 3.7, 4.1, 5])), 100)
        self.assertEqual(focus.shares([]), [])

    def test_the_level_comes_from_the_parents_then_the_marks(self):
        self.assertEqual(focus.level(3, 4.8, False), 3.0)
        self.assertEqual(focus.level(None, 4.2, False), 4.2)
        self.assertEqual(focus.level(None, None, False), focus.DEFAULT_LEVEL)
        self.assertEqual(focus.level(3, None, True), 2.0)
        self.assertEqual(focus.level(2, None, True), 2.0)

    def test_the_topic_comes_from_the_name(self):
        names = {"Matematika": "math", "Tabiatshunoslik": "nature", "Zoologiya": "biology", "Oʻqish": "literature",
                 "Ingliz tili": "english", "Математика": "math", "Computer science": "informatics", "Rasm": "other"}
        self.assertEqual({name: focus.guess_topic(name) for name in names}, names)

    def test_the_videos_are_mixed_the_weakest_first(self):
        counts = focus.split([59, 30, 11], 24)
        self.assertEqual(counts, [14, 7, 3])
        order = focus.interleave(counts)
        self.assertEqual(order[0], 0)
        self.assertEqual([order.count(i) for i in range(3)], counts)
        self.assertNotIn([0, 0, 0, 0], [order[i:i + 4] for i in range(len(order) - 3)])


def fake_search(query, lang):
    words = query.split()[0].lower()
    return [{"id": f"{words[:4]}{i:07d}", "title": f"{query} {i}", "channel": "Kanal"} for i in range(30)]


@override_settings(YOUTUBE_API_KEY="test-key")
class VideoLessonTests(DiaryTestCase):
    def set_mark(self, subject, **fields):
        answer = self.client.patch(self.url(f"subjects/{subject}/"), fields, format="json")
        self.assertEqual(answer.status_code, 200, answer.data)
        return answer.data

    def test_the_parents_mark_sets_the_shares(self):
        math, physics, nature = self.subject(), self.subject("Fizika"), self.subject("Tabiatshunoslik")
        self.set_mark(math, mark=3)
        self.set_mark(physics, mark=4)
        page = self.set_mark(nature, mark=2, low_interest=True)
        shares = {s["name"]: (s["level"], s["share"], s["topic"]) for s in page["subjects"]}
        self.assertEqual(shares, {"Matematika": (3.0, 30, "math"), "Fizika": (4.0, 11, "physics"), "Tabiatshunoslik": (2.0, 59, "nature")})
        page = self.set_mark(math, mark=None)
        self.assertEqual(next(s for s in page["subjects"] if s["name"] == "Matematika")["level"], focus.DEFAULT_LEVEL)
        self.assertEqual(self.client.patch(self.url(f"subjects/{math}/"), {"mark": 7}, format="json").status_code, 400)
        self.assertEqual(self.client.patch(self.url(f"subjects/{math}/"), {"topic": "cooking"}, format="json").status_code, 400)

    @patch("diary.videos.search", side_effect=fake_search)
    def test_more_videos_for_the_weaker_subject(self, _search):
        math, nature = self.subject(), self.subject("Tabiatshunoslik")
        self.set_mark(math, mark=4)
        self.set_mark(nature, mark=2)
        page = self.client.get(f"/api/v1/children/{self.child_id}/videos/?lang=uz").data
        self.assertTrue(page["searching"])
        self.assertEqual([row["name"] for row in page["focus"]], ["Tabiatshunoslik", "Matematika"])
        names = [video["subject_name"] for video in page["videos"]]
        self.assertEqual(len(names), videos.FEED_SIZE)
        self.assertEqual(names[0], "Tabiatshunoslik")
        self.assertGreater(names.count("Tabiatshunoslik"), 2 * names.count("Matematika"))
        self.assertEqual(len({video["id"] for video in page["videos"]}), len(names))
        again = self.client.get(f"/api/v1/children/{self.child_id}/videos/?lang=uz").data
        self.assertEqual(again["videos"], page["videos"], "the same list all day")

    @patch("diary.videos.search", side_effect=fake_search)
    def test_a_hidden_video_is_left_out_and_the_phone_gets_the_list(self, _search):
        self.subject()
        page = self.client.get(f"/api/v1/children/{self.child_id}/videos/").data
        first = page["videos"][0]["id"]
        hidden = self.client.post(f"/api/v1/children/{self.child_id}/videos/hidden/", {"video": first, "title": "x"}, format="json")
        self.assertEqual([row["video"] for row in hidden.data], [first])
        on_phone = self.phone.get("/api/v1/device/videos/").data
        self.assertNotIn(first, [video["id"] for video in on_phone["videos"]])
        self.assertEqual(len(on_phone["videos"]), videos.FEED_SIZE)
        shown = self.client.post(f"/api/v1/children/{self.child_id}/videos/hidden/", {"video": first, "hidden": False}, format="json")
        self.assertEqual(shown.data, [])

    @override_settings(YOUTUBE_API_KEY="")
    @patch("diary.videos.latest", return_value=[{"id": "chan0000001", "title": "Kanaldan", "channel": "Ustoz"}])
    def test_without_a_key_only_the_parents_videos(self, _latest):
        from rules.models import AllowedItem

        self.subject()
        AllowedItem.objects.create(child_id=self.child_id, kind="video", ref="abcdefghijk", title="Kasrlar", subject="Matematika")
        AllowedItem.objects.create(child_id=self.child_id, kind="channel", ref="UCxxxxxxxxxxxxxxxxxxxxxx", title="Ustoz", subject="matematika")
        AllowedItem.objects.create(child_id=self.child_id, kind="video", ref="zzzzzzzzzzz", title="Qoʻshiq", subject="Musiqa")
        page = self.client.get(f"/api/v1/children/{self.child_id}/videos/").data
        self.assertFalse(page["searching"])
        self.assertEqual(sorted(video["id"] for video in page["videos"]), ["abcdefghijk", "chan0000001"])

    def test_a_thin_search_is_made_wider(self):
        """Few Uzbek lessons for a subject: the same lesson in Russian and English fills the list."""
        asked = []

        def thin(words, lang):
            asked.append((lang, words))
            if lang == "uz":
                return [{"id": f"uz{i:09d}", "title": words, "channel": "Ustoz"} for i in range(2)]
            return [{"id": f"{lang}{i:09d}", "title": words, "channel": "Kanal"} for i in range(30)]

        with patch("diary.videos.search", side_effect=thin):
            self.subject("Fizika")
            page = self.client.get(f"/api/v1/children/{self.child_id}/videos/?lang=uz").data
        self.assertEqual(len(page["videos"]), videos.FEED_SIZE)
        self.assertEqual([lang for lang, _ in asked[:3]], ["uz", "uz", "ru"])
        ids = [video["id"] for video in page["videos"]]
        self.assertTrue(any(i.startswith("uz") for i in ids), "the Uzbek lessons stay in")

    def test_the_class_comes_from_the_birth_year(self):
        from families.models import Child

        child = Child.objects.get(pk=self.child_id)
        child.birth_year = self.today.year - 11
        child.save()
        self.assertEqual(videos.school_class(child, self.today), 5)
        subject = Subject(name="Zoologiya")
        self.assertEqual(videos.query(subject, "biology", "uz", 5), "Zoologiya 5-sinf dars")
        self.assertEqual(videos.query(subject, "biology", "ru", 5), "биология 5 класс урок")
        self.assertEqual(videos.query(subject, "other", "en", None), "Zoologiya lesson for kids")

    def test_a_bad_video_id_is_refused(self):
        self.subject()
        self.assertEqual(self.client.post(f"/api/v1/children/{self.child_id}/videos/hidden/", {"video": "bad id!"}, format="json").status_code, 400)
