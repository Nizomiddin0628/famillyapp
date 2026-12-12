"""Aql oʻyinlari: levels, points and the parents' view.

The phone runs the games by itself (it works without the internet) and sends each finished round.
The server is the judge of what a round is worth:

- The level moves by the same rule as on the phone: 8 of 10 right goes one level up, under half
  goes one down. The server keeps its own count, so a phone cannot claim a level it never reached.
- A round with 7 of 10 or more right earns 2 to 4 points (higher levels earn more) and 1 more when
  every answer was right, until the parents' daily limit (GameSettings.daily_points) is reached.
- A round finished faster than a person can read the questions earns nothing and moves nothing.

Points go through rewards.services, so they are in the child's ledger with every other point.
"""
from datetime import timedelta

from django.db import transaction
from django.db.models import Count, Sum
from django.utils import timezone
from rest_framework import status

from common.dates import family_today, family_zone
from config.errors import ApiError
from push import services as push
from rewards import services as points
from rewards.models import PointEntry

from .models import SLOW, Game, GameProgress, GameRound, GameSettings

MAX_LEVEL = 10
ROUND = 10  # questions in a round; the memory game has 5 boards
FUTURE_SLACK = timedelta(minutes=10)
OLDEST = timedelta(days=7)  # a phone offline for longer than this loses those rounds
DAYS = 7  # the parents see this many days


def start_level(age: int | None) -> int:
    """Where a child starts in every game. The same table is on the phone (child/Brain.kt)."""
    if age is None:
        return 3
    for upto, level in ((5, 1), (6, 2), (7, 3), (8, 4), (9, 5), (10, 6), (12, 7)):
        if age <= upto:
            return level
    return 8


def next_level(level: int, correct: int, total: int) -> int:
    if total <= 0:
        return level
    if correct * 10 >= total * 8:
        return min(MAX_LEVEL, level + 1)
    if correct * 2 < total:
        return max(1, level - 1)
    return level


def passed(correct: int, total: int) -> bool:
    return total > 0 and correct * 10 >= total * 7


def round_points(level: int, correct: int, total: int) -> int:
    if not passed(correct, total):
        return 0
    return 2 + (level - 1) // 4 + (1 if correct == total else 0)


def shortest(game: str, total: int) -> int:
    """Seconds a person needs at the least: memory boards are shown first, moves and spoken answers take time."""
    return total * (2 if game in SLOW else 1)


def age_of(child, today) -> int | None:
    return today.year - child.birth_year if child.birth_year else None


def settings_of(child) -> GameSettings:
    """The parents' choices; an unsaved row with the defaults when they never changed them."""
    try:
        return child.game_settings
    except GameSettings.DoesNotExist:
        return GameSettings(child=child)


def points_on(child, day) -> int:
    return GameRound.objects.filter(child=child, for_date=day).aggregate(total=Sum("points"))["total"] or 0


def progress(child, today) -> list[dict]:
    """Every game with the child's level, also the games never played (at the level for the age)."""
    rows = {p.game: p for p in GameProgress.objects.filter(child=child)}
    first = start_level(age_of(child, today))
    result = []
    for game in Game.values:
        row = rows.get(game)
        result.append({
            "game": game,
            "level": row.level if row else first,
            "rounds": row.rounds if row else 0,
            "passed": row.passed if row else 0,
            "correct": row.correct if row else 0,
            "answered": row.answered if row else 0,
            "last_played_at": row.last_played_at if row else None,
        })
    return result


def changed(child_id) -> None:
    push.sync_child(child_id, "games")


@transaction.atomic
def record(child, data: dict, now=None):
    """One finished round from the phone. Returns (round, created). Sent twice: the first one stands."""
    now = now or timezone.now()
    locked = points.lock_child(child.pk)  # one round at a time per child, so the daily limit holds
    existing = GameRound.objects.filter(child=child, client_id=data["id"]).first()
    if existing:
        return existing, False
    played_at = data["played_at"]
    if played_at > now + FUTURE_SLACK:
        raise ApiError("bad_time", "The round is from the future.", status.HTTP_400_BAD_REQUEST)
    if played_at < now - OLDEST:
        raise ApiError("too_old", "The round is too old to count.", status.HTTP_400_BAD_REQUEST)
    day = played_at.astimezone(family_zone(child.family)).date()
    game, correct, total = data["game"], data["correct"], data["total"]
    row, _ = GameProgress.objects.select_for_update().get_or_create(
        child=child, game=game, defaults={"level": start_level(age_of(child, family_today(child.family, now)))}
    )
    level = min(data["level"], row.level)
    fast = data["seconds"] < shortest(game, total)
    settings = settings_of(child)
    worth = 0 if fast or not settings.enabled else round_points(level, correct, total)
    worth = min(worth, max(0, settings.daily_points - points_on(child, day)))
    played = GameRound.objects.create(
        child=child, client_id=data["id"], game=game, level=level, correct=correct, total=total,
        seconds=data["seconds"], played_at=played_at, for_date=day, points=worth, too_fast=fast,
    )
    row.rounds += 1
    if not fast:
        row.passed += 1 if passed(correct, total) else 0
        row.correct += correct
        row.answered += total
        row.level = next_level(row.level, correct, total)
    if row.last_played_at is None or played_at > row.last_played_at:
        row.last_played_at = played_at
    row.save()
    if worth:
        points.change_points(locked, worth, PointEntry.Reason.GAME, note=game)
    return played, True


def snapshot(child, now=None) -> dict:
    """What the phone needs: whether it may play, today's points from games, the levels."""
    now = now or timezone.now()
    today = family_today(child.family, now)
    settings = settings_of(child)
    return {
        "enabled": settings.enabled,
        "daily_points": settings.daily_points,
        "points_today": points_on(child, today),
        "age": age_of(child, today),
        "progress": progress(child, today),
    }


def report(child, now=None) -> dict:
    """The parents' view: the settings, each game's level and the last week, day by day."""
    now = now or timezone.now()
    today = family_today(child.family, now)
    first = today - timedelta(days=DAYS - 1)
    rows = {
        r["for_date"]: r
        for r in GameRound.objects.filter(child=child, for_date__gte=first, too_fast=False)
        .values("for_date")
        .annotate(rounds=Count("id"), correct=Sum("correct"), total=Sum("total"), points=Sum("points"), seconds=Sum("seconds"))
    }
    days = []
    for back in range(DAYS):
        day = today - timedelta(days=back)
        r = rows.get(day, {})
        days.append({
            "date": day,
            "rounds": r.get("rounds", 0),
            "correct": r.get("correct") or 0,
            "total": r.get("total") or 0,
            "points": r.get("points") or 0,
            "minutes": round((r.get("seconds") or 0) / 60),
        })
    data = snapshot(child, now)
    data["days"] = days
    data["recent"] = list(GameRound.objects.filter(child=child)[:20])
    return data
