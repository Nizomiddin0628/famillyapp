import re
from datetime import timedelta

from django.core.cache import cache
from django.test import TestCase, override_settings
from django.utils import timezone
from rest_framework.test import APIClient

from .models import AuthSession, PhoneCode, User
from .phone import normalize_phone
from .sms import MemorySmsBackend

PHONE = "+998901234567"


@override_settings(SMS_BACKEND="accounts.sms.MemorySmsBackend", OTP_DEBUG_ECHO=False)
class ApiTestCase(TestCase):
    def setUp(self):
        cache.clear()  # throttle counters live in the cache
        MemorySmsBackend.outbox.clear()
        self.client = APIClient()

    def request_code(self, phone=PHONE):
        response = self.client.post("/api/v1/auth/code/", {"phone": phone}, format="json")
        self.assertEqual(response.status_code, 200, response.data)
        return re.search(r"\d{6}", MemorySmsBackend.outbox[-1][1]).group()

    def sign_in(self, phone=PHONE, **extra):
        code = self.request_code(phone)
        response = self.client.post("/api/v1/auth/verify/", {"phone": phone, "code": code, **extra}, format="json")
        self.assertEqual(response.status_code, 200, response.data)
        self.client.credentials(HTTP_AUTHORIZATION=f"Bearer {response.data['access']}")
        return response.data


class PhoneTests(TestCase):
    def test_local_number_gets_country_code(self):
        self.assertEqual(normalize_phone("90 123 45 67"), PHONE)

    def test_common_spellings_give_one_number(self):
        for raw in ["+998 (90) 123-45-67", "998901234567", "00998901234567"]:
            self.assertEqual(normalize_phone(raw), PHONE)

    def test_uzbek_number_has_nine_digits_after_the_code(self):
        for raw in ["+99890123456", "+9989012345678", "998 90 123 45"]:
            with self.assertRaises(ValueError, msg=raw):
                normalize_phone(raw)
        self.assertEqual(normalize_phone("+7 916 123-45-67"), "+79161234567")  # other countries: only the length is checked

    def test_garbage_is_rejected(self):
        for raw in ["", "12345", "abc", "1" * 20]:
            with self.assertRaises(ValueError):
                normalize_phone(raw)


class SignInTests(ApiTestCase):
    def test_first_sign_in_creates_account(self):
        session = self.sign_in("90 123 45 67", full_name="Dilnoza", language="ru")
        self.assertTrue(session["is_new"])
        self.assertEqual(session["user"]["phone"], PHONE)
        self.assertEqual(session["user"]["full_name"], "Dilnoza")
        self.assertEqual(session["user"]["language"], "ru")
        self.assertFalse(User.objects.get(phone=PHONE).has_usable_password())

    def test_second_sign_in_reuses_account(self):
        first = self.sign_in()
        PhoneCode.objects.update(created_at=timezone.now() - timedelta(minutes=2))  # skip the resend wait
        second = self.sign_in()
        self.assertFalse(second["is_new"])
        self.assertEqual(first["user"]["id"], second["user"]["id"])
        self.assertEqual(User.objects.count(), 1)

    def test_code_is_not_stored_or_returned(self):
        response = self.client.post("/api/v1/auth/code/", {"phone": PHONE}, format="json")
        code = re.search(r"\d{6}", MemorySmsBackend.outbox[-1][1]).group()
        self.assertNotIn("debug_code", response.data)
        self.assertNotIn(code, PhoneCode.objects.get().code_hash)

    @override_settings(OTP_DEBUG_ECHO=True)
    def test_debug_echo_returns_code(self):
        response = self.client.post("/api/v1/auth/code/", {"phone": PHONE}, format="json")
        self.assertRegex(response.data["debug_code"], r"^\d{6}$")

    def test_wrong_code_is_rejected_and_counted(self):
        code = self.request_code()
        wrong = "000000" if code != "000000" else "111111"
        for _ in range(5):
            response = self.client.post("/api/v1/auth/verify/", {"phone": PHONE, "code": wrong}, format="json")
            self.assertEqual(response.status_code, 400)
            self.assertEqual(response.data["code"], "invalid_code")
        # After five misses even the right code is refused.
        response = self.client.post("/api/v1/auth/verify/", {"phone": PHONE, "code": code}, format="json")
        self.assertEqual(response.data["code"], "too_many_attempts")
        self.assertEqual(User.objects.count(), 0)

    def test_code_works_once(self):
        code = self.request_code()
        body = {"phone": PHONE, "code": code}
        self.assertEqual(self.client.post("/api/v1/auth/verify/", body, format="json").status_code, 200)
        response = self.client.post("/api/v1/auth/verify/", body, format="json")
        self.assertEqual(response.data["code"], "code_expired")

    def test_expired_code_is_rejected(self):
        code = self.request_code()
        PhoneCode.objects.update(expires_at=timezone.now() - timedelta(seconds=1))
        response = self.client.post("/api/v1/auth/verify/", {"phone": PHONE, "code": code}, format="json")
        self.assertEqual(response.data["code"], "code_expired")

    def test_resend_has_to_wait(self):
        self.request_code()
        response = self.client.post("/api/v1/auth/code/", {"phone": PHONE}, format="json")
        self.assertEqual(response.status_code, 429)
        self.assertEqual(response.data["code"], "code_requested_too_soon")
        self.assertGreater(response.data["retry_after"], 0)
        self.assertEqual(len(MemorySmsBackend.outbox), 1)

    def test_hourly_limit_per_phone(self):
        for _ in range(5):
            self.request_code()
            PhoneCode.objects.update(created_at=timezone.now() - timedelta(minutes=2))
        response = self.client.post("/api/v1/auth/code/", {"phone": PHONE}, format="json")
        self.assertEqual(response.status_code, 429)
        self.assertEqual(response.data["code"], "too_many_codes")

    @override_settings(OTP_MAX_PER_HOUR=100, OTP_MAX_PER_DAY=3)
    def test_daily_limit_per_phone(self):
        for _ in range(3):
            self.request_code()
            PhoneCode.objects.update(created_at=timezone.now() - timedelta(hours=2))
        response = self.client.post("/api/v1/auth/code/", {"phone": PHONE}, format="json")
        self.assertEqual((response.status_code, response.data["code"]), (429, "too_many_codes"))
        self.assertEqual(response.data["retry_after"], 24 * 3600)
        self.assertEqual(len(MemorySmsBackend.outbox), 3)

    def test_second_request_while_the_first_is_being_sent_is_refused(self):
        """Requests arriving together must not each send an SMS: the number is locked while one is handled."""
        cache.add(f"otp-request:{PHONE}", 1, 30)  # another request for this number is in progress
        response = self.client.post("/api/v1/auth/code/", {"phone": PHONE}, format="json")
        self.assertEqual((response.status_code, response.data["code"]), (429, "code_requested_too_soon"))
        self.assertEqual(len(MemorySmsBackend.outbox), 0)
        cache.delete(f"otp-request:{PHONE}")
        self.request_code()  # the lock is released after every request, also a refused one
        self.assertEqual(self.client.post("/api/v1/auth/code/", {"phone": PHONE}, format="json").data["code"], "code_requested_too_soon")
        self.assertIsNone(cache.get(f"otp-request:{PHONE}"))

    def test_wrong_guess_is_counted_although_the_request_fails(self):
        code = self.request_code()
        wrong = "000000" if code != "000000" else "111111"
        self.client.post("/api/v1/auth/verify/", {"phone": PHONE, "code": wrong}, format="json")
        self.assertEqual(PhoneCode.objects.get().attempts, 1)
        self.assertEqual(self.client.post("/api/v1/auth/verify/", {"phone": PHONE, "code": code}, format="json").status_code, 200)
        self.assertEqual(PhoneCode.objects.get().attempts, 1)

    def test_codes_go_only_to_supported_countries(self):
        response = self.client.post("/api/v1/auth/code/", {"phone": "+7 916 123-45-67"}, format="json")
        self.assertEqual((response.status_code, response.data["code"]), (400, "country_not_supported"))
        self.assertEqual(response.data["countries"], ["+998"])
        self.assertEqual((len(MemorySmsBackend.outbox), PhoneCode.objects.count()), (0, 0))
        with override_settings(SMS_COUNTRY_CODES=["998", "7"]):
            self.request_code("+79161234567")
        with override_settings(SMS_COUNTRY_CODES=[]):  # empty = any country
            self.request_code("+12025550123")
        self.assertEqual(len(MemorySmsBackend.outbox), 2)

    @override_settings(SMS_DAILY_LIMIT=2)
    def test_daily_limit_for_all_sms_together(self):
        self.request_code("+998901110001")
        self.request_code("+998901110002")
        with self.assertLogs("accounts.services", level="ERROR") as logs:
            for last in ["3", "4"]:
                response = self.client.post("/api/v1/auth/code/", {"phone": f"+99890111000{last}"}, format="json")
                self.assertEqual((response.status_code, response.data["code"]), (503, "sms_limit_reached"))
        self.assertEqual(len(logs.output), 1)  # the team is told once, not on every refused request
        self.assertEqual((len(MemorySmsBackend.outbox), PhoneCode.objects.count()), (2, 2))
        # A refused request for a number (asked again too soon) does not use up the day's limit.
        cache.clear()
        self.request_code("+998901110005")
        self.client.post("/api/v1/auth/code/", {"phone": "+998901110005"}, format="json")
        self.request_code("+998901110006")

    @override_settings(SMS_DAILY_LIMIT=0)
    def test_no_daily_limit_when_zero(self):
        for n in range(5):
            self.request_code(f"+99890111000{n}")

    def test_invalid_phone_is_a_validation_error(self):
        response = self.client.post("/api/v1/auth/code/", {"phone": "12"}, format="json")
        self.assertEqual(response.status_code, 400)
        self.assertEqual(response.data["code"], "validation_error")
        self.assertIn("phone", response.data["fields"])

    def test_disabled_account_cannot_sign_in(self):
        User.objects.create_user(PHONE, is_active=False)
        code = self.request_code()
        response = self.client.post("/api/v1/auth/verify/", {"phone": PHONE, "code": code}, format="json")
        self.assertEqual(response.status_code, 403)
        self.assertEqual(response.data["code"], "account_disabled")


class SessionTests(ApiTestCase):
    def test_me_requires_a_token(self):
        response = self.client.get("/api/v1/me/")
        self.assertEqual(response.status_code, 401)
        self.assertEqual(response.data["code"], "not_authenticated")

    def test_profile_can_be_read_and_changed_but_not_the_phone(self):
        self.sign_in()
        response = self.client.patch("/api/v1/me/", {"full_name": "Dilnoza", "phone": "+998900000000"}, format="json")
        self.assertEqual(response.status_code, 200)
        self.assertEqual(response.data["full_name"], "Dilnoza")
        self.assertEqual(self.client.get("/api/v1/me/").data["phone"], PHONE)

    def test_profile_settings(self):
        """Profil: the avatar's colour and which notifications come. One switch changes only itself."""
        self.sign_in()
        me = self.client.get("/api/v1/me/").data
        self.assertEqual(me["avatar"], 0)
        everything = {"protection": True, "silent": True, "tasks": True, "rewards": True, "pairing": True, "members": True, "kinder": True, "health": True, "quiet_hours": False}
        self.assertEqual(dict(me["notifications"]), everything)
        changed = self.client.patch("/api/v1/me/", {"avatar": 3, "notifications": {"tasks": False}}, format="json")
        self.assertEqual(changed.status_code, 200, changed.data)
        self.assertEqual(changed.data["avatar"], 3)
        self.assertEqual(dict(changed.data["notifications"]), {**everything, "tasks": False})
        quiet = self.client.patch("/api/v1/me/", {"notifications": {"quiet_hours": True}}, format="json")
        self.assertEqual(dict(quiet.data["notifications"]), {**everything, "tasks": False, "quiet_hours": True})
        # A name alone leaves the switches as they are.
        named = self.client.patch("/api/v1/me/", {"full_name": "Dilnoza"}, format="json")
        self.assertEqual(dict(named.data["notifications"]), {**everything, "tasks": False, "quiet_hours": True})
        # Five colours: 0 to 4. SOS has no switch.
        self.assertEqual(self.client.patch("/api/v1/me/", {"avatar": 5}, format="json").status_code, 400)
        self.assertEqual(self.client.patch("/api/v1/me/", {"notifications": {"tasks": "maybe"}}, format="json").status_code, 400)
        self.assertNotIn("sos", me["notifications"])

    def test_staff_mark_is_told_to_the_app_and_cannot_be_taken(self):
        session = self.sign_in()
        self.assertIs(session["user"]["is_staff"], False)
        # Nobody makes themselves staff through the API: the field is only read.
        response = self.client.patch("/api/v1/me/", {"is_staff": True}, format="json")
        self.assertEqual(response.status_code, 200)
        self.assertIs(response.data["is_staff"], False)
        self.assertFalse(User.objects.get(phone=PHONE).is_staff)
        # Marked in the admin ("Staff status"): the app learns it at the next look at the profile.
        User.objects.filter(phone=PHONE).update(is_staff=True)
        self.assertIs(self.client.get("/api/v1/me/").data["is_staff"], True)

    def test_refresh_gives_a_working_access_token(self):
        session = self.sign_in()
        response = self.client.post("/api/v1/auth/refresh/", {"refresh": session["refresh"]}, format="json")
        self.assertEqual(response.status_code, 200)
        self.client.credentials(HTTP_AUTHORIZATION=f"Bearer {response.data['access']}")
        self.assertEqual(self.client.get("/api/v1/me/").status_code, 200)
        # A fresh refresh token is kept as it is.
        self.assertNotIn("refresh", response.data)

    def test_an_old_refresh_token_is_exchanged_so_a_used_phone_stays_signed_in(self):
        from datetime import timedelta

        from rest_framework_simplejwt.tokens import RefreshToken

        session = self.sign_in()
        old = RefreshToken(session["refresh"])
        old.set_exp(lifetime=timedelta(days=10))  # as if the sign-in were 80 days old
        response = self.client.post("/api/v1/auth/refresh/", {"refresh": str(old)}, format="json")
        self.assertEqual(response.status_code, 200)
        new = response.data["refresh"]
        self.assertGreater(RefreshToken(new)["exp"], old["exp"])
        # The new one works, belongs to the same sign-in and ends with it.
        again = self.client.post("/api/v1/auth/refresh/", {"refresh": new}, format="json")
        self.assertEqual(again.status_code, 200)
        self.assertNotIn("refresh", again.data)
        self.client.credentials(HTTP_AUTHORIZATION=f"Bearer {again.data['access']}")
        self.assertEqual(self.client.post("/api/v1/auth/logout/").status_code, 204)
        ended = self.client.post("/api/v1/auth/refresh/", {"refresh": new}, format="json")
        self.assertEqual(ended.data["code"], "session_ended")

    def refresh(self, refresh_token):
        return APIClient().post("/api/v1/auth/refresh/", {"refresh": refresh_token}, format="json")

    def test_each_sign_in_is_its_own_session(self):
        first = self.sign_in()
        PhoneCode.objects.update(created_at=timezone.now() - timedelta(minutes=2))
        second = self.sign_in()
        self.assertEqual(AuthSession.objects.filter(revoked_at__isnull=True).count(), 2)
        # Logging out of the second phone leaves the first one signed in.
        self.assertEqual(self.client.post("/api/v1/auth/logout/").status_code, 204)
        self.assertEqual(self.refresh(second["refresh"]).data["code"], "session_ended")
        self.assertEqual(self.refresh(first["refresh"]).status_code, 200)

    def test_logout_ends_the_refresh_token(self):
        session = self.sign_in()
        self.client.post("/api/v1/auth/logout/")
        response = self.refresh(session["refresh"])
        self.assertEqual(response.status_code, 401)
        self.assertEqual(response.data["code"], "session_ended")

    def test_disabled_account_cannot_refresh(self):
        session = self.sign_in()
        User.objects.update(is_active=False)
        self.assertEqual(self.refresh(session["refresh"]).data["code"], "session_ended")

    def test_signing_out_everywhere_ends_all_sessions(self):
        from . import services

        session = self.sign_in()
        self.assertEqual(services.end_all_sessions(User.objects.get()), 1)
        self.assertEqual(self.refresh(session["refresh"]).status_code, 401)

    def test_garbage_refresh_token_is_rejected(self):
        response = self.refresh("not-a-token")
        self.assertEqual(response.status_code, 401)
        self.assertEqual(response.data["code"], "session_ended")

    def test_refresh_token_without_session_is_rejected(self):
        from rest_framework_simplejwt.tokens import RefreshToken

        bare = RefreshToken.for_user(User.objects.create_user(PHONE))
        self.assertEqual(self.refresh(str(bare)).data["code"], "session_ended")

    def test_staff_can_sign_in_to_admin_with_any_spelling_of_the_number(self):
        User.objects.create_superuser("90 123 45 67", "a-long-staff-password")
        self.assertTrue(self.client.login(phone="998901234567", password="a-long-staff-password"))
        self.assertEqual(self.client.get("/admin/").status_code, 200)

    def test_health(self):
        response = self.client.get("/health/")
        self.assertEqual(response.status_code, 200)
        self.assertEqual(response.json(), {"status": "ok", "database": True})


@override_settings(OTP_TEST_CODES=["+998 90 111 22 33:246810", "bad", "+998901112244:12ab56", "+99890:111111"])
class TestNumberTests(ApiTestCase):
    """A test number signs in with its fixed code and gets no SMS; every other number is as before."""

    TEST = "+998901112233"

    def test_fixed_code_without_an_sms(self):
        answer = self.client.post("/api/v1/auth/code/", {"phone": "+998 90 111 22 33"}, format="json")
        self.assertEqual(answer.status_code, 200, answer.data)
        self.assertEqual(MemorySmsBackend.outbox, [])
        wrong = self.client.post("/api/v1/auth/verify/", {"phone": self.TEST, "code": "000000"}, format="json")
        self.assertEqual(wrong.data["code"], "invalid_code")
        right = self.client.post("/api/v1/auth/verify/", {"phone": self.TEST, "code": "246810"}, format="json")
        self.assertEqual(right.status_code, 200, right.data)
        self.assertTrue(right.data["is_new"])

    def test_the_limits_per_number_still_hold(self):
        # A fixed code must not be guessable faster than an SMS one: a new request is still one a minute.
        self.assertEqual(self.client.post("/api/v1/auth/code/", {"phone": self.TEST}, format="json").status_code, 200)
        again = self.client.post("/api/v1/auth/code/", {"phone": self.TEST}, format="json")
        self.assertEqual(again.data["code"], "code_requested_too_soon")
        for _ in range(5):
            self.client.post("/api/v1/auth/verify/", {"phone": self.TEST, "code": "999999"}, format="json")
        locked = self.client.post("/api/v1/auth/verify/", {"phone": self.TEST, "code": "246810"}, format="json")
        self.assertEqual(locked.data["code"], "too_many_attempts")

    @override_settings(SMS_DAILY_LIMIT=1)
    def test_no_sms_is_counted(self):
        self.assertEqual(self.client.post("/api/v1/auth/code/", {"phone": self.TEST}, format="json").status_code, 200)
        self.request_code()  # the day's one SMS is still there
        self.assertEqual(len(MemorySmsBackend.outbox), 1)
        other = self.client.post("/api/v1/auth/code/", {"phone": "+998977776655"}, format="json")
        self.assertEqual(other.data["code"], "sms_limit_reached")

    def test_wrong_entries_are_left_out_and_named(self):
        # "+998901112244:12ab56" is not a test number: that number gets a real SMS.
        self.request_code("+998901112244")
        self.assertEqual(len(MemorySmsBackend.outbox), 1)
        from .checks import check_test_codes

        problems = check_test_codes()
        self.assertEqual([p.id for p in problems], ["accounts.W001"] * 3)
        text = " ".join(p.msg for p in problems)
        self.assertIn("+998901112244", text)
        self.assertNotIn("12ab56", text)  # a code is a password: never printed
        self.assertNotIn("246810", text)
