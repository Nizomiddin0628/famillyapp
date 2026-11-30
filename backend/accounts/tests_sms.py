import io
import json
import urllib.error
from unittest import mock

from django.core.cache import cache
from django.test import TestCase, override_settings
from rest_framework.test import APIClient

from .sms import EskizSmsBackend


def answer(body: dict):
    response = mock.MagicMock()
    response.__enter__.return_value = io.BytesIO(json.dumps(body).encode())
    return response


def refused(code: int):
    return urllib.error.HTTPError("https://notify.eskiz.uz", code, "no", {}, io.BytesIO(b'{"message":"no"}'))


@override_settings(ESKIZ_EMAIL="a@b.uz", ESKIZ_PASSWORD="secret", ESKIZ_FROM="4546")
class EskizTests(TestCase):
    def setUp(self):
        cache.clear()

    def test_signs_in_once_and_sends(self):
        with mock.patch("urllib.request.urlopen", side_effect=[answer({"data": {"token": "T1"}}), answer({}), answer({})]) as urlopen:
            EskizSmsBackend().send("+998901234567", "Tasdiqlash kodi: 123456")
            EskizSmsBackend().send("+998901234567", "Tasdiqlash kodi: 654321")
        login, first, second = [call.args[0] for call in urlopen.call_args_list]
        self.assertTrue(login.full_url.endswith("/api/auth/login"))
        self.assertIn(b"email=a%40b.uz", login.data)
        self.assertTrue(first.full_url.endswith("/api/message/sms/send"))
        self.assertEqual(first.headers["Authorization"], "Bearer T1")
        self.assertIn(b"mobile_phone=998901234567", first.data)
        self.assertIn(b"from=4546", first.data)
        self.assertEqual(second.headers["Authorization"], "Bearer T1")  # the token was kept

    def test_expired_token_is_renewed(self):
        cache.set(EskizSmsBackend.TOKEN_KEY, "OLD", 60)
        with mock.patch(
            "urllib.request.urlopen", side_effect=[refused(401), answer({"data": {"token": "NEW"}}), answer({})]
        ) as urlopen:
            EskizSmsBackend().send("+998901234567", "x")
        self.assertEqual(urlopen.call_args_list[2].args[0].headers["Authorization"], "Bearer NEW")

    @override_settings(SMS_BACKEND="accounts.sms.EskizSmsBackend")
    def test_failure_is_reported_to_the_app(self):
        with mock.patch("urllib.request.urlopen", side_effect=[answer({"data": {"token": "T"}}), refused(500)]):
            response = APIClient().post("/api/v1/auth/code/", {"phone": "+998901234567"}, format="json")
        self.assertEqual((response.status_code, response.data["code"]), (503, "sms_failed"))

    @override_settings(SMS_BACKEND="accounts.sms.MemorySmsBackend", SMS_CODE_TEXT="Birga ilovasi kodi: {code}")
    def test_text_follows_the_approved_template(self):
        from .sms import MemorySmsBackend

        MemorySmsBackend.outbox.clear()
        APIClient().post("/api/v1/auth/code/", {"phone": "+998901234567"}, format="json")
        self.assertRegex(MemorySmsBackend.outbox[-1][1], r"^Birga ilovasi kodi: \d{6}$")
