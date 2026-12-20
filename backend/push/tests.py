import json
import os
import re
from unittest import mock

from django.test import SimpleTestCase, override_settings
from rest_framework.test import APIClient

from accounts.models import AuthSession
from accounts.sms import MemorySmsBackend
from families.models import Device
from tasks.tests import TaskTestCase

from .backends import FcmBackend, MemoryBackend, Message

SECOND_PHONE = "+998935551111"


@override_settings(PUSH_BACKEND="push.backends.MemoryBackend")
class PushTestCase(TaskTestCase):
    def setUp(self):
        super().setUp()
        MemoryBackend.outbox.clear()

    def pushes(self, kind=None):
        return [m for m in MemoryBackend.outbox if kind is None or m.data.get("kind") == kind]

    def adult_client(self, phone=SECOND_PHONE, name="Jasur", language="uz") -> APIClient:
        """Another adult signed in with real tokens (so the sign-in has a session for push)."""
        client = APIClient()
        client.post("/api/v1/auth/code/", {"phone": phone}, format="json")
        code = re.search(r"\d{6}", MemorySmsBackend.outbox[-1][1]).group()
        body = {"phone": phone, "code": code, "full_name": name, "language": language}
        data = client.post("/api/v1/auth/verify/", body, format="json").data
        client.credentials(HTTP_AUTHORIZATION=f"Bearer {data['access']}")
        return client

    def register_token(self, client=None, token="parent-token"):
        response = (client or self.client).put("/api/v1/me/push-token/", {"fcm_token": token}, format="json")
        self.assertEqual(response.status_code, 204, getattr(response, "data", None))

    def phone_token(self, token="child-token"):
        self.phone.post("/api/v1/device/heartbeat/", {"fcm_token": token}, format="json")


class PushTests(PushTestCase):
    def test_parent_hears_about_a_handed_in_task_in_their_language(self):
        self.register_token()
        task = self.give_task(title="Xonani yig'ishtirish")
        with self.captureOnCommitCallbacks(execute=True):
            self.hand_in(task["id"])
        [message] = self.pushes("submission_new")
        self.assertEqual(message.token, "parent-token")
        self.assertEqual((message.title, message.body), ("Amir vazifani topshirdi", "Xonani yig'ishtirish"))
        self.assertEqual(message.channel, "tasks")
        self.assertEqual(message.data["child"], self.child_id)

    def test_a_switched_off_kind_does_not_come_but_the_others_do(self):
        self.register_token()
        self.assertEqual(self.client.patch("/api/v1/me/", {"notifications": {"tasks": False}}, format="json").status_code, 200)
        task = self.give_task()
        with self.captureOnCommitCallbacks(execute=True):
            submission = self.hand_in(task["id"])
        self.assertEqual(self.pushes("submission_new"), [])
        # Nothing is lost: the handed-in task waits on the home screen as before.
        waiting = self.client.get(f"/api/v1/families/{self.family_id}/submissions/").data
        self.assertEqual([item["id"] for item in waiting], [submission])
        # The second parent kept the switch on and hears about the next one.
        from families.models import Membership

        other = self.adult_client()
        Membership.objects.create(family=self.family, user=AuthSession.objects.latest("created_at").user, role=Membership.Role.PARENT)
        self.register_token(other, "other-token")
        again = self.give_task(title="Kitob")
        with self.captureOnCommitCallbacks(execute=True):
            self.hand_in(again["id"])
        self.assertEqual([m.token for m in self.pushes("submission_new")], ["other-token"])

    def test_quiet_hours_keep_everything_but_sos_away_at_night(self):
        from datetime import datetime, timezone as tz

        from . import services

        self.register_token()
        self.client.patch("/api/v1/me/", {"notifications": {"quiet_hours": True}}, format="json")
        user = AuthSession.objects.get(fcm_token="parent-token").user
        night = datetime(2026, 12, 4, 18, 30, tzinfo=tz.utc)  # 23:30 in Tashkent
        day = datetime(2026, 12, 4, 7, 0, tzinfo=tz.utc)  # 12:00 in Tashkent
        early = datetime(2026, 12, 4, 1, 59, tzinfo=tz.utc)  # 06:59
        morning = datetime(2026, 12, 4, 2, 0, tzinfo=tz.utc)  # 07:00
        for moment, quiet in [(night, True), (day, False), (early, True), (morning, False)]:
            with mock.patch.object(services, "timezone") as clock:
                clock.now.return_value = moment
                self.assertEqual(services._quiet_now(self.family_id), quiet, moment)
                self.assertEqual(services._wanted(user, "submission_new", lambda: services._quiet_now(self.family_id)), not quiet)
                self.assertTrue(services._wanted(user, "sos", lambda: services._quiet_now(self.family_id)))
        # In the night the push itself stays away, an SOS does not.
        task = self.give_task()
        with mock.patch.object(services, "timezone") as clock:
            clock.now.return_value = night
            with self.captureOnCommitCallbacks(execute=True):
                self.hand_in(task["id"])
                services.notify_parents(self.family_id, "sos", {"child": "Amir"}, roles=services.ALL_ADULTS)
        self.assertEqual([m.data["kind"] for m in self.pushes() if m.title], ["sos"])

    def test_every_kind_with_a_text_has_a_switch_or_is_sos(self):
        """A new kind of notification must be given a switch (or be left out on purpose, like SOS).

        The teacher's own work messages (a join request, a parent's note or message) always come: the
        teacher has no notification settings, and muting the kindergarten as a parent must not mute them.
        """
        from . import services
        from .texts import TEXTS

        # "pickup" is the child asking, like the SOS. The zone news has no switch of its own: a family
        # that made a place wants to hear of it, and taking the place away ends it.
        self.assertEqual(
            set(TEXTS) - set(services.SWITCHES),
            {"sos", "pickup", "zone_enter", "zone_exit", "kinder_join", "kinder_note", "kinder_parent_message"},
        )

    def test_child_phone_is_told_to_refresh(self):
        self.phone_token()
        with self.captureOnCommitCallbacks(execute=True):
            task = self.give_task()
        self.assertEqual([m.data["what"] for m in self.pushes("sync")], ["tasks"])
        submission = self.hand_in(task["id"])
        MemoryBackend.outbox.clear()
        with self.captureOnCommitCallbacks(execute=True):
            self.approve(submission)
        whats = {w for m in self.pushes("sync") for w in m.data["what"].split(",")}
        self.assertEqual(whats, {"tasks", "rules", "rewards"})
        self.assertEqual({m.token for m in self.pushes("sync")}, {"child-token"})

    def test_rule_change_reaches_the_phone(self):
        self.phone_token()
        with self.captureOnCommitCallbacks(execute=True):
            self.client.patch(f"/api/v1/children/{self.child_id}/screen-rule/", {"daily_limit_minutes": 60}, format="json")
        self.assertEqual([m.data["what"] for m in self.pushes("sync")], ["rules"])

    def test_reward_reached_tells_the_parents(self):
        self.register_token()
        self.client.post(f"/api/v1/children/{self.child_id}/rewards/", {"title": "Velosiped", "cost_points": 10}, format="json")
        task = self.give_task(points=10)
        submission = self.hand_in(task["id"])
        with self.captureOnCommitCallbacks(execute=True):
            self.approve(submission)
        [message] = self.pushes("reward_reached")
        self.assertEqual((message.title, message.body), ("Amir sovg'aga yetdi", "Velosiped"))

    def test_new_phone_waiting_for_approval(self):
        self.register_token()
        with self.captureOnCommitCallbacks(execute=True):
            self.pair(self.pairing_code(self.child_id), manufacturer="Samsung", model="A15")
        [message] = self.pushes("device_pending")
        self.assertEqual(message.body, "Samsung A15: Amir uchun. Ilovada tasdiqlang.")

    def test_russian_parent_gets_russian_text(self):
        self.register_token()
        other = self.adult_client(language="ru", name="Olga")
        self.register_token(other, "olga-token")
        from families.models import Membership
        from accounts.models import User

        Membership.objects.create(family=self.family, user=User.objects.get(phone=SECOND_PHONE), role="parent")
        task = self.give_task(title="Homework")
        with self.captureOnCommitCallbacks(execute=True):
            self.hand_in(task["id"])
        titles = {m.token: m.title for m in self.pushes("submission_new")}
        self.assertEqual(titles, {"parent-token": "Amir vazifani topshirdi", "olga-token": "Amir выполнил(а) задание"})

    def test_token_moves_with_the_phone_and_ends_with_logout(self):
        self.register_token(token="same-phone")
        other = self.adult_client()
        self.register_token(other, "same-phone")
        self.assertEqual(AuthSession.objects.filter(fcm_token="same-phone").count(), 1)
        other.post("/api/v1/auth/logout/")
        self.assertEqual(AuthSession.objects.filter(fcm_token="same-phone").count(), 0)

    def test_dead_tokens_are_forgotten(self):
        self.register_token(token="invalid-parent")
        task = self.give_task()
        with self.captureOnCommitCallbacks(execute=True):
            self.hand_in(task["id"])
        self.assertFalse(AuthSession.objects.filter(fcm_token="invalid-parent").exists())

    def test_removed_childs_phone_hears_it_and_the_photos_go(self):
        self.phone_token()
        task = self.give_task(requires_photo=True)
        handed_in = self.upload().data["photo_key"]
        self.submit(task["id"], photo_key=handed_in)
        only_uploaded = self.upload().data["photo_key"]
        with self.captureOnCommitCallbacks(execute=True):
            self.assertEqual(self.client.delete(f"/api/v1/children/{self.child_id}/").status_code, 204)
        self.assertEqual([m.token for m in self.pushes("unpaired")], ["child-token"])
        for key in [handed_in, only_uploaded]:
            self.assertFalse(os.path.exists(os.path.join(self.media, key)), key)

    def test_disconnected_phone_hears_it_once(self):
        self.phone_token()
        device = Device.objects.get(status="active")
        with self.captureOnCommitCallbacks(execute=True):
            self.client.delete(f"/api/v1/devices/{device.pk}/")
        self.assertEqual([m.token for m in self.pushes("unpaired")], ["child-token"])


class AppRemovedTests(PushTestCase):
    def test_parents_hear_when_birga_was_removed_from_the_childs_phone(self):
        from django.core.management import call_command

        from activity.models import Alert

        from datetime import timedelta

        from django.utils import timezone

        self.register_token()
        self.phone_token(token="invalid-child")  # Firebase answers that this token is dead
        Device.objects.filter(status="active").update(last_seen_at=timezone.now() - timedelta(hours=1))
        with self.captureOnCommitCallbacks(execute=True):
            call_command("watch_devices", stdout=open(os.devnull, "w"))
        self.assertEqual([m.token for m in self.pushes("ping")], ["invalid-child"])
        self.assertEqual([m.token for m in self.pushes("app_removed")], ["parent-token"])
        self.assertEqual(Alert.objects.filter(kind="app_removed").count(), 1)
        self.assertEqual(Device.objects.get(status="active").fcm_token, "")
        # Once: the next run has no token to ping and says nothing again.
        with self.captureOnCommitCallbacks(execute=True):
            call_command("watch_devices", stdout=open(os.devnull, "w"))
        self.assertEqual(len(self.pushes("app_removed")), 1)

    def test_a_replaced_token_of_a_phone_seen_just_now_is_no_removal(self):
        from django.core.management import call_command

        self.register_token()
        self.phone_token(token="invalid-rotated")  # dead, but the phone checked in a moment ago
        with self.captureOnCommitCallbacks(execute=True):
            call_command("watch_devices", stdout=open(os.devnull, "w"))
        self.assertEqual(self.pushes("app_removed"), [])
        self.assertEqual(Device.objects.get(status="active").fcm_token, "")

    def test_a_reset_app_code_is_told_to_every_adult(self):
        self.register_token()
        with self.captureOnCommitCallbacks(execute=True):
            self.assertEqual(self.client.post("/api/v1/me/code-reset/").status_code, 204)
        self.assertEqual([m.token for m in self.pushes("app_code_reset")], ["parent-token"])

    def test_a_live_phone_is_pinged_once_in_a_while_and_nothing_is_said(self):
        from django.core.management import call_command

        self.register_token()
        self.phone_token()
        for _ in range(2):
            with self.captureOnCommitCallbacks(execute=True):
                call_command("watch_devices", stdout=open(os.devnull, "w"))
        self.assertEqual([m.token for m in self.pushes("ping")], ["child-token"])
        self.assertEqual(self.pushes("app_removed"), [])


class FcmBackendTests(SimpleTestCase):
    def backend(self):
        backend = FcmBackend.__new__(FcmBackend)
        backend.key = {"project_id": "famillyapp", "client_email": "x@y", "token_uri": "https://oauth2.example/token"}
        backend.url = "https://fcm.googleapis.com/v1/projects/famillyapp/messages:send"
        backend._access_token = lambda: "google-token"
        return backend

    def test_payload_of_a_parent_notification_and_a_silent_message(self):
        backend = self.backend()
        loud = backend._payload(Message("t1", {"kind": "sos", "n": 3}, "SOS: Amir", "Help", True, "sos"))
        self.assertEqual(loud["message"]["notification"], {"title": "SOS: Amir", "body": "Help"})
        self.assertEqual(loud["message"]["android"], {"priority": "HIGH", "ttl": "3600s", "notification": {"channel_id": "sos"}})
        self.assertEqual(loud["message"]["data"], {"kind": "sos", "n": "3"})  # FCM data values must be strings
        quiet = backend._payload(Message("t2", {"kind": "sync"}))
        self.assertNotIn("notification", quiet["message"])
        self.assertEqual(quiet["message"]["android"]["priority"], "NORMAL")

    def test_unregistered_token_is_reported(self):
        import io
        import urllib.error

        backend = self.backend()
        gone = urllib.error.HTTPError(backend.url, 404, "Not Found", {}, io.BytesIO(b'{"error":{"status":"NOT_FOUND"}}'))
        ok = mock.MagicMock()
        with mock.patch("urllib.request.urlopen", side_effect=[gone, ok]) as urlopen:
            dead = backend.send([Message("old", {"kind": "sync"}), Message("new", {"kind": "sync"})])
        self.assertEqual(dead, ["old"])
        sent = json.loads(urlopen.call_args_list[1].args[0].data)
        self.assertEqual(sent["message"]["token"], "new")
        self.assertEqual(urlopen.call_args_list[1].args[0].headers["Authorization"], "Bearer google-token")
