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

    def test_refresh_gives_a_working_access_token(self):
        session = self.sign_in()
        response = self.client.post("/api/v1/auth/refresh/", {"refresh": session["refresh"]}, format="json")
        self.assertEqual(response.status_code, 200)
        self.client.credentials(HTTP_AUTHORIZATION=f"Bearer {response.data['access']}")
        self.assertEqual(self.client.get("/api/v1/me/").status_code, 200)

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
