"""Tillar: results, points and the parents' view.

The phone runs the lessons by itself and sends each finished one. The server is the judge of what
it is worth:

- A lesson is passed with 8 of 10 or more right (the same rule as on the phone, child/Course.kt).
  The next lesson opens on the phone once the one before is passed.
- The first time a lesson is passed it earns FIRST_POINTS; passing it again earns AGAIN_POINTS,
  until the parents' daily limit (LanguageSettings.daily_points) is reached.
- A lesson finished faster than a person can read it (SECONDS_EACH a question) earns nothing and
  does not count as passed.

Points go through rewards.services, so they are in the child's ledger with every other point.
"""
import re
from datetime import timedelta

from django.db import transaction
from django.db.models import Count, Max, Q, Sum
from django.utils import timezone
from rest_framework import status

from common.dates import family_today, family_zone
from config.errors import ApiError
from push import services as push
from rewards import services as points
from rewards.models import PointEntry

from .models import Language, LanguageSettings, LessonResult

FIRST_POINTS = 3
AGAIN_POINTS = 1
SECONDS_EACH = 2
FUTURE_SLACK = timedelta(minutes=10)
OLDEST = timedelta(days=7)  # a phone offline for longer than this loses those lessons
DAYS = 7  # the parents see this many days
LESSON_KEY = re.compile(r"^[a-z]{2}-[a-z0-9-]{1,37}$")


def passed(correct: int, total: int) -> bool:
    return total > 0 and correct * 10 >= total * 8


def too_fast(seconds: int, total: int) -> bool:
    return seconds < total * SECONDS_EACH


def settings_of(child) -> LanguageSettings:
    """The parents' choices; an unsaved row with the defaults when they never changed them."""
    try:
        return child.language_settings
    except LanguageSettings.DoesNotExist:
        return LanguageSettings(child=child)


def points_on(child, day) -> int:
    return LessonResult.objects.filter(child=child, for_date=day).aggregate(total=Sum("points"))["total"] or 0


def lessons(child) -> list[dict]:
    """Each lesson the child has done: tries, the best score, whether it was passed and when last done."""
    rows = (
        LessonResult.objects.filter(child=child, too_fast=False)
        .values("lang", "lesson")
        .annotate(tries=Count("id"), best=Max("correct"), last_at=Max("done_at"))
        .order_by("lang", "lesson")
    )
    done = set(LessonResult.objects.filter(child=child, passed=True).values_list("lesson", flat=True))
    totals = dict(LessonResult.objects.filter(child=child).values_list("lesson", "total"))
    return [
        {
            "lang": r["lang"],
            "lesson": r["lesson"],
            "tries": r["tries"],
            "best": r["best"],
            "total": totals.get(r["lesson"], 0),
            "passed": r["lesson"] in done,
            "last_at": r["last_at"],
        }
        for r in rows
    ]


def changed(child_id) -> None:
    push.sync_child(child_id, "languages")


@transaction.atomic
def record(child, data: dict, now=None):
    """One finished lesson from the phone. Returns (result, created). Sent twice: the first one stands."""
    now = now or timezone.now()
    locked = points.lock_child(child.pk)  # one lesson at a time per child, so the daily limit holds
    existing = LessonResult.objects.filter(child=child, client_id=data["id"]).first()
    if existing:
        return existing, False
    done_at = data["done_at"]
    if done_at > now + FUTURE_SLACK:
        raise ApiError("bad_time", "The lesson is from the future.", status.HTTP_400_BAD_REQUEST)
    if done_at < now - OLDEST:
        raise ApiError("too_old", "The lesson is too old to count.", status.HTTP_400_BAD_REQUEST)
    lesson, lang = data["lesson"], data["lang"]
    if not lesson.startswith(lang + "-"):
        raise ApiError("bad_lesson", "The lesson is not in this language.", status.HTTP_400_BAD_REQUEST)
    day = done_at.astimezone(family_zone(child.family)).date()
    correct, total = data["correct"], data["total"]
    fast = too_fast(data["seconds"], total)
    ok = not fast and passed(correct, total)
    settings = settings_of(child)
    worth = 0
    if ok and settings.enabled:
        before = LessonResult.objects.filter(child=child, lesson=lesson, passed=True).exists()
        worth = AGAIN_POINTS if before else FIRST_POINTS
        worth = min(worth, max(0, settings.daily_points - points_on(child, day)))
    result = LessonResult.objects.create(
        child=child, client_id=data["id"], lang=lang, lesson=lesson, correct=correct, total=total,
        seconds=data["seconds"], done_at=done_at, for_date=day, passed=ok, points=worth, too_fast=fast,
    )
    if worth:
        points.change_points(locked, worth, PointEntry.Reason.LESSON, note=lesson)
    return result, True


def snapshot(child, now=None) -> dict:
    """What the phone needs: whether lessons are on, which languages, today's points, the lessons done."""
    now = now or timezone.now()
    today = family_today(child.family, now)
    settings = settings_of(child)
    return {
        "enabled": settings.enabled,
        "daily_points": settings.daily_points,
        "languages": [lang for lang in settings.languages if lang in Language.values] or ["en"],
        "points_today": points_on(child, today),
        "lessons": lessons(child),
    }


def report(child, now=None) -> dict:
    """The parents' view: the settings, each lesson done and the last week, day by day."""
    now = now or timezone.now()
    today = family_today(child.family, now)
    first = today - timedelta(days=DAYS - 1)
    rows = {
        r["for_date"]: r
        for r in LessonResult.objects.filter(child=child, for_date__gte=first, too_fast=False)
        .values("for_date")
        .annotate(lessons=Count("id"), passed=Count("id", filter=Q(passed=True)), points=Sum("points"), seconds=Sum("seconds"))
    }
    days = []
    for back in range(DAYS):
        day = today - timedelta(days=back)
        r = rows.get(day, {})
        days.append({
            "date": day,
            "lessons": r.get("lessons", 0),
            "passed": r.get("passed", 0),
            "points": r.get("points") or 0,
            "minutes": round((r.get("seconds") or 0) / 60),
        })
    data = snapshot(child, now)
    data["days"] = days
    return data

