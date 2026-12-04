import os
import shutil
import tempfile
import time
from datetime import date, timedelta
from io import StringIO
from unittest import mock

from django.core.files.uploadedfile import SimpleUploadedFile
from django.core.management import CommandError, call_command
from django.test import override_settings
from django.utils import timezone

from common.dates import family_today
from accounts.models import User
from families.models import Child, Family, Membership
from families.tests import FamilyTestCase
from rest_framework.test import APIClient
from rewards.models import PointEntry
from rules.models import ScreenRule

from . import photos
from .models import Task, TaskSubmission, TaskTemplate
from .views import PhotoUploadThrottle

PNG = b"\x89PNG\r\n\x1a\n" + b"\x00" * 64
JPEG = b"\xff\xd8\xff\xe0" + b"\x00" * 64

# 2026-12-05 is a Saturday, 2026-12-07 a Monday.
SATURDAY = date(2026, 12, 5)
MONDAY = date(2026, 12, 7)


class TaskTestCase(FamilyTestCase):
    def setUp(self):
        super().setUp()
        self.media = tempfile.mkdtemp()
        self.media_override = override_settings(MEDIA_ROOT=self.media)
        self.media_override.enable()
        self.child_id = self.add_child("Amir")
        self.phone = self.connect_phone(self.child_id)
        self.today = family_today(self.family)

    def tearDown(self):
        self.media_override.disable()
        shutil.rmtree(self.media, ignore_errors=True)
        super().tearDown()

    def give_task(self, **fields):
        body = {"child": self.child_id, "title": "Read a book", "requires_photo": False, **fields}
        body = {k: v for k, v in body.items() if v is not None}
        response = self.client.post(f"/api/v1/families/{self.family_id}/tasks/", body, format="json")
        self.assertEqual(response.status_code, 201, response.data)
        return response.data

    def upload(self, data=PNG, name="photo.png", client=None):
        photo = SimpleUploadedFile(name, data, content_type="image/png")
        return (client or self.phone).post("/api/v1/device/photos/", {"photo": photo}, format="multipart")

    def submit(self, task_id, for_date=None, photo_key="", client=None):
        body = {"for_date": (for_date or self.today).isoformat(), "photo_key": photo_key}
        return (client or self.phone).post(f"/api/v1/device/tasks/{task_id}/submit/", body, format="json")

    def hand_in(self, task_id, for_date=None):
        response = self.submit(task_id, for_date)
        self.assertIn(response.status_code, (200, 201), response.data)
        return response.data["id"]

    def approve(self, submission_id, client=None):
        return (client or self.client).post(f"/api/v1/submissions/{submission_id}/approve/", {}, format="json")

    def day(self, on: date, client=None):
        response = (client or self.client).get(f"/api/v1/children/{self.child_id}/day/", {"date": on.isoformat()})
        self.assertEqual(response.status_code, 200, response.data)
        return [t["title"] for t in response.data["tasks"]]

    def guardian(self) -> APIClient:
        """A grandparent in the family: may look, may not change."""
        user = User.objects.create_user("+998935550000")
        Membership.objects.create(family=self.family, user=user, role=Membership.Role.GUARDIAN)
        client = APIClient()
        client.force_authenticate(user)
        return client


class TemplateAndCreateTests(TaskTestCase):
    def test_twenty_templates_in_three_languages(self):
        templates = self.client.get("/api/v1/task-templates/").data
        self.assertEqual(len(templates), 20)
        self.assertTrue(all(t["title_uz"] and t["title_ru"] and t["title_en"] for t in templates))
        self.assertEqual({t["category"] for t in templates}, {"home", "study", "sport", "hygiene", "family"})

    def test_uzbek_names_use_the_right_letters(self):
        """oʻ and gʻ with U+02BB, as in the app's own texts: no plain or curly apostrophe."""
        names = list(TaskTemplate.objects.values_list("title_uz", flat=True))
        self.assertEqual(len(names), 30)
        self.assertFalse([name for name in names if "'" in name or "\u2019" in name or "\u2018" in name])
        self.assertTrue(TaskTemplate.objects.filter(title_uz="20 daqiqa kitob o\u02bbqish").exists())
        self.assertTrue(TaskTemplate.objects.filter(title_uz="Buvi yoki bobosiga qo\u02bbng\u02bbiroq qilish").exists())

    def test_task_from_template_copies_its_values(self):
        template = TaskTemplate.objects.get(title_en="Tidy your room")
        task = self.give_task(template=str(template.pk), title=None, requires_photo=None)
        self.assertEqual(task["title"], "Xonani yig\u02bbishtirish")  # the parent's language is Uzbek
        self.assertEqual(task["points"], 10)
        self.assertTrue(task["requires_photo"])
        self.assertEqual(task["start_date"], self.today.isoformat())

    def test_values_sent_with_a_template_win(self):
        template = TaskTemplate.objects.get(title_en="Tidy your room")
        task = self.give_task(template=str(template.pk), points=50, title="Room, properly")
        self.assertEqual((task["title"], task["points"]), ("Room, properly", 50))

    def test_own_task_takes_the_bonus_from_the_rule(self):
        self.client.patch(f"/api/v1/children/{self.child_id}/screen-rule/", {"bonus_per_task_minutes": 25}, format="json")
        self.assertEqual(self.give_task()["bonus_minutes"], 25)

    def test_title_or_template_is_required(self):
        url = f"/api/v1/families/{self.family_id}/tasks/"
        response = self.client.post(url, {"child": self.child_id}, format="json")
        self.assertEqual(response.data["code"], "title_required")

    def test_end_before_start_is_refused(self):
        url = f"/api/v1/families/{self.family_id}/tasks/"
        body = {"child": self.child_id, "title": "X", "start_date": "2026-12-10", "end_date": "2026-12-01"}
        self.assertEqual(self.client.post(url, body, format="json").data["code"], "invalid_dates")

    def test_child_of_another_family_is_refused(self):
        other_family = Family.objects.create(name="B", created_by=self.family.created_by)
        other = Child.objects.create(family=other_family, name="X")
        url = f"/api/v1/families/{self.family_id}/tasks/"
        response = self.client.post(url, {"child": str(other.pk), "title": "X"}, format="json")
        self.assertEqual(response.data["code"], "invalid_child")

    def test_guardian_sees_but_cannot_give_tasks(self):
        self.give_task()
        guardian = self.guardian()
        self.assertEqual(len(guardian.get(f"/api/v1/families/{self.family_id}/tasks/").data), 1)
        body = {"child": self.child_id, "title": "X"}
        self.assertEqual(guardian.post(f"/api/v1/families/{self.family_id}/tasks/", body, format="json").status_code, 403)

    def test_stranger_gets_404(self):
        task = self.give_task()
        self.assertEqual(self.other_adult().get(f"/api/v1/tasks/{task['id']}/").status_code, 404)

    def test_archived_task_leaves_the_list_but_keeps_history(self):
        task = self.give_task()
        self.approve(self.hand_in(task["id"]))
        self.assertEqual(self.client.delete(f"/api/v1/tasks/{task['id']}/").status_code, 204)
        self.assertEqual(self.client.get(f"/api/v1/families/{self.family_id}/tasks/").data, [])
        archived = self.client.get(f"/api/v1/families/{self.family_id}/tasks/", {"archived": "true"}).data
        self.assertEqual(len(archived), 1)
        self.assertEqual(TaskSubmission.objects.count(), 1)
        self.assertEqual(self.day(self.today), [])

    def test_edit_task(self):
        task = self.give_task()
        response = self.client.patch(f"/api/v1/tasks/{task['id']}/", {"points": 30, "repeat": "weekdays"}, format="json")
        self.assertEqual((response.data["points"], response.data["repeat"]), (30, "weekdays"))


class ScheduleTests(TaskTestCase):
    def test_repeat_rules(self):
        self.give_task(title="Daily", repeat="daily", start_date="2026-12-01")
        self.give_task(title="School days", repeat="weekdays", start_date="2026-12-01")
        self.give_task(title="Mondays", repeat="weekly", start_date="2026-11-30")
        self.give_task(title="Until Sunday", repeat="daily", start_date="2026-12-01", end_date="2026-12-06")
        self.assertEqual(sorted(self.day(SATURDAY)), ["Daily", "Until Sunday"])
        self.assertEqual(sorted(self.day(MONDAY)), ["Daily", "Mondays", "School days"])
        self.assertEqual(self.day(date(2026, 11, 30)), ["Mondays"])

    def test_once_task_waits_until_handed_in(self):
        start = self.today - timedelta(days=1)
        task = self.give_task(title="Once", repeat="once", start_date=start.isoformat())
        self.assertEqual(self.day(start), ["Once"])
        self.assertEqual(self.day(self.today), ["Once"])
        self.hand_in(task["id"], start)
        self.assertEqual(self.day(self.today + timedelta(days=1)), [])
        self.assertEqual(self.day(start), ["Once"])  # the day it was done still shows it

    def test_child_sees_its_day_with_status(self):
        task = self.give_task()
        listing = self.phone.get("/api/v1/device/tasks/").data
        self.assertEqual(listing["date"], self.today.isoformat())
        self.assertIsNone(listing["tasks"][0]["submission"])
        self.hand_in(task["id"])
        listing = self.phone.get("/api/v1/device/tasks/").data
        self.assertEqual(listing["tasks"][0]["submission"]["status"], "pending")

    def test_waiting_phone_cannot_read_tasks(self):
        response = self.pair(self.pairing_code(self.child_id))
        waiting = self.device_client(response.data["device_token"])
        self.assertEqual(waiting.get("/api/v1/device/tasks/").status_code, 403)


class PhotoTests(TaskTestCase):
    def test_upload_and_hand_in_with_photo(self):
        task = self.give_task(requires_photo=True)
        self.assertEqual(self.submit(task["id"]).data["code"], "photo_required")
        upload = self.upload()
        self.assertEqual(upload.status_code, 201, upload.data)
        key = upload.data["photo_key"]
        self.assertTrue(key.startswith(f"tasks/{self.child_id}/") and key.endswith(".png"))
        response = self.submit(task["id"], photo_key=key)
        self.assertEqual(response.status_code, 201, response.data)
        self.assertTrue(response.data["has_photo"])

        pending = self.client.get(f"/api/v1/families/{self.family_id}/submissions/").data
        self.assertEqual(len(pending), 1)
        photo = self.client.get(pending[0]["photo_url"])
        self.assertEqual(photo.status_code, 200)
        self.assertEqual(photo["Content-Type"], "image/png")
        self.assertEqual(b"".join(photo.streaming_content), PNG)
        self.assertEqual(self.other_adult().get(pending[0]["photo_url"]).status_code, 404)

    def test_jpeg_is_accepted_and_other_files_are_not(self):
        self.assertTrue(self.upload(JPEG, "p.jpg").data["photo_key"].endswith(".jpg"))
        self.assertEqual(self.upload(b"#!/bin/sh\nrm -rf /", "x.png").data["code"], "invalid_photo")

    @override_settings(TASK_PHOTO_MAX_BYTES=100)
    def test_large_photo_is_refused(self):
        response = self.upload(PNG + b"\x00" * 200)
        self.assertEqual((response.status_code, response.data["code"]), (413, "photo_too_large"))

    def test_photo_of_another_child_cannot_be_used(self):
        task = self.give_task(requires_photo=True)
        other_child = Child.objects.create(family=self.family, name="Sara")
        name = "0" * 32 + ".png"
        key = f"tasks/{other_child.pk}/{name}"
        os.makedirs(os.path.join(self.media, "tasks", str(other_child.pk)))
        with open(os.path.join(self.media, key), "wb") as f:
            f.write(PNG)
        self.assertEqual(self.submit(task["id"], photo_key=key).data["code"], "invalid_photo")
        sneaky = f"tasks/{self.child_id}/../{other_child.pk}/{name}"
        self.assertEqual(self.submit(task["id"], photo_key=sneaky).data["code"], "invalid_photo")

    def test_only_an_uploaded_file_is_a_photo_key(self):
        """A key comes back from the phone. A folder or any other path must never be taken for a photo."""
        task = self.give_task(requires_photo=True)
        own = self.upload().data["photo_key"]
        folder = f"tasks/{self.child_id}/"
        for key in [folder, folder.rstrip("/"), folder + ".", own + "/", own.upper(), "/etc/passwd", own.replace(".png", ".sh")]:
            response = self.submit(task["id"], photo_key=key)
            self.assertEqual((response.status_code, response.data["code"]), (400, "invalid_photo"), key)
        self.assertFalse(TaskSubmission.objects.exists())
        self.assertEqual(self.submit(task["id"], photo_key=own).status_code, 201)

    def test_bad_key_in_the_database_harms_nothing(self):
        """A hand-in that somehow carries a folder as its key: no error for the parent, and the
        hourly cleanup neither stops nor removes the folder with the other photos in it."""
        task = self.give_task(requires_photo=True)
        good = self.upload().data["photo_key"]
        submission_id = self.submit(task["id"], photo_key=good).data["id"]
        folder = f"tasks/{self.child_id}/"
        TaskSubmission.objects.filter(pk=submission_id).update(
            photo_key=folder, submitted_at=timezone.now() - timedelta(days=8)
        )
        photo = self.client.get(f"/api/v1/submissions/{submission_id}/photo/")
        self.assertEqual((photo.status_code, photo.data["code"]), (404, "photo_gone"))
        out = StringIO()
        call_command("cleanup", stdout=out)
        self.assertIn("task photos deleted: 1", out.getvalue())
        self.assertEqual(TaskSubmission.objects.get(pk=submission_id).photo_key, "")
        self.assertTrue(os.path.exists(os.path.join(self.media, good)))  # a fresh upload: not swept yet

    def test_cleanup_goes_on_when_one_step_fails(self):
        task = self.give_task(requires_photo=True)
        submission_id = self.submit(task["id"], photo_key=self.upload().data["photo_key"]).data["id"]
        TaskSubmission.objects.filter(pk=submission_id).update(submitted_at=timezone.now() - timedelta(days=8))
        out = StringIO()
        broken = mock.patch("families.management.commands.cleanup.delete_in_batches", side_effect=OSError("disk"))
        with broken, self.assertLogs("families.management.commands.cleanup", level="ERROR"):
            with self.assertRaises(CommandError) as failure:
                call_command("cleanup", stdout=out)
        self.assertIn("sign-in codes deleted", str(failure.exception))
        self.assertIn("sign-in codes deleted: FAILED", out.getvalue())
        self.assertIn("task photos deleted: 1", out.getvalue())  # the later steps still ran
        self.assertEqual(TaskSubmission.objects.get(pk=submission_id).photo_key, "")

    def test_a_photo_that_will_not_delete_does_not_raise(self):
        key = self.upload().data["photo_key"]
        with mock.patch("django.core.files.storage.FileSystemStorage.delete", side_effect=OSError("busy")):
            with self.assertLogs("tasks.photos", level="ERROR"):
                photos.delete(key)

    def test_uploads_are_capped_per_child_not_per_address(self):
        with mock.patch.object(PhotoUploadThrottle, "THROTTLE_RATES", {"photo": "3/day"}):
            statuses = [self.upload().status_code for _ in range(5)]
            self.assertEqual(statuses, [201, 201, 201, 429, 429])
            # Another child's phone behind the same address still uploads.
            sara = Child.objects.create(family=self.family, name="Sara")
            other_phone = self.connect_phone(str(sara.pk))
            self.assertEqual(self.upload(client=other_phone).status_code, 201)

    def test_new_photo_replaces_the_old_one(self):
        task = self.give_task(requires_photo=True)
        first = self.upload().data["photo_key"]
        self.submit(task["id"], photo_key=first)
        second = self.upload().data["photo_key"]
        with self.captureOnCommitCallbacks(execute=True):
            self.assertEqual(self.submit(task["id"], photo_key=second).status_code, 200)
        self.assertFalse(os.path.exists(os.path.join(self.media, first)))
        self.assertTrue(os.path.exists(os.path.join(self.media, second)))

    def test_cleanup_deletes_photos_after_seven_days(self):
        task = self.give_task(requires_photo=True)
        key = self.upload().data["photo_key"]
        submission_id = self.submit(task["id"], photo_key=key).data["id"]
        orphan = self.upload().data["photo_key"]  # uploaded, never handed in
        TaskSubmission.objects.filter(pk=submission_id).update(submitted_at=timezone.now() - timedelta(days=8))
        old = time.time() - 8 * 86400
        os.utime(os.path.join(self.media, orphan), (old, old))

        out = StringIO()
        call_command("cleanup", stdout=out)
        self.assertIn("task photos deleted: 1", out.getvalue())
        self.assertIn("unused photo files deleted: 1", out.getvalue())
        self.assertEqual(TaskSubmission.objects.get(pk=submission_id).photo_key, "")
        self.assertFalse(os.path.exists(os.path.join(self.media, key)))
        self.assertFalse(os.path.exists(os.path.join(self.media, orphan)))
        submission = self.client.get(f"/api/v1/families/{self.family_id}/submissions/").data[0]
        self.assertIsNone(submission["photo_url"])
        self.assertEqual(self.client.get(f"/api/v1/submissions/{submission_id}/photo/").data["code"], "photo_gone")


class HandInTests(TaskTestCase):
    def test_retry_is_safe(self):
        task = self.give_task()
        first = self.submit(task["id"])
        second = self.submit(task["id"])
        self.assertEqual((first.status_code, second.status_code), (201, 200))
        self.assertEqual(first.data["id"], second.data["id"])
        self.assertEqual(TaskSubmission.objects.count(), 1)

    def test_yesterday_is_allowed_older_is_not(self):
        task = self.give_task(start_date=(self.today - timedelta(days=5)).isoformat())
        self.assertEqual(self.submit(task["id"], self.today - timedelta(days=1)).status_code, 201)
        self.assertEqual(self.submit(task["id"], self.today - timedelta(days=2)).data["code"], "invalid_date")
        self.assertEqual(self.submit(task["id"], self.today + timedelta(days=1)).data["code"], "invalid_date")

    def test_task_not_due_that_day(self):
        task = self.give_task(start_date=(self.today + timedelta(days=3)).isoformat())
        self.assertEqual(self.submit(task["id"]).data["code"], "task_not_due")

    def test_another_childs_task_is_not_found(self):
        other = Task.objects.create(
            family=self.family,
            child=Child.objects.create(family=self.family, name="Sara"),
            title="X",
            requires_photo=False,
            start_date=self.today,
            created_by=self.family.created_by,
        )
        self.assertEqual(self.submit(other.pk).status_code, 404)

    def test_rejected_task_can_be_handed_in_again(self):
        task = self.give_task()
        submission_id = self.hand_in(task["id"])
        rejected = self.client.post(f"/api/v1/submissions/{submission_id}/reject/", {"note": "Not finished"}, format="json")
        self.assertEqual((rejected.data["status"], rejected.data["review_note"]), ("rejected", "Not finished"))
        child_view = self.phone.get("/api/v1/device/tasks/").data["tasks"][0]["submission"]
        self.assertEqual((child_view["status"], child_view["review_note"]), ("rejected", "Not finished"))
        again = self.submit(task["id"])
        self.assertEqual((again.status_code, again.data["status"], again.data["review_note"]), (200, "pending", ""))

    def test_approved_task_cannot_be_rejected_or_sent_again(self):
        task = self.give_task(requires_photo=True)
        key = self.upload().data["photo_key"]
        submission_id = self.submit(task["id"], photo_key=key).data["id"]
        self.approve(submission_id)
        self.assertEqual(self.client.post(f"/api/v1/submissions/{submission_id}/reject/").status_code, 409)
        self.assertEqual(self.submit(task["id"], photo_key=key).status_code, 200)  # a retry of the same hand-in
        new_key = self.upload().data["photo_key"]
        self.assertEqual(self.submit(task["id"], photo_key=new_key).data["code"], "already_approved")


class ApproveTests(TaskTestCase):
    def test_approval_gives_points_and_bonus_once(self):
        task = self.give_task(points=15, bonus_minutes=20)
        submission_id = self.hand_in(task["id"])
        first = self.approve(submission_id)
        self.assertEqual(first.status_code, 200, first.data)
        self.assertEqual((first.data["status"], first.data["points_awarded"], first.data["bonus_minutes_awarded"]), ("approved", 15, 20))
        self.approve(submission_id)  # a second tap changes nothing
        child = Child.objects.get(pk=self.child_id)
        self.assertEqual(child.points_balance, 15)
        self.assertEqual(list(PointEntry.objects.values_list("amount", "reason")), [(15, "task")])
        rules = self.phone.get("/api/v1/device/rules/").data
        self.assertEqual((rules["bonus_minutes_today"], rules["limit_today_minutes"]), (20, 140))

    def test_bonus_stops_at_the_daily_cap(self):
        ScreenRule.objects.create(child_id=self.child_id, bonus_daily_cap_minutes=20)
        awarded = []
        for title in ["A", "B", "C"]:
            task = self.give_task(title=title, bonus_minutes=15)
            awarded.append(self.approve(self.hand_in(task["id"])).data["bonus_minutes_awarded"])
        self.assertEqual(awarded, [15, 5, 0])
        self.assertEqual(self.phone.get("/api/v1/device/rules/").data["bonus_minutes_today"], 20)

    def test_no_bonus_when_turned_off(self):
        ScreenRule.objects.create(child_id=self.child_id, task_bonus_enabled=False)
        task = self.give_task(bonus_minutes=15)
        self.assertEqual(self.approve(self.hand_in(task["id"])).data["bonus_minutes_awarded"], 0)

    def test_guardian_cannot_approve(self):
        submission_id = self.hand_in(self.give_task()["id"])
        self.assertEqual(self.approve(submission_id, client=self.guardian()).status_code, 403)

    def test_review_list_filters(self):
        first = self.hand_in(self.give_task(title="A")["id"])
        self.hand_in(self.give_task(title="B")["id"])
        self.approve(first)
        url = f"/api/v1/families/{self.family_id}/submissions/"
        self.assertEqual([s["task_title"] for s in self.client.get(url).data], ["B"])
        approved = self.client.get(url, {"status": "approved", "child": self.child_id}).data
        self.assertEqual([(s["task_title"], s["child_name"]) for s in approved], [("A", "Amir")])
        self.assertEqual(self.client.get(url, {"status": "lost"}).data["code"], "invalid_status")


class AdultTaskTests(TaskTestCase):
    def setUp(self):
        super().setUp()
        self.me = User.objects.get(phone="+998901234567")

    def own_task(self, client=None, **fields):
        body = {"assignee": str(self.me.pk), "title": "Telefonsiz kechki ovqat", "repeat": "daily", **fields}
        response = (client or self.client).post(f"/api/v1/families/{self.family_id}/tasks/", body, format="json")
        self.assertEqual(response.status_code, 201, response.data)
        return response.data

    def test_parent_templates(self):
        templates = self.client.get("/api/v1/task-templates/", {"audience": "parent"}).data
        self.assertEqual(len(templates), 10)
        template = TaskTemplate.objects.get(title_en="Tell a bedtime story")
        body = {"assignee": str(self.me.pk), "template": str(template.pk)}
        task = self.client.post(f"/api/v1/families/{self.family_id}/tasks/", body, format="json").data
        self.assertEqual((task["title"], task["points"], task["requires_photo"]), ("Uxlashdan oldin ertak aytib berish", 0, False))
        child_template = TaskTemplate.objects.get(title_en="Tidy your room")
        body = {"assignee": str(self.me.pk), "template": str(child_template.pk)}
        self.assertEqual(self.client.post(f"/api/v1/families/{self.family_id}/tasks/", body, format="json").status_code, 400)

    def test_child_or_assignee_not_both(self):
        body = {"assignee": str(self.me.pk), "child": self.child_id, "title": "X"}
        self.assertEqual(self.client.post(f"/api/v1/families/{self.family_id}/tasks/", body, format="json").status_code, 400)

    def test_guardian_adds_own_task_but_not_for_others(self):
        guardian = self.guardian()
        grandma = User.objects.get(phone="+998935550000")
        body = {"assignee": str(grandma.pk), "title": "Nevaraga ertak"}
        self.assertEqual(guardian.post(f"/api/v1/families/{self.family_id}/tasks/", body, format="json").status_code, 201)
        body = {"assignee": str(self.me.pk), "title": "X"}
        self.assertEqual(guardian.post(f"/api/v1/families/{self.family_id}/tasks/", body, format="json").status_code, 403)

    def test_mark_done_and_undo(self):
        task = self.own_task()
        url = f"/api/v1/tasks/{task['id']}/done/"
        done = self.client.post(url, {"for_date": self.today.isoformat()}, format="json")
        self.assertEqual((done.status_code, done.data["status"]), (200, "approved"))
        day = self.client.get(f"/api/v1/families/{self.family_id}/my-day/").data
        self.assertEqual(day["tasks"][0]["submission"]["status"], "approved")
        self.assertEqual(self.client.delete(url + f"?date={self.today.isoformat()}").status_code, 204)
        day = self.client.get(f"/api/v1/families/{self.family_id}/my-day/").data
        self.assertIsNone(day["tasks"][0]["submission"])
        too_old = self.client.post(url, {"for_date": (self.today - timedelta(days=7)).isoformat()}, format="json")
        self.assertEqual(too_old.data["code"], "invalid_date")
        self.assertEqual(self.guardian().post(url, {"for_date": self.today.isoformat()}, format="json").status_code, 403)

    def test_marking_twice_gives_one_mark(self):
        task = self.own_task()
        url = f"/api/v1/tasks/{task['id']}/done/"
        first = self.client.post(url, {"for_date": self.today.isoformat()}, format="json")
        second = self.client.post(url, {"for_date": self.today.isoformat()}, format="json")
        self.assertEqual((second.status_code, second.data["id"]), (200, first.data["id"]))
        self.assertEqual(TaskSubmission.objects.count(), 1)

    def test_own_marks_are_not_reviewed_like_a_childs_hand_in(self):
        task = self.own_task()
        mark = self.client.post(f"/api/v1/tasks/{task['id']}/done/", {"for_date": self.today.isoformat()}, format="json").data
        for action in ["approve", "reject"]:
            response = self.client.post(f"/api/v1/submissions/{mark['id']}/{action}/", {}, format="json")
            self.assertEqual(response.status_code, 404, action)
        self.assertEqual(TaskSubmission.objects.get(pk=mark["id"]).status, "approved")
        child_task = self.give_task(title="Child task")
        self.approve(self.hand_in(child_task["id"]))
        approved = self.client.get(f"/api/v1/families/{self.family_id}/submissions/", {"status": "approved"}).data
        self.assertEqual([s["task_title"] for s in approved], ["Child task"])

    def test_own_tasks_are_listed_apart_from_childrens(self):
        self.own_task()
        self.give_task(title="Child task")
        url = f"/api/v1/families/{self.family_id}/tasks/"
        self.assertEqual([t["title"] for t in self.client.get(url).data], ["Child task"])
        mine = self.client.get(url, {"assignee": "me"}).data
        self.assertEqual([(t["title"], t["assignee"]) for t in mine], [("Telefonsiz kechki ovqat", str(self.me.pk))])
        self.assertEqual(self.phone.get("/api/v1/device/tasks/").data["tasks"][0]["title"], "Child task")

    def test_weekly_goal(self):
        monday = self.today - timedelta(days=self.today.weekday())
        own = self.own_task(repeat="daily", start_date=monday.isoformat())
        child_task = self.give_task(title="Kitob", points=5, repeat="daily", start_date=monday.isoformat())
        self.client.post(f"/api/v1/tasks/{own['id']}/done/", {"for_date": self.today.isoformat()}, format="json")
        self.approve(self.hand_in(child_task["id"]))
        week = self.client.get(f"/api/v1/families/{self.family_id}/week/").data
        self.assertEqual(week["week_start"], monday.isoformat())
        self.assertEqual([(a["full_name"], a["due"], a["done"]) for a in week["adults"]], [("Dilnoza", 7, 1)])
        self.assertEqual([(c["name"], c["due"], c["done"], c["points_earned"]) for c in week["children"]], [("Amir", 7, 1, 5)])
