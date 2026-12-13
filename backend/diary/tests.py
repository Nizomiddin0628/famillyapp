"""Kundalik: subjects, the week, homework and marks; who may change what; the phone's queue."""
import uuid
from datetime import timedelta

from django.test import override_settings

from push.tests import PushTestCase

from .models import Grade, Homework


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
