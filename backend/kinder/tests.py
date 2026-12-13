"""Bog'cha va maktab: groups, joining, notes and replies, the teacher's day, privacy, SMS teachers."""
from datetime import timedelta

from django.test import override_settings
from django.utils import timezone

from accounts.models import User
from accounts.sms import MemorySmsBackend
from families.models import Membership
from push.tests import PushTestCase

from . import services
from .models import Attendance, Enrollment, Note, Reply, StandingNote

TEACHER_PHONE = "+998935552222"


@override_settings(SMS_BACKEND="accounts.sms.MemorySmsBackend", PUBLIC_URL="https://birga.test")
class KinderTestCase(PushTestCase):
    def setUp(self):
        super().setUp()
        MemorySmsBackend.outbox.clear()
        self.teacher = self.adult_client(TEACHER_PHONE, "Dilnoza Karimova")
        self.register_token(self.teacher, "teacher-token")
        self.register_token()  # the parent
        answer = self.teacher.post("/api/v1/kinder/groups/", {"name": "Quyoshcha", "place": "12-son bogʻcha"}, format="json")
        self.assertEqual(answer.status_code, 201, answer.data)
        self.group = answer.data
        MemorySmsBackend.outbox.clear()  # the sign-in codes

    def join(self):
        with self.captureOnCommitCallbacks(execute=True):
            answer = self.client.post(f"/api/v1/children/{self.child_id}/kinder/join/", {"code": self.group["code"].lower()}, format="json")
        self.assertEqual(answer.status_code, 201, answer.data)
        return answer.data["id"]

    def joined(self):
        enrollment = self.join()
        with self.captureOnCommitCallbacks(execute=True):
            self.assertEqual(self.teacher.post(f"/api/v1/kinder/enrollments/{enrollment}/approve/").status_code, 200)
        return enrollment

    def note(self, enrollment, client=None, **fields):
        with self.captureOnCommitCallbacks(execute=True):
            return (client or self.client).post(f"/api/v1/kinder/enrollments/{enrollment}/notes/", fields, format="json")

    def teacher_day(self):
        answer = self.teacher.get(f"/api/v1/kinder/groups/{self.group['id']}/today/")
        self.assertEqual(answer.status_code, 200, answer.data)
        return answer.data


class JoiningTests(KinderTestCase):
    def test_a_parent_joins_with_the_code_and_the_teacher_approves(self):
        self.assertEqual(len(self.group["code"]), 6)
        enrollment = self.join()
        [ask] = self.pushes("kinder_join")
        self.assertEqual((ask.token, ask.title), ("teacher-token", "Guruhga qoʻshilish soʻrovi"))
        self.assertIn("Amir", ask.body)
        # Waiting: no notes yet; the teacher sees the request with the parent's name and number.
        self.assertEqual(self.note(enrollment, kind="other", text="Salom").data["code"], "not_approved")
        [row] = self.teacher.get(f"/api/v1/kinder/groups/{self.group['id']}/children/").data
        self.assertEqual((row["name"], row["status"], row["parents"][0]["name"]), ("Amir", "pending", "Dilnoza"))
        with self.captureOnCommitCallbacks(execute=True):
            self.teacher.post(f"/api/v1/kinder/enrollments/{enrollment}/approve/")
        [ok] = self.pushes("kinder_approved")
        self.assertEqual(ok.token, "parent-token")
        [card] = self.client.get(f"/api/v1/children/{self.child_id}/kinder/").data
        self.assertEqual((card["status"], card["group"]["name"], card["teacher"], card["by_sms"]), ("active", "Quyoshcha", "Dilnoza Karimova", False))
        # Joining again changes nothing; a wrong code says so.
        self.assertEqual(self.join(), enrollment)
        wrong = self.client.post(f"/api/v1/children/{self.child_id}/kinder/join/", {"code": "ZZZZZZ"}, format="json")
        self.assertEqual(wrong.data["code"], "invalid_code")

    def test_declined_and_left(self):
        enrollment = self.join()
        self.assertEqual(self.teacher.post(f"/api/v1/kinder/enrollments/{enrollment}/decline/").status_code, 204)
        self.assertEqual(self.client.get(f"/api/v1/children/{self.child_id}/kinder/").data, [])
        again = self.joined()
        self.assertEqual(self.client.delete(f"/api/v1/kinder/enrollments/{again}/").status_code, 204)
        self.assertEqual(Enrollment.objects.get(pk=again).status, "ended")

    def test_a_new_code_and_an_assistant(self):
        old = self.group["code"]
        new = self.teacher.post(f"/api/v1/kinder/groups/{self.group['id']}/code/").data["code"]
        self.assertNotEqual(old, new)
        self.assertEqual(self.client.post(f"/api/v1/children/{self.child_id}/kinder/join/", {"code": old}, format="json").data["code"], "invalid_code")
        # The parents' code never makes a teacher: every parent has it, and a teacher sees every child.
        assistant = self.adult_client("+998935553333", "Yordamchi")
        refused = assistant.post("/api/v1/kinder/groups/join/", {"code": new}, format="json")
        self.assertEqual((refused.status_code, refused.data["code"]), (400, "invalid_code"))
        self.assertEqual(assistant.get("/api/v1/kinder/groups/").data, [])
        self.assertEqual(assistant.get(f"/api/v1/kinder/groups/{self.group['id']}/children/").status_code, 404)
        staff = self.teacher.get("/api/v1/kinder/groups/").data[0]["staff_code"]
        self.assertEqual(len(staff), 8)
        self.assertEqual(assistant.post("/api/v1/kinder/groups/join/", {"code": staff.lower()}, format="json").status_code, 201)
        self.assertEqual(len(assistant.get("/api/v1/kinder/groups/").data), 1)
        # A new teachers' code: the old one stops working, the parents' code stays as it was.
        changed = self.teacher.post(f"/api/v1/kinder/groups/{self.group['id']}/code/", {"staff": True}, format="json").data
        self.assertNotEqual(changed["staff_code"], staff)
        self.assertEqual(changed["code"], new)
        late = self.adult_client("+998935554444", "Kechikkan")
        self.assertEqual(late.post("/api/v1/kinder/groups/join/", {"code": staff}, format="json").data["code"], "invalid_code")

    def test_a_parent_never_sees_the_teachers_code(self):
        enrollment = self.joined()
        card = self.client.get(f"/api/v1/children/{self.child_id}/kinder/")
        self.assertNotIn(self.group["staff_code"], str(card.data))
        self.assertNotIn("staff_code", str(self.client.get(f"/api/v1/kinder/enrollments/{enrollment}/thread/").data))


class NotesTests(KinderTestCase):
    def test_food_note_reaches_the_teacher_who_sees_and_answers(self):
        enrollment = self.joined()
        self.teacher.put(f"/api/v1/kinder/groups/{self.group['id']}/menu/", {"items": ["Sutli guruch boʻtqa", "Mastava"]}, format="json")
        [card] = self.client.get(f"/api/v1/children/{self.child_id}/kinder/").data
        self.assertEqual(card["menu"], ["Sutli guruch boʻtqa", "Mastava"])
        answer = self.note(enrollment, kind="food", items=["Sutli guruch boʻtqa"], text="Kecha qorni ogʻridi.", sms_wanted=True)
        self.assertEqual(answer.status_code, 201, answer.data)
        [push] = self.pushes("kinder_note")
        self.assertEqual((push.token, push.title), ("teacher-token", "Amir: Ovqat"))
        self.assertEqual(push.body, "bermang: Sutli guruch boʻtqa. Kecha qorni ogʻridi.")
        day = self.teacher_day()
        self.assertEqual((day["unread"], [n["kind"] for n in day["notes"]]), (1, ["food"]))
        note_id = answer.data["id"]
        self.assertEqual(self.teacher.post(f"/api/v1/kinder/notes/{note_id}/seen/").status_code, 200)
        with self.captureOnCommitCallbacks(execute=True):
            reply = self.teacher.post(f"/api/v1/kinder/enrollments/{enrollment}/replies/",
                                      {"text": "Tushundim, mastava beraman.", "note": note_id}, format="json")
        self.assertEqual(reply.status_code, 201, reply.data)
        [told] = self.pushes("kinder_reply")
        self.assertEqual((told.token, told.title), ("parent-token", "Dilnoza Karimova javob berdi"))
        # The parent's card: seen, the answer unread until the thread is opened.
        [card] = self.client.get(f"/api/v1/children/{self.child_id}/kinder/").data
        self.assertEqual(card["unread"], 1)
        self.assertIsNotNone(card["today"][0]["note"]["seen_at"])
        thread = self.client.get(f"/api/v1/kinder/enrollments/{enrollment}/thread/").data
        self.assertEqual([item["type"] for item in thread], ["note", "reply"])
        self.assertEqual(self.client.get(f"/api/v1/children/{self.child_id}/kinder/").data[0]["unread"], 0)

    def test_medicine_given_and_always_becomes_standing(self):
        enrollment = self.joined()
        note = self.note(enrollment, kind="medicine", medicine="Yoʻtal siropi", dose="5 ml", at_time="12:00").data
        with self.captureOnCommitCallbacks(execute=True):
            self.teacher.post(f"/api/v1/kinder/notes/{note['id']}/done/")
        [given] = self.pushes("kinder_given")
        self.assertEqual(given.title, "Amirga dori berildi")
        self.note(enrollment, kind="food", text="Sut ichmaydi", span="always")
        self.assertEqual(StandingNote.objects.get().text, "Sut ichmaydi")
        self.assertEqual([s["text"] for s in self.teacher_day()["standing"]], ["Sut ichmaydi"])
        self.assertEqual(self.note(enrollment, kind="medicine").data["code"], "note_empty")

    def test_absent_until_a_date_marks_the_days(self):
        enrollment = self.joined()
        until = (services.today() + timedelta(days=2)).isoformat()
        self.assertEqual(self.note(enrollment, kind="absent", text="Shamollagan", span="days", until=until).status_code, 201)
        self.assertEqual(Attendance.objects.filter(status="absent").count(), 3)
        self.assertEqual(self.teacher_day()["counts"], {"present": 0, "absent": 1, "unmarked": 0, "total": 1})

    def test_arrived_and_picked_up(self):
        self.joined()
        url = f"/api/v1/kinder/groups/{self.group['id']}/attendance/"
        with self.captureOnCommitCallbacks(execute=True):
            self.teacher.post(url, {"child": self.child_id, "status": "present"}, format="json")
            self.teacher.post(url, {"child": self.child_id, "status": "present"}, format="json")  # pressed twice
            self.teacher.post(url, {"child": self.child_id, "status": "left", "picked_by": "bobosi"}, format="json")
        self.assertEqual(len(self.pushes("kinder_arrived")), 1)
        [left] = self.pushes("kinder_left")
        self.assertTrue(left.body.startswith("bobosi · "))
        self.assertEqual(self.teacher_day()["counts"]["present"], 1)

    def test_announcement_and_inbox(self):
        enrollment = self.joined()
        with self.captureOnCommitCallbacks(execute=True):
            self.teacher.post(f"/api/v1/kinder/groups/{self.group['id']}/announcements/", {"text": "Ertaga tibbiy koʻrik"}, format="json")
            self.client.post(f"/api/v1/kinder/enrollments/{enrollment}/replies/", {"text": "Rahmat!"}, format="json")
        [news] = self.pushes("kinder_announcement")
        self.assertEqual((news.token, news.title), ("parent-token", "Quyoshcha: eʼlon"))
        [msg] = self.pushes("kinder_parent_message")
        self.assertEqual(msg.token, "teacher-token")
        [row] = self.teacher.get(f"/api/v1/kinder/groups/{self.group['id']}/inbox/").data
        self.assertEqual((row["child"], row["last"], row["unread"]), ("Amir", "Rahmat!", 1))
        self.assertEqual(self.client.get(f"/api/v1/children/{self.child_id}/kinder/").data[0]["announcements"][0]["text"], "Ertaga tibbiy koʻrik")


class PrivacyTests(KinderTestCase):
    def test_the_teacher_sees_only_the_group(self):
        enrollment = self.joined()
        # Nothing of the family: not the child, not the location, not the tasks.
        self.assertEqual(self.teacher.get(f"/api/v1/children/{self.child_id}/").status_code, 404)
        self.assertEqual(self.teacher.get(f"/api/v1/children/{self.child_id}/location/").status_code, 404)
        self.assertEqual(self.teacher.get(f"/api/v1/children/{self.child_id}/kinder/").status_code, 404)
        # Another teacher sees nothing of this group.
        other = self.adult_client("+998935554444", "Boshqa")
        other.post("/api/v1/kinder/groups/", {"name": "Boshqa"}, format="json")
        self.assertEqual(other.get(f"/api/v1/kinder/enrollments/{enrollment}/thread/").status_code, 404)
        self.assertEqual(other.get(f"/api/v1/kinder/groups/{self.group['id']}/today/").status_code, 404)
        # A grandparent reads, but only parents write.
        grandma = self.guardian()
        self.assertEqual(grandma.get(f"/api/v1/kinder/enrollments/{enrollment}/thread/").status_code, 200)
        self.assertEqual(grandma.post(f"/api/v1/kinder/enrollments/{enrollment}/notes/", {"kind": "other", "text": "x"}, format="json").status_code, 403)
        # A teacher does not write notes, only replies.
        self.assertEqual(self.teacher.post(f"/api/v1/kinder/enrollments/{enrollment}/notes/", {"kind": "other", "text": "x"}, format="json").status_code, 403)


class SmsTeacherTests(KinderTestCase):
    def test_a_teacher_without_the_app_gets_sms_and_answers_on_the_page(self):
        answer = self.client.post(f"/api/v1/children/{self.child_id}/kinder/contact/", {"name": "Malika opa", "phone": "90 123 45 67"}, format="json")
        self.assertEqual(answer.status_code, 201, answer.data)
        self.assertEqual((answer.data["by_sms"], answer.data["teacher"], answer.data["contact_phone"]), (True, "Malika opa", "+998901234567"))
        enrollment = Enrollment.objects.get(pk=answer.data["id"])
        self.note(enrollment.pk, kind="pickup", person="bobosi", at_time="17:00")
        [(phone, text)] = MemorySmsBackend.outbox
        link = f"https://birga.test/t/{enrollment.contact_token}/"
        self.assertEqual(phone, "+998901234567")
        self.assertEqual(text, f"Birga: Amir haqida (Olib ketish): bobosi olib ketadi, soat 17:00. Javob: {link}")
        page = self.client.get(f"/t/{enrollment.contact_token}/")
        self.assertContains(page, "bobosi olib ketadi")
        note = Note.objects.get()
        self.client.post(f"/t/{enrollment.contact_token}/", {"action": "seen", "note": str(note.pk)})
        self.assertIsNotNone(Note.objects.get().seen_at)
        with self.captureOnCommitCallbacks(execute=True):
            sent = self.client.post(f"/t/{enrollment.contact_token}/", {"action": "reply", "text": "Xoʻp, kutaman."})
        self.assertEqual(sent.status_code, 302)
        self.assertEqual(Reply.objects.get().text, "Xoʻp, kutaman.")
        [told] = self.pushes("kinder_reply")
        self.assertEqual(told.title, "Malika opa javob berdi")
        self.assertEqual(self.client.get("/t/nonsense-token-here/").status_code, 404)

    def test_unseen_for_15_minutes_goes_by_sms_once(self):
        enrollment = self.joined()
        self.note(enrollment, kind="other", text="Bugun erta olib ketamiz", sms_wanted=True)
        self.assertEqual(services.remind(), 0)  # not yet late
        Note.objects.update(created_at=timezone.now() - timedelta(minutes=16))
        self.assertEqual(services.remind(), 1)
        [(phone, text)] = MemorySmsBackend.outbox[-1:]
        self.assertEqual(phone, TEACHER_PHONE)
        self.assertIn("Bugun erta olib ketamiz", text)
        self.assertEqual(services.remind(), 0)  # once only


class LanguageTests(KinderTestCase):
    def test_the_teacher_reads_in_their_language(self):
        User.objects.filter(phone=TEACHER_PHONE).update(language="ru")
        enrollment = self.joined()
        self.note(enrollment, kind="absent")
        [push] = self.pushes("kinder_note")
        self.assertEqual((push.title, push.body), ("Amir: Не придёт", "сегодня не придёт."))
        self.assertEqual(Membership.objects.count(), 1)


class KeepingTests(KinderTestCase):
    def test_old_records_go_and_the_allergy_stays(self):
        from io import StringIO

        from django.core.management import call_command

        from .models import Announcement, Group, Menu

        enrollment = self.joined()
        self.note(enrollment, kind="food", text="Yongʻoq bermang", span="always")
        old = self.note(enrollment, kind="food", text="Sut ichmasin").data
        fresh = self.note(enrollment, kind="pickup", person="Bobosi").data
        long_ago = services.today() - timedelta(days=100)
        Note.objects.filter(pk=old["id"]).update(date=long_ago)
        Reply.objects.create(enrollment_id=enrollment, by_teacher=True, text="Tushundim")
        Reply.objects.update(created_at=timezone.now() - timedelta(days=100))
        Attendance.objects.create(group_id=self.group["id"], child_id=self.child_id, date=long_ago, status="present")
        Menu.objects.create(group_id=self.group["id"], date=long_ago, items=["Mastava"])
        Announcement.objects.create(group_id=self.group["id"], text="Eski eʼlon")
        Announcement.objects.update(created_at=timezone.now() - timedelta(days=100))
        closed = Group.objects.create(name="Eski", code="ESKI01", staff_code="ESKI0001", is_active=False)
        Group.objects.filter(pk=closed.pk).update(updated_at=timezone.now() - timedelta(days=40))

        out = StringIO()
        call_command("cleanup", stdout=out)

        left = {str(i) for i in Note.objects.values_list("id", flat=True)}
        self.assertNotIn(str(old["id"]), left)
        self.assertIn(str(fresh["id"]), left)
        self.assertEqual(StandingNote.objects.get().text, "Yongʻoq bermang")  # an allergy stays while the child is there
        self.assertFalse(Reply.objects.exists() or Attendance.objects.exists() or Menu.objects.exists() or Announcement.objects.exists())
        self.assertFalse(Group.objects.filter(pk=closed.pk).exists())
        self.assertTrue(Group.objects.filter(pk=self.group["id"]).exists())
        self.assertIn("old kindergarten notes deleted: 1", out.getvalue())

        # A child who left: kept a month (the parent may come back), then deleted with everything.
        self.client.delete(f"/api/v1/kinder/enrollments/{enrollment}/")
        call_command("cleanup", stdout=StringIO())
        self.assertTrue(Enrollment.objects.filter(pk=enrollment).exists())
        Enrollment.objects.filter(pk=enrollment).update(ended_at=timezone.now() - timedelta(days=31))
        call_command("cleanup", stdout=StringIO())
        self.assertFalse(Enrollment.objects.filter(pk=enrollment).exists())
        self.assertFalse(StandingNote.objects.exists())


class AnnouncementAnswerTests(KinderTestCase):
    def post_news(self, text, ask):
        with self.captureOnCommitCallbacks(execute=True):
            answer = self.teacher.post(f"/api/v1/kinder/groups/{self.group['id']}/announcements/", {"text": text, "ask": ask}, format="json")
        self.assertEqual(answer.status_code, 201, answer.data)
        return answer.data

    def news_for_teacher(self):
        return self.teacher.get(f"/api/v1/kinder/groups/{self.group['id']}/announcements/").data

    def test_the_teacher_sees_who_answered(self):
        enrollment = self.joined()
        item = self.post_news("Juma kuni sayohatga boradimi?", True)
        self.assertEqual((item["counts"]["total"], item["waiting"]), (1, ["Amir"]))
        [mine] = self.client.get(f"/api/v1/children/{self.child_id}/kinder/").data[0]["announcements"]
        self.assertEqual((mine["ask"], mine["seen"], mine["answer"]), (True, False, ""))
        url = f"/api/v1/kinder/announcements/{item['id']}/answer/"
        self.assertEqual(self.client.post(url, {"enrollment": enrollment, "answer": "seen"}, format="json").status_code, 200)
        answer = self.client.post(url, {"enrollment": enrollment, "answer": "yes"}, format="json")
        self.assertEqual((answer.status_code, answer.data["answer"], answer.data["seen"]), (200, "yes", True))
        [row] = self.news_for_teacher()
        self.assertEqual(row["counts"], {"total": 1, "seen": 1, "yes": 1, "no": 0})
        self.assertEqual(row["waiting"], [])
        # Changing the mind is fine.
        self.client.post(url, {"enrollment": enrollment, "answer": "no"}, format="json")
        self.assertEqual(self.news_for_teacher()[0]["counts"]["no"], 1)

    def test_no_question_means_only_seen(self):
        enrollment = self.joined()
        item = self.post_news("Ertaga dars soat 9 da", False)
        url = f"/api/v1/kinder/announcements/{item['id']}/answer/"
        self.assertEqual(self.client.post(url, {"enrollment": enrollment, "answer": "yes"}, format="json").status_code, 400)
        self.client.post(url, {"enrollment": enrollment, "answer": "seen"}, format="json")
        self.assertEqual(self.news_for_teacher()[0]["waiting"], [])

    def test_strangers_and_teachers_cannot_answer(self):
        enrollment = self.joined()
        item = self.post_news("Savol", True)
        url = f"/api/v1/kinder/announcements/{item['id']}/answer/"
        stranger = self.adult_client("+998935553333", "Begona")
        self.assertEqual(stranger.post(url, {"enrollment": enrollment, "answer": "yes"}, format="json").status_code, 404)
        self.assertEqual(self.teacher.post(url, {"enrollment": enrollment, "answer": "yes"}, format="json").status_code, 404)


class ClassHomeworkTests(KinderTestCase):
    def give(self, **fields):
        body = {"subject": "Matematika", "text": "45-bet, 3-mashq", "due_date": str(services.today() + timedelta(days=1))}
        body.update(fields)
        with self.captureOnCommitCallbacks(execute=True):
            return self.teacher.post(f"/api/v1/kinder/groups/{self.group['id']}/homework/", body, format="json")

    def test_the_teachers_spelling_finds_the_childs_subject(self):
        # The apostrophe of oʻ is typed in many ways, and a teacher's spelling is not the family's.
        self.joined()
        self.give(subject="Oʻzbek tili", text="12-bet")
        self.give(subject="O'zbek  tili.", text="13-bet")
        self.give(subject="o`zbek tili", text="14-bet")
        names = [s["name"] for s in self.client.get(f"/api/v1/children/{self.child_id}/diary/").data["subjects"]]
        self.assertEqual(names.count("Oʻzbek tili"), 1, names)
        self.assertEqual(len([n for n in names if "zbek" in n]), 1, names)

    def test_homework_lands_in_every_childs_diary(self):
        self.joined()
        answer = self.give()
        self.assertEqual(answer.status_code, 201, answer.data)
        self.assertEqual((answer.data["total"], answer.data["done"]), (1, 0))
        [push] = self.pushes("kinder_homework")
        self.assertEqual((push.token, push.title), ("parent-token", "Quyoshcha: Matematika boʻyicha vazifa"))
        diary = self.client.get(f"/api/v1/children/{self.child_id}/diary/").data
        [work] = diary["homework"]
        self.assertEqual((work["text"], work["from_class"]), ("45-bet, 3-mashq", "Quyoshcha"))
        [subject] = [s for s in diary["subjects"] if s["id"] == work["subject"]]
        self.assertEqual(subject["name"], "Matematika")
        # A second homework in the same subject (other letter case) reuses the child's subject.
        self.give(subject="matematika", text="46-bet")
        self.assertEqual(len([s for s in self.client.get(f"/api/v1/children/{self.child_id}/diary/").data["subjects"]]), len(diary["subjects"]))
        # Done in the diary shows to the teacher.
        self.client.patch(f"/api/v1/children/{self.child_id}/diary/homework/{work['id']}/", {"done": True}, format="json")
        rows = self.teacher.get(f"/api/v1/kinder/groups/{self.group['id']}/homework/").data
        self.assertEqual(sorted((r["text"], r["done"]) for r in rows), [("45-bet, 3-mashq", 1), ("46-bet", 0)])

    def test_taking_it_back_removes_the_copies(self):
        self.joined()
        item = self.give().data
        url = f"/api/v1/kinder/groups/{self.group['id']}/homework/{item['id']}/"
        with self.captureOnCommitCallbacks(execute=True):
            self.assertEqual(self.teacher.delete(url).status_code, 204)
        self.assertEqual(self.client.get(f"/api/v1/children/{self.child_id}/diary/").data["homework"], [])

    def test_dates_and_who_may_give(self):
        self.joined()
        self.assertEqual(self.give(due_date=str(services.today() - timedelta(days=1))).status_code, 400)
        url = f"/api/v1/kinder/groups/{self.group['id']}/homework/"
        body = {"subject": "Ona tili", "text": "Sheʼr yodlash", "due_date": str(services.today())}
        self.assertEqual(self.client.post(url, body, format="json").status_code, 404)
