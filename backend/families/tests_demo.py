from io import StringIO
from pathlib import Path

from django.conf import settings
from django.core.management import call_command
from django.test import override_settings
from rest_framework.test import APIClient

from accounts.services import get_or_create_user
from accounts.sms import MemorySmsBackend
from accounts.tests import ApiTestCase
from families import demo
from families import services as families
from rewards.models import Reward
from rules.models import ScreenRule
from tasks.models import Task, TaskSubmission

from .models import Child, Family, Membership

CODES = [f"{demo.PARENT_PHONE}:246810", f"{demo.GUARDIAN_PHONE}:246810", f"{demo.TEACHER_PHONE}:246810"]


@override_settings(OTP_TEST_CODES=CODES)
class DemoFamilyTests(ApiTestCase):
    """The test family: made once, made anew with --reset, and both adults see it as their role allows."""

    def sign_in(self, phone):
        client = APIClient()
        self.assertEqual(client.post("/api/v1/auth/code/", {"phone": phone}, format="json").status_code, 200)
        answer = client.post("/api/v1/auth/verify/", {"phone": phone, "code": "246810"}, format="json")
        self.assertEqual(answer.status_code, 200, answer.data)
        self.assertFalse(answer.data["is_new"])  # the name is already there: no name step in the app
        client.credentials(HTTP_AUTHORIZATION=f"Bearer {answer.data['access']}")
        return client

    def test_made_once_then_anew(self):
        family, created = demo.build()
        self.assertTrue(created)
        self.assertEqual(demo.build(), (family, False))
        self.assertEqual(sorted(Child.objects.filter(family=family).values_list("name", flat=True)), ["Ali", "Laylo"])
        self.assertEqual(Task.objects.filter(family=family).count(), 9)
        self.assertEqual(TaskSubmission.objects.filter(task__family=family, status="pending").count(), 2)
        ali = Child.objects.get(family=family, name="Ali")
        laylo = Child.objects.get(family=family, name="Laylo")
        self.assertEqual((ali.points_balance, laylo.points_balance), (85, 50))
        self.assertEqual(list(Reward.objects.filter(status="reached").values_list("title", flat=True)), ["Kino kechasi"])
        self.assertIsNone(ScreenRule.objects.get(child=ali).daily_limit_minutes)  # the developer's own phone
        self.assertEqual(ScreenRule.objects.get(child=laylo).daily_limit_minutes, 90)
        self.assertEqual(MemorySmsBackend.outbox, [])
        # Runs on the map today (Ali), the calories from a typed-in weight.
        from health.models import Workout

        run = Workout.objects.get(child=ali, kind="run", date=Workout.objects.filter(child=ali).latest("date").date)
        self.assertEqual((run.distance_m, run.kcal, ali.weight_kg), (1800, 58, 32))  # 1 kcal x 32 kg x 1.8 km
        self.assertGreater(len(run.route), 200)
        self.assertEqual(Workout.objects.filter(kind="run", route=[]).count(), 0)

        again, created = demo.build(reset=True)
        self.assertTrue(created)
        self.assertNotEqual(again.pk, family.pk)
        self.assertFalse(Family.objects.filter(pk=family.pk).exists())
        self.assertEqual(Family.objects.filter(name=demo.FAMILY_NAME).count(), 1)

    def test_a_numbers_other_family_goes(self):
        parent, _ = get_or_create_user(demo.PARENT_PHONE, "Kimdir")
        own = families.create_family(parent, "Boshqa oila")
        demo.build()
        self.assertFalse(Family.objects.filter(pk=own.pk).exists())
        self.assertEqual(Membership.objects.filter(user=parent).count(), 1)

    def test_the_teacher_and_lailos_group(self):
        family, _ = demo.build()
        teacher = self.sign_in(demo.TEACHER_PHONE)
        self.assertEqual(teacher.get("/api/v1/families/").data, [])  # not in any family
        [group] = teacher.get("/api/v1/kinder/groups/").data
        self.assertEqual((group["name"], group["code"], group["children"]), ("Quyoshcha", "QUYOSH", 18))
        day = teacher.get(f"/api/v1/kinder/groups/{group['id']}/today/").data
        self.assertEqual(day["counts"], {"present": 15, "absent": 2, "unmarked": 1, "total": 18})
        self.assertEqual(sorted({n["kind"] for n in day["notes"]}), ["absent", "food", "medicine", "pickup"])
        parent = self.sign_in(demo.PARENT_PHONE)
        laylo = family.children.get(name="Laylo")
        [card] = parent.get(f"/api/v1/children/{laylo.pk}/kinder/").data
        self.assertEqual((card["teacher"], card["unread"], len(card["today"]), card["menu"][0]), ("Sinov Tarbiyachi", 2, 4, "Sutli guruch boʻtqa"))
        # Made anew: one group, the classmates once.
        demo.build(reset=True)
        self.assertEqual(len(teacher.get("/api/v1/kinder/groups/").data), 1)
        self.assertEqual(Family.objects.filter(name="Sinov guruhdoshlari").count(), 1)

    def test_a_family_made_before_the_kindergarten_gets_it(self):
        """The server's test family was made with 0.9: --demo (no reset) adds Laylo's group."""
        from kinder.models import Group

        family, _ = demo.build()
        Group.objects.all().delete()
        Family.objects.filter(name="Sinov guruhdoshlari").delete()
        again, created = demo.build()
        self.assertEqual((again.pk, created), (family.pk, False))
        group = Group.objects.get()
        self.assertEqual((group.name, group.enrollments.count()), ("Quyoshcha", 18))
        demo.build()  # and only once
        self.assertEqual(Group.objects.count(), 1)

    def test_parent_and_grandmother(self):
        family, _ = demo.build()
        parent = self.sign_in(demo.PARENT_PHONE)
        mine = parent.get("/api/v1/families/").data
        self.assertEqual([(f["name"], f["role"]) for f in mine], [(demo.FAMILY_NAME, "parent")])
        overview = parent.get(f"/api/v1/families/{family.pk}/overview/")
        self.assertEqual(overview.status_code, 200, overview.data)
        self.assertEqual(overview.data["pending_reviews"], 2)
        waiting = parent.get(f"/api/v1/families/{family.pk}/submissions/?status=pending")
        self.assertEqual(waiting.status_code, 200, waiting.data)

        grandmother = self.sign_in(demo.GUARDIAN_PHONE)
        hers = grandmother.get("/api/v1/families/").data
        self.assertEqual([(f["name"], f["role"]) for f in hers], [(demo.FAMILY_NAME, "guardian")])
        self.assertEqual(grandmother.get(f"/api/v1/families/{family.pk}/overview/").status_code, 200)
        self.assertEqual(grandmother.get(f"/api/v1/families/{family.pk}/health/").status_code, 200)
        ali = Child.objects.get(family=family, name="Ali")
        refused = grandmother.post(f"/api/v1/families/{family.pk}/tasks/", {"child": str(ali.pk), "title": "Yangi"}, format="json")
        self.assertEqual(refused.status_code, 403, refused.data)
        submission = TaskSubmission.objects.filter(task__family=family, status="pending").first()
        self.assertEqual(grandmother.post(f"/api/v1/submissions/{submission.pk}/approve/", {}, format="json").status_code, 403)
        self.assertEqual(parent.post(f"/api/v1/submissions/{submission.pk}/approve/", {}, format="json").status_code, 200)

    def test_grandmother_reads_every_screen(self):
        """Every read the parent part of the app makes (the GET requests in parent/ and health/)
        answers the grandmother too: her screens show the family, only the buttons are hidden."""
        family, _ = demo.build()
        grandmother = self.sign_in(demo.GUARDIAN_PHONE)
        f = f"/api/v1/families/{family.pk}"
        reads = [
            "/api/v1/me/", "/api/v1/families/", "/api/v1/me/telegram/", "/api/v1/task-templates/", "/api/v1/plans/",
            "/api/v1/me/health/days/", "/api/v1/me/health/day/",
            f"{f}/overview/", f"{f}/week/", f"{f}/tasks/", f"{f}/submissions/", f"{f}/my-day/", f"{f}/health/", f"{f}/alerts/",
        ]
        today = family.created_at.date().isoformat()
        for child in Child.objects.filter(family=family):
            c = f"/api/v1/children/{child.pk}"
            reads += [f"{c}/", f"{c}/devices/", f"{c}/usage/", f"{c}/screen-rule/", f"{c}/rewards/", f"{c}/points/",
                      f"{c}/locations/?date={today}", f"{c}/location/", f"{c}/day/", f"{c}/apps/",
                      f"{c}/health/days/?days=7", f"{c}/health/day/"]
        refused = [(url, answer.status_code) for url in reads if (answer := grandmother.get(url)).status_code != 200]
        self.assertEqual(refused, [])
        self.assertEqual(grandmother.get(f"{f}/invites/").status_code, 403)  # the app does not ask for them

    def test_command_and_the_script_know_the_same_numbers(self):
        out = StringIO()
        call_command("demo_family", stdout=out)
        self.assertIn(demo.PARENT_PHONE, out.getvalue())
        call_command("demo_family", stdout=out)
        self.assertIn("already there", out.getvalue())
        script = (Path(settings.BASE_DIR) / "deploy" / "set-test-code.sh").read_text(encoding="utf-8")
        for number in demo.NUMBERS:
            self.assertIn(number, script)
