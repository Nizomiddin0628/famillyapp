"""Requests that arrive at the same moment. These need real row locks, so they run on PostgreSQL only
(GitHub runs them in the PostgreSQL job; on SQLite they are skipped)."""
import threading
from unittest import skipUnless

from django.core.cache import cache
from django.db import connection, connections
from django.test import TransactionTestCase, override_settings

from common.dates import family_today
from config.errors import ApiError
from families import services as families
from families.models import Family
from tasks import services as tasks
from tasks.models import TaskSubmission

from . import services
from .models import PhoneCode, User
from .sms import MemorySmsBackend

PHONE = "+998901234567"


def together(action, times: int) -> list:
    """Run action(n) in `times` threads that all start at the same moment; returns results or errors."""
    barrier = threading.Barrier(times)
    results = []

    def work(n):
        try:
            barrier.wait()
            results.append(action(n))
        except Exception as exc:  # the test looks at what each thread got
            results.append(exc)
        finally:
            connections.close_all()

    threads = [threading.Thread(target=work, args=(n,)) for n in range(times)]
    for thread in threads:
        thread.start()
    for thread in threads:
        thread.join()
    return results


@skipUnless(connection.vendor == "postgresql", "row locks need PostgreSQL")
@override_settings(SMS_BACKEND="accounts.sms.MemorySmsBackend")
class RaceTests(TransactionTestCase):
    serialized_rollback = True  # keep the plans and templates that migrations created

    def setUp(self):
        cache.clear()
        MemorySmsBackend.outbox.clear()

    def test_codes_asked_together_send_one_sms(self):
        results = together(lambda n: services.request_code(PHONE), 8)
        self.assertEqual(len(MemorySmsBackend.outbox), 1)
        self.assertEqual(PhoneCode.objects.count(), 1)
        refused = [r for r in results if isinstance(r, ApiError)]
        self.assertEqual({r.detail.code for r in refused}, {"code_requested_too_soon"})
        self.assertEqual(len(refused), 7)

    def test_guesses_sent_together_get_five_tries_between_them(self):
        code = services.request_code(PHONE)
        wrong = [f"{n:06d}" for n in range(30) if f"{n:06d}" != code][:20]
        results = together(lambda n: services.verify_code(PHONE, wrong[n]), 20)
        codes = sorted(r.detail.code for r in results)
        self.assertEqual(codes, ["invalid_code"] * 5 + ["too_many_attempts"] * 15)
        self.assertEqual(PhoneCode.objects.get().attempts, 5)

    def test_one_code_signs_in_once(self):
        code = services.request_code(PHONE)
        results = together(lambda n: services.verify_code(PHONE, code), 6)
        self.assertEqual(sum(1 for r in results if r is None), 1)

    def test_two_taps_on_create_make_one_family(self):
        user = User.objects.create_user(PHONE)
        results = together(lambda n: families.create_family(user, f"Oila {n}").pk, 6)
        self.assertEqual(Family.objects.count(), 1)
        refused = [r for r in results if isinstance(r, ApiError)]
        self.assertEqual((len(refused), {r.detail.code for r in refused}), (5, {"family_exists"}))

    def test_double_tap_on_done_gives_one_mark(self):
        user = User.objects.create_user(PHONE)
        family = families.create_family(user, "Xalilovlar")
        task = tasks.create_adult_task(family, user, user, {"title": "Kitob o'qish", "repeat": "daily"})
        results = together(lambda n: tasks.mark_done(task, user, family_today(family)).pk, 6)
        self.assertEqual(len(set(results)), 1, results)
        self.assertEqual(TaskSubmission.objects.count(), 1)
