"""The parent app's requests, screen by screen, and the fields it reads from each answer.

The parent part of the Android app (android/birga, package uz.famillyapp.parent) reads the JSON
by name (org.json, no generated models), so a renamed or removed field would not fail its build:
it would show an empty screen. These tests are that part's contract: change a field here only
together with the app.
"""

import re
from datetime import timedelta

from django.core.files.uploadedfile import SimpleUploadedFile
from django.test import override_settings
from django.utils import timezone
from rest_framework.test import APIClient

from accounts.sms import MemorySmsBackend
from accounts.tests import PHONE
from tasks.tests import PNG, TaskTestCase
from tgbot.tests import BOT

GRANDMA = "+998935556677"


def has(test, body, *keys):
    """Every key is in the answer (the value may be null)."""
    for key in keys:
        test.assertIn(key, body, f"the parent app reads {key!r}")


class ParentAppTests(TaskTestCase):
    def test_sign_in_screen(self):
        app = APIClient()
        # The app sends the number as +998 and nine digits.
        sent = app.post("/api/v1/auth/code/", {"phone": "+998971112233"}, format="json")
        self.assertEqual(sent.status_code, 200, sent.data)
        has(self, sent.data, "expires_in", "resend_in")  # the "Kodni qayta olish: 0:59" countdown
        too_soon = app.post("/api/v1/auth/code/", {"phone": "+998971112233"}, format="json")
        self.assertEqual(too_soon.data["code"], "code_requested_too_soon")
        has(self, too_soon.data, "retry_after")
        code = re.search(r"\d{6}", MemorySmsBackend.outbox[-1][1]).group()
        # No name at this step: a new account is asked for it after the code.
        body = {"phone": "+998971112233", "code": code, "language": "uz"}
        answer = app.post("/api/v1/auth/verify/", body, format="json")
        self.assertEqual(answer.status_code, 200, answer.data)
        has(self, answer.data, "access", "refresh", "user")
        has(self, answer.data["user"], "full_name", "is_staff")  # is_staff: the developer's mode (Dev.kt)
        self.assertEqual(answer.data["user"]["full_name"], "")  # so the app shows the name step
        app.credentials(HTTP_AUTHORIZATION=f"Bearer {answer.data['access']}")
        named = app.patch("/api/v1/me/", {"full_name": "Dilnoza"}, format="json")
        self.assertEqual(named.status_code, 200, named.data)
        self.assertEqual(app.get("/api/v1/me/").data["full_name"], "Dilnoza")
        app.credentials()
        # A used code: the app says "Kod eskirgan" and offers a new one.
        self.assertEqual(app.post("/api/v1/auth/verify/", body, format="json").data["code"], "code_expired")

        # The app renews the 30-minute access token itself with the refresh token.
        renewed = APIClient().post("/api/v1/auth/refresh/", {"refresh": answer.data["refresh"]}, format="json")
        self.assertEqual(renewed.status_code, 200, renewed.data)
        has(self, renewed.data, "access")

    def test_profile_screens(self):
        """Profil, Shaxsiy maʼlumotlar, Bildirishnomalar: what the app reads and what it sends."""
        me = self.client.get("/api/v1/me/").data
        has(self, me, "id", "full_name", "phone", "steps_goal", "avatar", "notifications")
        has(self, me["notifications"], "protection", "silent", "tasks", "rewards", "pairing", "members", "quiet_hours")
        # "Saqlash" on Shaxsiy maʼlumotlar sends the three together.
        saved = self.client.patch("/api/v1/me/", {"full_name": "Dilnoza Karimova", "avatar": 2, "steps_goal": 8500}, format="json")
        self.assertEqual(saved.status_code, 200, saved.data)
        self.assertEqual((saved.data["full_name"], saved.data["avatar"], saved.data["steps_goal"]), ("Dilnoza Karimova", 2, 8500))
        # A switch on Bildirishnomalar sends itself alone and reads the answer.
        switched = self.client.patch("/api/v1/me/", {"notifications": {"silent": False}}, format="json")
        self.assertEqual(switched.status_code, 200, switched.data)
        self.assertIs(switched.data["notifications"]["silent"], False)
        self.assertIs(switched.data["notifications"]["tasks"], True)
        # The family list gives each adult's colour (Oila, Profil).
        member = self.client.get("/api/v1/families/").data[0]["members"][0]
        has(self, member, "user_id", "full_name", "phone", "role", "avatar")
        self.assertEqual(member["avatar"], 2)
        # Telegram's row and the two public pages.
        has(self, self.client.get("/api/v1/me/telegram/").data, "linked")
        self.assertEqual(self.client.get("/privacy/").status_code, 200)
        self.assertEqual(self.client.get("/terms/").status_code, 200)

    def test_home_screen(self):
        has(self, self.client.get("/api/v1/me/").data, "full_name", "id", "is_staff")
        families = self.client.get("/api/v1/families/").data
        self.assertIsInstance(families, list)
        family = families[0]
        has(self, family, "id", "name", "role", "plan", "children", "members")
        has(self, family["plan"], "code", "ends_at", "limits")  # the name is shown from the code: "Bepul", "Oila Premium"
        has(self, family["plan"]["limits"], "children", "adults", "devices_per_child")
        has(self, family["children"][0], "id", "name", "is_paired", "last_seen_at", "points_balance")
        self.assertIsInstance(self.client.get(f"/api/v1/families/{self.family_id}/submissions/").data, list)
        has(self, self.client.get(f"/api/v1/families/{self.family_id}/alerts/?unseen=true").data, "unseen_count")

    def test_new_family_and_a_second_one_is_refused(self):
        self.sign_in(GRANDMA, full_name="Buvi")
        made = self.client.post("/api/v1/families/", {"name": "Karimovlar"}, format="json")
        self.assertEqual(made.status_code, 201, made.data)
        has(self, made.data, "id")
        child = self.client.post(f"/api/v1/families/{made.data['id']}/children/", {"name": "Lola"}, format="json")
        self.assertEqual(child.status_code, 201, child.data)
        has(self, child.data, "id")
        again = self.client.post("/api/v1/families/", {"name": "Yana"}, format="json")
        self.assertEqual(again.data["code"], "family_exists")
        # A second child on the free plan: the app names the limit ("Tarifingizda 1 ta bola").
        second = self.client.post(f"/api/v1/families/{made.data['id']}/children/", {"name": "Anvar"}, format="json")
        self.assertEqual(second.status_code, 403, second.data)
        self.assertEqual((second.data["code"], second.data["limit"], second.data["allowed"]), ("plan_limit", "children", 1))

    def test_child_screen(self):
        self.phone.put("/api/v1/device/apps/", [{"package": "com.google.android.youtube", "label": "YouTube"}], format="json")
        usage = {"date": self.today.isoformat(), "total_seconds": 600, "apps": {"com.google.android.youtube": 600}}
        self.phone.put("/api/v1/device/usage/", usage, format="json")
        point = {"latitude": 41.31, "longitude": 69.28, "accuracy_m": 20, "battery_percent": 80, "recorded_at": timezone.now().isoformat()}
        self.phone.post("/api/v1/device/locations/", {"points": [point]}, format="json")
        self.give_task(title="Xonani yigʻish", points=10)

        child = f"/api/v1/children/{self.child_id}"
        has(self, self.client.get(f"{child}/").data, "name", "points_balance")
        devices = self.client.get(f"{child}/devices/").data
        has(self, devices[0], "id", "status", "manufacturer", "model", "os_version", "app_version", "last_seen_at", "created_at")
        rule = self.client.get(f"{child}/screen-rule/").data
        has(self, rule, "daily_limit_minutes", "locked_until")
        used = self.client.get(f"{child}/usage/").data
        self.assertEqual(used["total_seconds"], 600)
        has(self, used["apps"][0], "label", "seconds")
        place = self.client.get(f"{child}/location/").data
        has(self, place["location"], "latitude", "longitude", "accuracy_m", "battery_percent", "is_sos", "recorded_at")
        day = self.client.get(f"{child}/day/").data
        has(self, day["tasks"][0], "title", "points", "repeat", "submission")

        # The limit buttons, the lock and its release.
        self.assertEqual(self.client.patch(f"{child}/screen-rule/", {"daily_limit_minutes": 105}, format="json").status_code, 200)
        self.assertEqual(self.client.patch(f"{child}/screen-rule/", {"daily_limit_minutes": None}, format="json").status_code, 200)
        until = (timezone.now() + timedelta(minutes=30)).isoformat().replace("+00:00", "Z")
        locked = self.client.patch(f"{child}/screen-rule/", {"locked_until": until}, format="json")
        self.assertEqual(locked.status_code, 200, locked.data)
        self.assertIsNotNone(locked.data["locked_until"])
        self.assertIsNone(self.client.patch(f"{child}/screen-rule/", {"locked_until": None}, format="json").data["locked_until"])

    def test_pair_screen(self):
        child_id = self.child_id
        # A second phone on the free plan: approving it is refused with the limit's name, and the
        # app says "avval eski telefonni uzing". The plan's number is on the home screen's answer:
        # with it the child screen offers "Yana telefon ulash" only while there is room.
        self.pair(self.client.post(f"/api/v1/children/{child_id}/pairing-code/").data["code"], model="Spark 20")
        extra = [d for d in self.client.get(f"/api/v1/children/{child_id}/devices/").data if d["status"] == "pending"][0]
        refused = self.client.post(f"/api/v1/devices/{extra['id']}/approve/")
        self.assertEqual(refused.status_code, 403, refused.data)
        self.assertEqual((refused.data["code"], refused.data["limit"], refused.data["allowed"]), ("plan_limit", "devices_per_child", 1))
        self.assertEqual(self.client.get("/api/v1/families/").data[0]["plan"]["limits"]["devices_per_child"], 1)
        self.assertEqual(self.client.delete(f"/api/v1/devices/{extra['id']}/").status_code, 204)

        # "Telefonni uzish" on the child screen, then a new phone (the free plan allows one).
        connected = self.client.get(f"/api/v1/children/{child_id}/devices/").data[0]
        self.assertEqual(self.client.delete(f"/api/v1/devices/{connected['id']}/").status_code, 204)
        code = self.client.post(f"/api/v1/children/{child_id}/pairing-code/").data
        has(self, code, "code", "expires_in")
        self.pair(code["code"])
        pending = [d for d in self.client.get(f"/api/v1/children/{child_id}/devices/").data if d["status"] == "pending"]
        self.assertEqual(len(pending), 1)
        self.assertEqual(self.client.post(f"/api/v1/devices/{pending[0]['id']}/approve/").status_code, 200)

        refused_code = self.client.post(f"/api/v1/children/{child_id}/pairing-code/").data["code"]
        self.pair(refused_code, model="Galaxy A15")
        other = [d for d in self.client.get(f"/api/v1/children/{child_id}/devices/").data if d["status"] == "pending"][0]
        self.assertEqual(self.client.delete(f"/api/v1/devices/{other['id']}/").status_code, 204)

    def test_developer_mode_connects_the_phone_itself(self):
        """Dev.kt: one phone is the parent's and the child's. Its requests, in its order."""
        child_id = self.child_id
        app = APIClient()  # the child part: no sign-in until it has its device token

        def pending():
            devices = self.client.get(f"/api/v1/children/{child_id}/devices/")
            self.assertEqual(devices.status_code, 200, devices.data)
            for device in devices.data:
                has(self, device, "id", "status")
            return {d["id"] for d in devices.data if d["status"] == "pending"}

        def use_code():
            before = pending()
            code = self.client.post(f"/api/v1/children/{child_id}/pairing-code/")
            self.assertEqual(code.status_code, 201, code.data)
            body = {"code": code.data["code"], "platform": "android", "manufacturer": "samsung", "model": "SM-A156",
                    "os_version": "15", "app_version": "0.5"}
            used = app.post("/api/v1/pair/", body, format="json")
            self.assertEqual(used.status_code, 201, used.data)  # the app goes on only after a 201 with a token
            has(self, used.data, "device_token")
            new = pending() - before
            self.assertEqual(len(new), 1)
            return used.data["device_token"], new.pop()

        # The child already has a phone and the free plan allows one: the approval is refused with
        # the limit's name, and the app takes its half-made phone away again.
        token, device_id = use_code()
        refused = self.client.post(f"/api/v1/devices/{device_id}/approve/")
        self.assertEqual((refused.status_code, refused.data["code"], refused.data["limit"]), (403, "plan_limit", "devices_per_child"))
        self.assertEqual(self.client.delete(f"/api/v1/devices/{device_id}/").status_code, 204)
        self.assertEqual(pending(), set())
        app.credentials(HTTP_AUTHORIZATION=f"Device {token}")
        self.assertEqual(app.get("/api/v1/device/me/").status_code, 401)
        app.credentials()

        # With the old phone disconnected the same steps connect this one.
        old = [d for d in self.client.get(f"/api/v1/children/{child_id}/devices/").data if d["status"] == "active"][0]
        self.assertEqual(self.client.delete(f"/api/v1/devices/{old['id']}/").status_code, 204)
        token, device_id = use_code()
        self.assertEqual(self.client.post(f"/api/v1/devices/{device_id}/approve/").status_code, 200)
        app.credentials(HTTP_AUTHORIZATION=f"Device {token}")
        me = app.get("/api/v1/device/me/")
        self.assertEqual((me.status_code, me.data["status"]), (200, "active"))
        self.assertEqual(me.data["child"]["name"], "Amir")
        has(self, me.data["family"], "name", "timezone")

    def test_health_screens(self):
        """Sog'lom hayot: the family's table, the adult's own steps and runs, an exercise task, the goals."""
        import uuid

        from django.utils import timezone

        day = self.today.isoformat()
        self.assertEqual(self.client.put("/api/v1/me/steps/", {"date": day, "steps": 4200}, format="json").status_code, 204)
        run = {"client_id": str(uuid.uuid4()), "kind": "run", "method": "gps", "date": day,
               "started_at": timezone.now().isoformat(), "seconds": 600, "distance_m": 1500, "steps": 1800}
        saved = self.client.post("/api/v1/me/workouts/", run, format="json")
        self.assertEqual(saved.status_code, 201, saved.data)
        has(self, saved.data, "workout", "task_problem")
        page = self.client.get(f"/api/v1/families/{self.family_id}/health/").data
        has(self, page, "date", "people")
        person = page["people"][0]
        has(self, person, "kind", "id", "name", "steps_goal", "run_goal_m", "steps_today", "week", "run_m_today", "run_m_week", "workouts_today",
            "walk_m_today", "kcal_today", "kcal_week", "weight_kg", "body_known")
        has(self, person["week"][0], "date", "steps")
        has(self, person["workouts_today"][0], "kind", "count", "seconds", "distance_m", "steps", "method", "started_at", "kcal")
        self.assertEqual(self.client.patch("/api/v1/me/", {"steps_goal": 9000}, format="json").data["steps_goal"], 9000)
        goals = self.client.patch(f"/api/v1/children/{self.child_id}/", {"steps_goal": 7000, "run_goal_m": 1500}, format="json")
        has(self, goals.data, "steps_goal", "run_goal_m")

        # 0.10: weight and height (Shaxsiy maʼlumotlar; the child's page, "Vazn va boʻy"); null clears.
        me = self.client.patch("/api/v1/me/", {"weight_kg": 80, "height_cm": None}, format="json")
        self.assertEqual((me.status_code, me.data["weight_kg"], me.data["height_cm"]), (200, 80, None))
        body = self.client.patch(f"/api/v1/children/{self.child_id}/", {"weight_kg": 30, "height_cm": 135}, format="json")
        self.assertEqual((body.data["weight_kg"], body.data["height_cm"]), (30, 135))
        self.assertIn("weight_kg", self.client.get(f"/api/v1/children/{self.child_id}/").data)

        # A run with its route (RunService), then Kunlar tarixi and one day (HistoryActivity, DayActivity).
        route = [[41.31, 69.28, 0], [41.311, 69.28, 30], [41.312, 69.281, 60]]
        mapped = {"client_id": str(uuid.uuid4()), "kind": "run", "method": "gps", "date": day,
                  "started_at": timezone.now().isoformat(), "seconds": 60, "distance_m": 230, "steps": 300, "route": route}
        self.assertEqual(self.client.post("/api/v1/me/workouts/", mapped, format="json").status_code, 201)
        for path in ("/api/v1/me/health/days/?days=7", f"/api/v1/children/{self.child_id}/health/days/?days=365"):
            days = self.client.get(path)
            self.assertEqual(days.status_code, 200, days.data)
            has(self, days.data, "days", "body_known")
            has(self, days.data["days"][-1], "date", "steps", "walk_m", "run_m", "kcal", "runs", "exercises")
        for path in ("/api/v1/me/health/day/", f"/api/v1/children/{self.child_id}/health/day/?date={day}"):
            one = self.client.get(path)
            self.assertEqual(one.status_code, 200, one.data)
            has(self, one.data, "date", "steps", "walk_m", "run_m", "kcal", "workouts", "weight_kg", "height_cm", "body_known")
        mine = self.client.get("/api/v1/me/health/day/").data["workouts"][-1]
        has(self, mine, "kind", "started_at", "seconds", "distance_m", "count", "method", "kcal", "route")
        self.assertEqual(mine["route"][2], [41.312, 69.281, 60])

        # "Vazifa berish", Mashq: what to do and how many times; no photo.
        task = self.client.post(
            f"/api/v1/families/{self.family_id}/tasks/",
            {"child": self.child_id, "title": "Adjimaniya", "exercise": "pushup", "exercise_target": 10, "repeat": "daily", "points": 5},
            format="json",
        )
        self.assertEqual(task.status_code, 201, task.data)
        has(self, task.data, "exercise", "exercise_target")
        day_list = self.client.get(f"/api/v1/children/{self.child_id}/day/").data["tasks"]
        has(self, next(t for t in day_list if t["id"] == task.data["id"]), "exercise", "exercise_target")
        done = {**run, "client_id": str(uuid.uuid4()), "kind": "pushup", "method": "sensor", "count": 10, "task": task.data["id"]}
        self.assertEqual(self.phone.post("/api/v1/device/workouts/", done, format="json").data["task_problem"], "")
        waiting = self.client.get(f"/api/v1/families/{self.family_id}/submissions/").data
        has(self, waiting[0], "workout")
        has(self, waiting[0]["workout"], "kind", "count", "seconds", "method")

    def test_task_and_review_screens(self):
        templates = self.client.get("/api/v1/task-templates/").data
        has(self, templates[0], "id", "title_uz", "points", "bonus_minutes", "requires_photo")
        body = {
            "child": self.child_id,
            "title": templates[0]["title_uz"],
            "points": 10,
            "bonus_minutes": 15,
            "requires_photo": True,
            "repeat": "daily",
            "template": templates[0]["id"],
        }
        task = self.client.post(f"/api/v1/families/{self.family_id}/tasks/", body, format="json")
        self.assertEqual(task.status_code, 201, task.data)

        photo = SimpleUploadedFile("photo.png", PNG, content_type="image/png")
        key = self.phone.post("/api/v1/device/photos/", {"photo": photo}, format="multipart").data["photo_key"]
        self.submit(task.data["id"], photo_key=key)
        waiting = self.client.get(f"/api/v1/families/{self.family_id}/submissions/").data[0]
        has(self, waiting, "id", "task_title", "child_name", "submitted_at", "photo_url")
        # The app joins photo_url to the host: it must be the full path from the root.
        self.assertTrue(waiting["photo_url"].startswith("/api/v1/"), waiting["photo_url"])
        picture = self.client.get(waiting["photo_url"])
        self.assertEqual(picture.status_code, 200)
        approved = self.client.post(f"/api/v1/submissions/{waiting['id']}/approve/", {"note": ""}, format="json")
        has(self, approved.data, "points_awarded", "bonus_minutes_awarded")

    def test_rewards_screen(self):
        rewards = f"/api/v1/children/{self.child_id}/rewards/"
        made = self.client.post(rewards, {"title": "Velosiped", "cost_points": 5}, format="json")
        self.assertEqual(made.status_code, 201, made.data)
        self.assertEqual(self.client.post(f"/api/v1/children/{self.child_id}/points/", {"amount": 10, "note": ""}, format="json").status_code, 201)
        page = self.client.get(rewards).data
        has(self, page, "points_balance", "rewards")
        has(self, page["rewards"][0], "id", "title", "cost_points", "status", "points_needed", "given_at")
        self.assertEqual(self.client.post(f"/api/v1/rewards/{made.data['id']}/give/").status_code, 200)
        points = self.client.get(f"/api/v1/children/{self.child_id}/points/").data
        has(self, points["entries"][0], "amount", "reason", "note", "task_title", "reward_title", "created_at")

    def test_apps_screen(self):
        self.phone.put("/api/v1/device/apps/", [{"package": "com.roblox.client", "label": "Roblox"}], format="json")
        listed = self.client.get(f"/api/v1/children/{self.child_id}/apps/").data
        has(self, listed, "updated_at", "apps")
        has(self, listed["apps"][0], "package_name", "label", "mode")
        rules = [{"package_name": "com.roblox.client", "label": "Roblox", "mode": "blocked"}]
        self.assertEqual(self.client.put(f"/api/v1/children/{self.child_id}/app-rules/", rules, format="json").status_code, 200)
        self.assertEqual(self.client.get(f"/api/v1/children/{self.child_id}/apps/").data["apps"][0]["mode"], "blocked")

    def test_alerts_screen(self):
        self.phone.post("/api/v1/device/alerts/", {"kind": "protection_off", "detail": "usage_access,overlay"}, format="json")
        page = self.client.get(f"/api/v1/families/{self.family_id}/alerts/").data
        has(self, page, "unseen_count", "alerts")
        has(self, page["alerts"][0], "kind", "child", "child_name", "data", "created_at", "seen_at")
        # A tap on an alert opens that child's screen.
        self.assertEqual(str(page["alerts"][0]["child"]), str(self.child_id))
        self.assertEqual(page["alerts"][0]["data"]["detail"], "usage_access,overlay")
        self.assertEqual(self.client.post(f"/api/v1/families/{self.family_id}/alerts/seen/").status_code, 204)

    def test_family_screen(self):
        family = f"/api/v1/families/{self.family_id}"
        # The screen takes its family from the list (the detail address has no GET).
        mine = next(f for f in self.client.get("/api/v1/families/").data if f["id"] == self.family_id)
        has(self, mine, "name", "role", "plan", "members")
        self.assertEqual(self.client.patch(f"{family}/", {"name": "Xalilovlar oilasi"}, format="json").status_code, 200)
        invite = self.client.post(f"{family}/invites/", {"role": "guardian"}, format="json")
        self.assertEqual(invite.status_code, 201, invite.data)
        has(self, self.client.get(f"{family}/invites/").data[0], "id", "code", "role", "expires_at")
        has(self, self.client.get("/api/v1/me/telegram/").data, "linked", "username", "weekly_report")

        grandma = APIClient()
        grandma.post("/api/v1/auth/code/", {"phone": GRANDMA}, format="json")
        code = re.search(r"\d{6}", MemorySmsBackend.outbox[-1][1]).group()
        token = grandma.post("/api/v1/auth/verify/", {"phone": GRANDMA, "code": code}, format="json").data["access"]
        grandma.credentials(HTTP_AUTHORIZATION=f"Bearer {token}")
        joined = grandma.post("/api/v1/invites/accept/", {"code": invite.data["code"]}, format="json")
        self.assertIn(joined.status_code, (200, 201), joined.data)
        has(self, joined.data, "family")
        members = next(f for f in self.client.get("/api/v1/families/").data if f["id"] == self.family_id)["members"]
        has(self, members[0], "user_id", "full_name", "phone", "role")
        other = next(m for m in members if m["phone"] != PHONE)
        self.assertEqual(self.client.patch(f"{family}/members/{other['user_id']}/", {"role": "parent"}, format="json").status_code, 200)
        self.assertEqual(self.client.delete(f"{family}/members/{other['user_id']}/").status_code, 204)

        with override_settings(**BOT):
            link = self.client.post("/api/v1/me/telegram/")
        self.assertEqual(link.status_code, 201, link.data)
        has(self, link.data, "link")

        self.assertEqual(self.client.post("/api/v1/auth/logout/").status_code, 204)

    def test_the_remaining_buttons(self):
        """Send back, delete a reward, close an invite, the Telegram switches, remove a child, delete the account."""
        task = self.give_task(title="Kitob oʻqish")
        self.submit(task["id"])
        waiting = self.client.get(f"/api/v1/families/{self.family_id}/submissions/").data[0]
        sent_back = self.client.post(f"/api/v1/submissions/{waiting['id']}/reject/", {"note": "Yana bir bor"}, format="json")
        self.assertEqual(sent_back.status_code, 200, sent_back.data)

        reward = self.client.post(f"/api/v1/children/{self.child_id}/rewards/", {"title": "Kino", "cost_points": 50}, format="json").data
        self.assertEqual(self.client.delete(f"/api/v1/rewards/{reward['id']}/").status_code, 204)

        invite = self.client.post(f"/api/v1/families/{self.family_id}/invites/", {"role": "parent"}, format="json").data
        self.assertEqual(self.client.delete(f"/api/v1/invites/{invite['id']}/").status_code, 204)

        self.assertIn(self.client.patch("/api/v1/me/telegram/", {"weekly_report": False}, format="json").status_code, (200, 404))
        self.assertIn(self.client.delete("/api/v1/me/telegram/").status_code, (204, 404))

        self.assertEqual(self.client.delete(f"/api/v1/children/{self.child_id}/").status_code, 204)
        # The child screen of a removed child: 404, the app closes it.
        self.assertEqual(self.client.get(f"/api/v1/children/{self.child_id}/").status_code, 404)

        self.assertEqual(self.client.post("/api/v1/me/delete/", {"confirm": True}, format="json").status_code, 204)


class ParentAppScreensTests(TaskTestCase):
    """The screens added in parent app 0.3: home overview, Vazifalar, route, plans, support."""

    def test_home_overview(self):
        task = self.give_task(title="Kitob", points=5)
        self.hand_in(task["id"])
        page = self.client.get(f"/api/v1/families/{self.family_id}/overview/").data
        has(self, page, "date", "pending_reviews", "unseen_alerts", "children")
        has(self, page, "has_tasks", "has_rewards")  # the "Boshlash" list of first steps
        has(
            self, page["children"][0],
            "id", "name", "points_balance", "is_paired", "last_seen_at",
            "tasks_total", "tasks_done", "tasks_waiting", "used_seconds", "limit_minutes", "locked_until",
        )
        self.assertEqual(page["pending_reviews"], 1)
        # The bottom menu hands on the plan's code and phones per child from the families list.
        plan = self.client.get("/api/v1/families/").data[0]["plan"]
        has(self, plan, "code", "limits")

    def test_tasks_screen(self):
        family = f"/api/v1/families/{self.family_id}"
        task = self.give_task(title="Xona", points=10, bonus_minutes=15, repeat="daily")
        listed = self.client.get(f"{family}/tasks/").data
        has(self, listed[0], "id", "child", "title", "points", "bonus_minutes", "repeat", "requires_photo")
        self.assertEqual(str(listed[0]["child"]), str(self.child_id))
        # "Oʻzgartirish" and "Vazifani olib tashlash".
        body = {"title": "Xonani yigʻish", "repeat": "weekdays", "points": 12, "bonus_minutes": 10, "requires_photo": True}
        changed = self.client.patch(f"/api/v1/tasks/{task['id']}/", body, format="json")
        self.assertEqual(changed.status_code, 200, changed.data)
        self.assertEqual(changed.data["repeat"], "weekdays")
        self.assertEqual(self.client.delete(f"/api/v1/tasks/{task['id']}/").status_code, 204)
        self.assertEqual(self.client.get(f"{family}/tasks/").data, [])

        # "Oʻzim uchun vazifa": the adult's own task, from a parent template.
        me = self.client.get("/api/v1/me/").data["id"]
        templates = self.client.get("/api/v1/task-templates/?audience=parent").data
        has(self, templates[0], "id", "title_uz")
        own = {"title": templates[0]["title_uz"], "repeat": "daily", "template": templates[0]["id"], "assignee": me}
        made = self.client.post(f"{family}/tasks/", own, format="json")
        self.assertEqual(made.status_code, 201, made.data)
        day = self.client.get(f"{family}/my-day/").data
        has(self, day, "date", "tasks")
        has(self, day["tasks"][0], "id", "title", "repeat", "submission")
        done = self.client.post(f"/api/v1/tasks/{made.data['id']}/done/", {"for_date": day["date"]}, format="json")
        self.assertEqual(done.status_code, 200, done.data)
        self.assertEqual(self.client.get(f"{family}/my-day/").data["tasks"][0]["submission"]["status"], "approved")
        self.assertEqual(self.client.delete(f"/api/v1/tasks/{made.data['id']}/done/?date={day['date']}").status_code, 204)

        week = self.client.get(f"{family}/week/").data
        has(self, week, "adults", "children")
        has(self, week["adults"][0], "user_id", "full_name", "due", "done")
        has(self, week["children"][0], "name", "due", "done")

    def test_child_profile_and_bonus(self):
        child = f"/api/v1/children/{self.child_id}"
        self.assertEqual(self.client.patch(f"{child}/", {"name": "Amirjon"}, format="json").data["name"], "Amirjon")
        rule = self.client.get(f"{child}/screen-rule/").data
        has(self, rule, "task_bonus_enabled", "bonus_daily_cap_minutes")
        changed = self.client.patch(f"{child}/screen-rule/", {"task_bonus_enabled": False, "bonus_daily_cap_minutes": 120}, format="json")
        self.assertEqual(changed.status_code, 200, changed.data)
        self.assertEqual((changed.data["task_bonus_enabled"], changed.data["bonus_daily_cap_minutes"]), (False, 120))

    def test_route_screen(self):
        from billing import services as billing

        route = f"/api/v1/children/{self.child_id}/locations/?date={self.today.isoformat()}"
        refused = self.client.get(route)
        self.assertEqual((refused.status_code, refused.data["code"]), (403, "plan_limit"))  # the screen shows Premium
        point = {"latitude": 41.31, "longitude": 69.28, "accuracy_m": 15, "battery_percent": 70, "recorded_at": timezone.now().isoformat()}
        self.phone.post("/api/v1/device/locations/", {"points": [point]}, format="json")
        billing.grant(self.family, "premium", 30)
        day = self.client.get(route).data
        has(self, day, "points")
        has(self, day["points"][0], "latitude", "longitude", "accuracy_m", "battery_percent", "is_sos", "recorded_at")

    def test_plans_and_support(self):
        plans = self.client.get("/api/v1/plans/").data
        self.assertEqual([p["code"] for p in plans], ["free", "premium"])
        has(self, plans[1], "code", "price_month_uzs", "price_year_uzs", "limits")
        has(self, plans[1]["limits"], "children", "adults", "devices_per_child", "location_history_days")
        body = {
            "kind": "question",
            "message": "Oila Premium olmoqchiman. Qanday toʻlasam boʻladi?",
            "contact": "",
            "app_version": "ota-ona 0.3",
            "phone_model": "Xiaomi Redmi 12, Android 14",
            "family": self.family_id,
        }
        sent = self.client.post("/api/v1/support/", body, format="json")
        self.assertEqual(sent.status_code, 201, sent.data)
