"""Aql oʻyinlari: levels, points and the parents' view.

The phone runs the games by itself (it works without the internet) and sends each finished round.
The server is the judge of what a round is worth:

- The level moves by the same rule as on the phone: 8 of 10 right goes one level up, under half
  goes one down. The server keeps its own count, so a phone cannot claim a level it never reached.
- A round with 7 of 10 or more right earns 2 to 4 points (higher levels earn more) and 1 more when
  every answer was right, until the parents' daily limit (GameSettings.daily_points) is reached.
- A round finished faster than a person can read the questions earns nothing and moves nothing.
- Kunning oʻyini: each day the family gets one game, the same for every child. The first good round
  of it that day earns CHALLENGE_BONUS more points (still within the daily limit), and the children
  see each other's best score in it.
- Oila reytingi: the family's children side by side: points from games this week, good rounds, and
  how many days in a row they played well.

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

from .models import SLOW, AdultRound, Game, GameProgress, GameRound, GameSettings

MAX_LEVEL = 10
ROUND = 10  # questions in a round; the memory game has 5 boards
FUTURE_SLACK = timedelta(minutes=10)
OLDEST = timedelta(days=7)  # a phone offline for longer than this loses those rounds
DAYS = 7  # the parents see this many days
CHALLENGE_BONUS = 3
# Games every child can play anywhere: no camera, no speaking. The daily challenge is one of them.
CHALLENGES = [
    Game.COUNT, Game.NEXT, Game.ODD, Game.MEMORY, Game.COLORS, Game.COMPARE, Game.CLOCK,
    Game.MONEY, Game.ARROWS, Game.SUDOKU, Game.BINARY, Game.PATH, Game.PAIRS,
]
STREAK_DAYS = 60  # the longest run of days counted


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


def challenge_game(family, day) -> str:
    """The family's game of the day. Each family has its own order, and it never repeats the day before."""
    seed = int(family.pk.hex[-8:], 16) if family.pk else 0
    return CHALLENGES[(day.toordinal() + seed) % len(CHALLENGES)].value


def good(row) -> bool:
    """A counted round that went well (7 of 10 or more right)."""
    return not row.too_fast and passed(row.correct, row.total)


def percent(correct: int, total: int) -> int:
    return correct * 100 // total if total else 0


def streak(days: set, today) -> int:
    """Days in a row with a good round, up to today. A run that ended yesterday still counts until today ends."""
    day = today if today in days else today - timedelta(days=1)
    count = 0
    while day in days:
        count += 1
        day -= timedelta(days=1)
    return count


def challenge(child, today) -> dict:
    """Today's family game for this child: which game, the bonus, and whether the bonus is taken."""
    game = challenge_game(child.family, today)
    rounds = GameRound.objects.filter(child=child, for_date=today, game=game)
    return {
        "game": game,
        "date": today,
        "bonus": CHALLENGE_BONUS,
        "done": any(good(r) for r in rounds),
    }


def family_board(family, today, me=None, me_user=None) -> list[dict]:
    """The family side by side, best first: this week's points from games, good rounds, days in a row
    and today's best score in the family game. The children whose games are on, and the adults who
    played the family game lately (their points are what a child would earn, for the board only).
    [me] is the child the answer is for, [me_user] the adult."""
    children = [
        c for c in family.children.select_related("game_settings").order_by("created_at")
        if settings_of(c).enabled
    ]
    monday = today - timedelta(days=today.weekday())
    since = today - timedelta(days=STREAK_DAYS)
    game = challenge_game(family, today)
    board = {}
    for c in children:
        board[("child", c.pk)] = {"key": c.pk, "adult": False, "name": c.name, "avatar": c.avatar,
                                  "me": me is not None and c.pk == me.pk}
    rows = [
        (("child", child_id), day, played, correct, total, seconds, worth)
        for child_id, day, played, correct, total, seconds, worth in GameRound.objects.filter(
            child__in=children, for_date__gte=since, too_fast=False
        ).values_list("child_id", "for_date", "game", "correct", "total", "seconds", "points")
    ]
    members = {m.user_id: m.user for m in family.memberships.select_related("user")}
    adult_rows = AdultRound.objects.filter(
        family=family, user_id__in=members.keys(), for_date__gte=since, too_fast=False
    ).values_list("user_id", "for_date", "game", "correct", "total", "seconds", "score")
    for user_id, day, played, correct, total, seconds, worth in adult_rows:
        key = ("adult", user_id)
        if key not in board:
            user = members[user_id]
            board[key] = {"key": user_id, "adult": True, "name": user.full_name or "",
                          "avatar": str(user.avatar), "me": me_user is not None and user_id == me_user.pk}
        rows.append((key, day, played, correct, total, seconds, worth))
    for row in board.values():
        row.update(week_points=0, week_rounds=0, days=set(), best=None)
    for key, day, played, correct, total, seconds, worth in rows:
        row = board[key]
        well = passed(correct, total)
        if well:
            row["days"].add(day)
        if day >= monday:
            row["week_points"] += worth
            row["week_rounds"] += 1 if well else 0
        if day == today and played == game:
            score = (percent(correct, total), -seconds)
            if row["best"] is None or score > row["best"]:
                row["best"] = score
    ordered = sorted(
        board.values(),
        key=lambda r: (-r["week_points"], -r["week_rounds"], r["adult"], r["name"].lower()),
    )
    result = []
    for index, row in enumerate(ordered):
        same = result and (result[-1]["week_points"], result[-1]["week_rounds"]) == (row["week_points"], row["week_rounds"])
        result.append({
            "child_id": None if row["adult"] else row["key"],
            "user_id": row["key"] if row["adult"] else None,
            "adult": row["adult"],
            "name": row["name"],
            "avatar": row["avatar"],
            "me": row["me"],
            "rank": result[-1]["rank"] if same else index + 1,
            "week_points": row["week_points"],
            "week_rounds": row["week_rounds"],
            "streak": streak(row["days"], today),
            "challenge_percent": row["best"][0] if row["best"] else None,
            "challenge_seconds": -row["best"][1] if row["best"] else None,
        })
    return result


# --- Adults: the family game in the parents' app ----------------------------------------------

ADULT_START = 8  # the level an adult starts at, as for a child of 13 and over
ADULT_DAILY = 20  # an adult's board points a day, as the children's default limit


def adult_level(user, family, game) -> int:
    """The highest level the adult's rounds have earned: a lower level picked for practice does not lower it."""
    rounds = AdultRound.objects.filter(user=user, family=family, game=game, too_fast=False)[:200]
    levels = [next_level(r.level, r.correct, r.total) for r in rounds]
    return max(levels) if levels else ADULT_START


def adult_challenge(user, family, today) -> dict:
    game = challenge_game(family, today)
    rounds = AdultRound.objects.filter(user=user, family=family, for_date=today, game=game)
    return {"game": game, "date": today, "bonus": CHALLENGE_BONUS, "done": any(good(r) for r in rounds)}


def adult_score_on(user, family, day) -> int:
    return AdultRound.objects.filter(user=user, family=family, for_date=day).aggregate(total=Sum("score"))["total"] or 0


def adult_snapshot(user, family, now=None) -> dict:
    """What the parents' app needs to play: the family game, the board, the adult's level in each game."""
    now = now or timezone.now()
    today = family_today(family, now)
    return {
        "challenge": adult_challenge(user, family, today),
        "family": family_board(family, today, me_user=user),
        "levels": [{"game": g.value, "level": adult_level(user, family, g)} for g in CHALLENGES],
        "points_today": adult_score_on(user, family, today),
    }


@transaction.atomic
def record_adult(user, family, data: dict, now=None):
    """One round an adult played. Only the games every child can play anywhere (CHALLENGES)."""
    now = now or timezone.now()
    existing = AdultRound.objects.filter(user=user, client_id=data["id"]).first()
    if existing:
        return existing, False
    game, correct, total = data["game"], data["correct"], data["total"]
    if game not in {g.value for g in CHALLENGES}:
        raise ApiError("not_for_adults", "This game is not in the family game.", status.HTTP_400_BAD_REQUEST)
    played_at = data["played_at"]
    if played_at > now + FUTURE_SLACK:
        raise ApiError("bad_time", "The round is from the future.", status.HTTP_400_BAD_REQUEST)
    if played_at < now - OLDEST:
        raise ApiError("too_old", "The round is too old to count.", status.HTTP_400_BAD_REQUEST)
    day = played_at.astimezone(family_zone(family)).date()
    level = data["level"]
    fast = data["seconds"] < shortest(game, total)
    worth = 0 if fast else round_points(level, correct, total)
    bonus = 0
    if worth and game == challenge_game(family, day):
        earlier = AdultRound.objects.filter(user=user, family=family, for_date=day, game=game)
        if not any(good(r) for r in earlier):
            bonus = CHALLENGE_BONUS
    left = max(0, ADULT_DAILY - adult_score_on(user, family, day))
    bonus = min(bonus, max(0, left - min(worth, left)))
    worth = min(worth + bonus, left)
    played = AdultRound.objects.create(
        family=family, user=user, client_id=data["id"], game=game, level=level, correct=correct, total=total,
        seconds=data["seconds"], played_at=played_at, for_date=day, score=worth, too_fast=fast,
    )
    played.bonus = bonus
    return played, True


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
    bonus = 0
    if worth and game == challenge_game(child.family, day):
        earlier = GameRound.objects.filter(child=child, for_date=day, game=game)
        if not any(good(r) for r in earlier):
            bonus = CHALLENGE_BONUS
    left = max(0, settings.daily_points - points_on(child, day))
    bonus = min(bonus, max(0, left - min(worth, left)))
    worth = min(worth + bonus, left)
    played = GameRound.objects.create(
        child=child, client_id=data["id"], game=game, level=level, correct=correct, total=total,
        seconds=data["seconds"], played_at=played_at, for_date=day, points=worth, too_fast=fast,
    )
    row.rounds += 1
    if not fast:
        row.passed += 1 if passed(correct, total) else 0
        row.correct += correct
        row.answered += total
        # A lower level the child picked for practice leaves the level where it is: only a round at
        # the child's own level moves it.
        if level >= row.level:
            row.level = next_level(row.level, correct, total)
    if row.last_played_at is None or played_at > row.last_played_at:
        row.last_played_at = played_at
    row.save()
    if worth:
        points.change_points(locked, worth, PointEntry.Reason.GAME, note=game)
    played.bonus = bonus  # not kept: only for the phone's answer
    return played, True


def snapshot(child, now=None) -> dict:
    """What the phone needs: whether it may play, today's points from games, the levels."""
    now = now or timezone.now()
    today = family_today(child.family, now)
    settings = settings_of(child)
    return {
        "enabled": settings.enabled,
        "daily_points": settings.daily_points,
        "hidden": [game for game in settings.hidden if game in Game.values],
        "points_today": points_on(child, today),
        "age": age_of(child, today),
        "progress": progress(child, today),
        "challenge": challenge(child, today),
        "family": family_board(child.family, today, me=child),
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
