import logging
from datetime import timedelta
from io import StringIO
from unittest import mock

from django.core.management import call_command
from django.test import SimpleTestCase, override_settings
from rest_framework.test import APIClient

from accounts.models import User
from activity.models import Alert, DeviceDailyUsage
from families.models import Device, Membership
from push.tests import SECOND_PHONE, PushTestCase

from . import client
from .models import TelegramLink
from .services import family_report

BOT = {"TELEGRAM_BOT_USERNAME": "birga_bot", "TELEGRAM_WEBHOOK_SECRET": "s3cret"}


@override_settings(**BOT)
class TelegramTestCase(PushTestCase):
    def setUp(self):
        super().setUp()
        patcher = mock.patch("tgbot.client.send_message", return_value=True)
        self.sent = patcher.start()
        self.addCleanup(patcher.stop)

    def webhook(self, text, chat_id=555, chat_type="private", secret="s3cret", header="s3cret", language="ru"):
        update = {"message": {"chat": {"id": chat_id, "type": chat_type}, "text": text,
                              "from": {"id": chat_id, "username": "dilnoza_x", "language_code": language}}}
        return APIClient().post(f"/api/v1/telegram/webhook/{secret}/", update, format="json",
                                HTTP_X_TELEGRAM_BOT_API_SECRET_TOKEN=header)

    def link(self):
        url = self.client.post("/api/v1/me/telegram/").data["link"]
        return url.split("start=")[1]


class LinkTests(TelegramTestCase):
    def test_link_through_the_bot(self):
        response = self.client.post("/api/v1/me/telegram/")
        self.assertEqual(response.status_code, 201)
        self.assertTrue(response.data["link"].startswith("https://t.me/birga_bot?start="))
        code = response.data["link"].split("start=")[1]
        self.assertEqual(self.webhook(f"/start {code}").status_code, 200)
        self.assertEqual(self.sent.call_args.args[0], 555)
        self.assertIn("haftalik hisoboti", self.sent.call_args.args[1])  # the parent's language, not Telegram's
        status = self.client.get("/api/v1/me/telegram/").data
        self.assertEqual(status, {"linked": True, "username": "dilnoza_x", "weekly_report": True})
        self.webhook(f"/start {code}")  # the code worked once
        self.assertIn("устарела", self.sent.call_args.args[1])

    def test_wrong_secret_is_ignored(self):
        code = self.link()
        self.assertEqual(self.webhook(f"/start {code}", secret="nope").status_code, 404)
        self.assertEqual(self.webhook(f"/start {code}", header="nope").status_code, 404)
        self.assertFalse(TelegramLink.objects.exists())

    def test_groups_and_plain_text_are_ignored(self):
        self.webhook(f"/start {self.link()}", chat_type="group")
        self.webhook("salom")
        self.assertFalse(TelegramLink.objects.exists())
        self.sent.assert_not_called()

    def test_stop_settings_and_unlink(self):
        self.webhook(f"/start {self.link()}")
        self.webhook("/stop")
        self.assertFalse(TelegramLink.objects.get().weekly_report)
        on = self.client.patch("/api/v1/me/telegram/", {"weekly_report": True}, format="json").data
        self.assertTrue(on["weekly_report"])
        self.assertEqual(self.client.delete("/api/v1/me/telegram/").status_code, 204)
        self.assertFalse(self.client.get("/api/v1/me/telegram/").data["linked"])

    @override_settings(TELEGRAM_BOT_USERNAME="")
    def test_no_bot_yet(self):
        self.assertEqual(self.client.post("/api/v1/me/telegram/").data["code"], "telegram_not_configured")

    def test_deleted_account_loses_the_link(self):
        self.webhook(f"/start {self.link()}")
        self.client.post("/api/v1/me/delete/", {"confirm": True}, format="json")
        self.assertFalse(TelegramLink.objects.exists())


class WeeklyReportTests(TelegramTestCase):
    def fill_week(self):
        task = self.give_task(title="Kitob", points=10, repeat="daily", start_date=(self.today - timedelta(days=self.today.weekday())).isoformat())
        self.client.post(f"/api/v1/children/{self.child_id}/rewards/", {"title": "Velosiped", "cost_points": 10}, format="json")
        self.approve(self.hand_in(task["id"]))
        device = Device.objects.get(status="active")
        DeviceDailyUsage.objects.create(device=device, child=device.child, date=self.today, total_seconds=5700, apps={})
        self.phone.post("/api/v1/device/sos/", {}, format="json")

    def test_report_text(self):
        self.fill_week()
        text = family_report(self.family, "uz")
        self.assertIn("<b>Haftalik hisobot: Xalilovlar</b>", text)
        self.assertIn("<b>Amir</b>", text)
        self.assertIn("✅ Vazifalar: 1 / 7", text)
        self.assertIn("⭐ Ball: +10 (jami 10)", text)
        self.assertIn("🎁 Sovg'aga yetdi: Velosiped", text)
        self.assertIn("📱 Ekran vaqti: kuniga o'rtacha 1 soat 35 daqiqa", text)
        self.assertIn("🆘 SOS bosilgan: 1 marta", text)
        self.assertIn("Задания: 1 / 7", family_report(self.family, "ru"))

    def test_names_are_escaped(self):
        self.family.__class__.objects.filter(pk=self.family_id).update(name="<script>")
        self.assertIn("&lt;script&gt;", family_report(self.family.__class__.objects.get(pk=self.family_id), "en"))

    def test_sending_and_blocked_bot(self):
        self.webhook(f"/start {self.link()}")
        self.sent.reset_mock()
        out = StringIO()
        call_command("send_weekly_reports", stdout=out)
        self.assertIn("reports sent: 1, chats gone: 0", out.getvalue())
        self.assertIn("Xalilovlar", self.sent.call_args.args[1])
        self.sent.return_value = False  # the parent blocked the bot
        call_command("send_weekly_reports", stdout=out)
        self.assertIn("chats gone: 1", out.getvalue())
        self.assertFalse(TelegramLink.objects.exists())


    def second_parent_linked(self, chat_id=777):
        other = self.adult_client()
        Membership.objects.create(family=self.family, user=User.objects.get(phone=SECOND_PHONE), role="parent")
        url = other.post("/api/v1/me/telegram/").data["link"]
        self.webhook(f"/start {url.split('start=')[1]}", chat_id=chat_id)

    @mock.patch("tgbot.services.time.sleep")
    def test_one_failure_does_not_stop_the_others(self, sleep):
        """Telegram refusing or not answering for one parent must not cost the rest their report."""
        self.webhook(f"/start {self.link()}")
        self.second_parent_linked()
        self.sent.reset_mock()
        self.sent.side_effect = [client.TelegramError(500, "Internal Server Error"), True]
        out = StringIO()
        with self.assertLogs("tgbot", level="ERROR"):
            call_command("send_weekly_reports", stdout=out)
        self.assertIn("reports sent: 1, chats gone: 0, failed: 1", out.getvalue())
        self.assertEqual(TelegramLink.objects.count(), 2)  # nobody was unlinked over an error

    @mock.patch("tgbot.services.time.sleep")
    def test_too_many_messages_waits_as_asked_and_tries_again(self, sleep):
        self.webhook(f"/start {self.link()}")
        self.sent.reset_mock()
        self.sent.side_effect = [client.TelegramError(429, "Too Many Requests: retry after 7", retry_after=7), True]
        out = StringIO()
        call_command("send_weekly_reports", stdout=out)
        self.assertIn("reports sent: 1, chats gone: 0, failed: 0", out.getvalue())
        self.assertEqual(sleep.call_args_list[0].args, (7,))
        self.assertEqual(self.sent.call_count, 2)


class TelegramClientTests(SimpleTestCase):
    """What Telegram's refusals mean: only a blocked bot or a deleted chat ends a link."""

    def refusal(self, status, description, parameters=None):
        import io
        import json
        import urllib.error

        body = json.dumps({"ok": False, "description": description, "parameters": parameters or {}}).encode()
        return urllib.error.HTTPError("https://api.telegram.org", status, "refused", {}, io.BytesIO(body))

    @override_settings(TELEGRAM_BOT_TOKEN="t")
    def test_only_a_gone_chat_answers_false(self):
        gone = [(403, "Forbidden: bot was blocked by the user"), (400, "Bad Request: chat not found")]
        for status, description in gone:
            with mock.patch("urllib.request.urlopen", side_effect=self.refusal(status, description)):
                self.assertFalse(client.send_message(1, "x"), description)
        with mock.patch("urllib.request.urlopen", side_effect=self.refusal(400, "Bad Request: can't parse entities")):
            with self.assertRaises(client.TelegramError):
                client.send_message(1, "<b>x")
        limit = self.refusal(429, "Too Many Requests: retry after 12", {"retry_after": 12})
        with mock.patch("urllib.request.urlopen", side_effect=limit):
            with self.assertRaises(client.TelegramError) as refused:
                client.send_message(1, "x")
        self.assertEqual((refused.exception.status, refused.exception.retry_after), (429, 12))


@override_settings(TELEGRAM_BOT_TOKEN="t", TELEGRAM_ALERT_CHAT_ID="-1001", RUNNING_TESTS=False)
class ErrorAlertTests(TelegramTestCase):
    def test_server_error_goes_to_the_team_once(self):
        class Now:
            def __init__(self, target, args, daemon):
                self.target, self.args = target, args

            def start(self):
                self.target(*self.args)

        with mock.patch("config.logging.threading.Thread", Now), mock.patch("tgbot.client.notify_staff") as staff:
            log = logging.getLogger("django.request")
            for _ in range(3):
                try:
                    raise ValueError("boom <b>")
                except ValueError:
                    log.exception("Internal Server Error: /api/v1/x/")
        staff.assert_called_once()
        text = staff.call_args.args[0]
        self.assertIn("famillyapp ERROR", text)
        self.assertIn("ValueError: boom &lt;b&gt;", text)


class PilotMetricsTests(PushTestCase):
    def test_numbers(self):
        task = self.give_task()
        self.approve(self.hand_in(task["id"]))
        Alert.objects.create(family=self.family, child_id=self.child_id, kind="sos")
        out = StringIO()
        call_command("pilot_metrics", stdout=out)
        text = out.getvalue()
        self.assertIn("Active families in 7 days", text)
        self.assertRegex(text, r"Children's phones alive \(24 h\)\s+1 of 1 = 100%")
        self.assertRegex(text, r"Tasks handed in / approved\s+1 / 1")
        self.assertRegex(text, r"SOS / silent-phone alerts\s+1 / 0")
