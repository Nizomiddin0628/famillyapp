import time
import uuid

from django.test import SimpleTestCase

from .ids import uuid7


class Uuid7Tests(SimpleTestCase):
    def test_version_and_variant(self):
        value = uuid7()
        self.assertEqual(value.version, 7)
        self.assertEqual(value.variant, uuid.RFC_4122)

    def test_starts_with_the_time(self):
        before = time.time_ns() // 1_000_000
        value = uuid7()
        after = time.time_ns() // 1_000_000
        self.assertTrue(before <= value.int >> 80 <= after)

    def test_later_ids_sort_later(self):
        first = uuid7()
        time.sleep(0.002)
        self.assertLess(first, uuid7())

    def test_unique(self):
        self.assertEqual(len({uuid7() for _ in range(10000)}), 10000)
