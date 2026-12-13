"""Soʻz yodlash: today's words, the boxes, points and the parents' view.

The phone fetches today's words (the ones due, then a few new ones), asks them without the
internet if need be, and sends every answer. The server is the judge:

- Only a word's first answer on a day it is due moves it: right moves it to the next box, wrong
  back to the first. Asking the same word again in the same session changes nothing.
- A right answer that moves a word earns 1 point, until the parents' daily limit
  (WordSettings.daily_points) is reached. A word answered right in the fifth box is learned.

The same box rules are on the phone (child/Words.kt), so it can show the next box at once.
"""
from datetime import timedelta

from django.db import transaction
from django.db.models import Count, Q, Sum
from django.utils import timezone
from rest_framework import status

from common.dates import family_today, family_zone
from config.errors import ApiError
from push import services as push
from rewards import services as points
from rewards.models import PointEntry

from .models import Word, WordList, WordReview, WordSettings, WordState

BOXES = 5
WAIT = {1: 1, 2: 2, 3: 4, 4: 7, 5: 14}  # days until a word in this box comes back
LEARNED_WAIT = 30  # a learned word comes back once a month
DUE_MAX = 30  # words due at the most in one day's list
EXTRA = 40  # other words sent along, for the wrong choices of a question
DEFAULT_LISTS = 2
MAX_LISTS = 50  # lists the parents can make for one child
MAX_WORDS = 300  # words in one list
FUTURE_SLACK = timedelta(minutes=10)
OLDEST = timedelta(days=7)
DAYS = 7


def after(box: int, right: bool) -> tuple[int, int, bool]:
    """(new box, days until it comes back, learned now) for an answer that counts."""
    if not right:
        return 1, WAIT[1], False
    if box >= BOXES:
        return BOXES, LEARNED_WAIT, True
    return box + 1, WAIT[box + 1], False


def age_of(child, today) -> int | None:
    return today.year - child.birth_year if child.birth_year else None


def settings_of(child) -> WordSettings:
    try:
        return child.word_settings
    except WordSettings.DoesNotExist:
        return WordSettings(child=child)


def default_lists(child, today) -> list[WordList]:
    """Two of Birga's English lists that fit the child's age (the first two when none fits)."""
    english = list(WordList.objects.filter(child=None, lang="en"))
    age = age_of(child, today)
    fits = [
        lst for lst in english
        if age is None or ((lst.min_age is None or lst.min_age <= age) and (lst.max_age is None or age <= lst.max_age))
    ]
    return (fits or english)[:DEFAULT_LISTS]


def chosen(child, settings, today) -> list[WordList]:
    """Birga's lists the child learns: the parents' choice, or the defaults when they never chose."""
    if settings._state.adding:  # no row yet: BaseModel gives every new row an id, so pk is never None
        return default_lists(child, today)
    return list(settings.lists.order_by("position"))


def active_lists(child, settings, today) -> list[WordList]:
    """The parents' own lists first, then Birga's chosen ones."""
    return list(WordList.objects.filter(child=child)) + chosen(child, settings, today)


def own_word(child, word_id):
    """A word the child may answer: from Birga's lists or from their parents' lists."""
    return Word.objects.select_related("word_list").filter(
        Q(word_list__child=None) | Q(word_list__child=child), pk=word_id
    ).first()


def points_on(child, day) -> int:
    return WordReview.objects.filter(child=child, for_date=day).aggregate(total=Sum("points"))["total"] or 0


def changed(child_id) -> None:
    push.sync_child(child_id, "words")


def word_data(word, state=None) -> dict:
    return {
        "id": word.id,
        "text": word.text,
        "meaning": word.meaning,
        "meanings": word.meanings or {},
        "lang": word.word_list.lang,
        "list": word.word_list.title,
        "box": state.box if state else 0,
        "new": state is None,
        "learned": bool(state and state.learned_at),
    }


def plan(child, settings, today) -> tuple[list[dict], list[dict]]:
    """Today's words (due first, then new) and other words for the wrong choices."""
    lists = active_lists(child, settings, today)
    ids = [lst.id for lst in lists]
    due = list(
        WordState.objects.filter(child=child, due_on__lte=today, word__word_list_id__in=ids)
        .select_related("word__word_list").order_by("due_on", "box")[:DUE_MAX]
    )
    words = [word_data(s.word, s) for s in due]
    seen_today = WordState.objects.filter(child=child, first_seen_on=today).count()
    room = max(0, settings.new_per_day - seen_today) if settings.enabled else 0
    picked = {w["id"] for w in words}
    if room:
        known = set(WordState.objects.filter(child=child).values_list("word_id", flat=True))
        for lst in lists:
            for word in Word.objects.filter(word_list=lst).select_related("word_list"):
                if room and word.id not in known:
                    words.append(word_data(word))
                    picked.add(word.id)
                    room -= 1
            if not room:
                break
    extra = []
    for lst in lists:
        for word in Word.objects.filter(word_list=lst).select_related("word_list"):
            if len(extra) < EXTRA and word.id not in picked:
                extra.append({
                    "id": word.id, "text": word.text, "meaning": word.meaning,
                    "meanings": word.meanings or {}, "lang": lst.lang,
                })
        if len(extra) >= EXTRA:
            break
    return words, extra


def counts(child, settings, today) -> dict:
    states = WordState.objects.filter(child=child)
    return {
        "learned": states.filter(learned_at__isnull=False).count(),
        "learning": states.filter(learned_at__isnull=True).count(),
    }


def snapshot(child, now=None) -> dict:
    """What the phone needs: whether words are on, today's points and today's words."""
    now = now or timezone.now()
    today = family_today(child.family, now)
    settings = settings_of(child)
    words, extra = plan(child, settings, today)
    return {
        "enabled": settings.enabled,
        "daily_points": settings.daily_points,
        "new_per_day": settings.new_per_day,
        "points_today": points_on(child, today),
        **counts(child, settings, today),
        "words": words if settings.enabled else [],
        "extra": extra if settings.enabled else [],
    }


@transaction.atomic
def record(child, data: dict, now=None):
    """One answer from the phone. Returns (review, state). Sent twice: the first one stands."""
    now = now or timezone.now()
    locked = points.lock_child(child.pk)  # one answer at a time per child, so the daily limit holds
    existing = WordReview.objects.filter(child=child, client_id=data["id"]).select_related("word").first()
    if existing:
        return existing, WordState.objects.filter(child=child, word=existing.word).first()
    at = data["at"]
    if at > now + FUTURE_SLACK:
        raise ApiError("bad_time", "The answer is from the future.", status.HTTP_400_BAD_REQUEST)
    if at < now - OLDEST:
        raise ApiError("too_old", "The answer is too old to count.", status.HTTP_400_BAD_REQUEST)
    word = own_word(child, data["word"])
    if word is None:
        raise ApiError("unknown_word", "No such word for this child.", status.HTTP_400_BAD_REQUEST)
    day = at.astimezone(family_zone(child.family)).date()
    state, _ = WordState.objects.select_for_update().get_or_create(
        child=child, word=word, defaults={"due_on": day, "first_seen_on": day, "last_seen_on": day}
    )
    counted = state.due_on <= day and not WordReview.objects.filter(child=child, word=word, for_date=day, counted=True).exists()
    settings = settings_of(child)
    worth = 0
    if counted:
        box, wait, learned = after(state.box, data["right"])
        state.box = box
        state.due_on = day + timedelta(days=wait)
        if data["right"]:
            state.right += 1
            if learned and state.learned_at is None:
                state.learned_at = at
            if settings.enabled:
                worth = min(1, max(0, settings.daily_points - points_on(child, day)))
        else:
            state.wrong += 1
            state.learned_at = None
    if day > state.last_seen_on:
        state.last_seen_on = day
    state.save()
    review = WordReview.objects.create(
        child=child, client_id=data["id"], word=word, right=data["right"], way=data["way"],
        at=at, for_date=day, counted=counted, points=worth,
    )
    if worth:
        points.change_points(locked, worth, PointEntry.Reason.WORDS, note=word.text[:120])
    return review, state


# --- The parents' lists ---------------------------------------------------------------------


def clean_words(rows: list[dict]) -> list[tuple[str, str]]:
    """The words as typed, with spaces trimmed; the same word twice keeps its last meaning."""
    seen = {}
    for row in rows:
        text = " ".join(row["text"].split())
        meaning = " ".join(row["meaning"].split())
        if text and meaning:
            seen.pop(text, None)
            seen[text] = meaning
    return list(seen.items())


@transaction.atomic
def save_list(child, data: dict, word_list: WordList | None = None) -> WordList:
    """Make a list, or change one: words with the same text keep the child's progress."""
    words = clean_words(data.get("words") or [])
    if word_list is None:
        if WordList.objects.filter(child=child).count() >= MAX_LISTS:
            raise ApiError("too_many_lists", "This child has the most lists already.", status.HTTP_400_BAD_REQUEST)
        if not words:
            raise ApiError("no_words", "A list needs at least one word.", status.HTTP_400_BAD_REQUEST)
        word_list = WordList.objects.create(child=child, title=data["title"], lang=data["lang"])
    else:
        for field in ("title", "lang"):
            if field in data:
                setattr(word_list, field, data[field])
        word_list.save()
        if "words" not in data:
            return word_list
        if not words:
            raise ApiError("no_words", "A list needs at least one word.", status.HTTP_400_BAD_REQUEST)
    existing = {w.text: w for w in Word.objects.filter(word_list=word_list)}
    for index, (text, meaning) in enumerate(words):
        word = existing.pop(text, None)
        if word is None:
            Word.objects.create(word_list=word_list, text=text, meaning=meaning, position=index)
        elif (word.meaning, word.position) != (meaning, index):
            word.meaning, word.position = meaning, index
            word.save(update_fields=["meaning", "position", "updated_at"])
    Word.objects.filter(pk__in=[w.pk for w in existing.values()]).delete()
    return word_list


# --- The parents' view ----------------------------------------------------------------------


def list_data(child, lst, picked: set, learned: dict, started: dict, words=False) -> dict:
    data = {
        "id": lst.id,
        "title": lst.title,
        "lang": lst.lang,
        "own": lst.child_id is not None,
        "on": lst.child_id is not None or lst.id in picked,
        "min_age": lst.min_age,
        "max_age": lst.max_age,
        "words_count": lst.words_count,
        "learned": learned.get(lst.id, 0),
        "started": started.get(lst.id, 0),
    }
    if words:
        data["words"] = [{"id": w.id, "text": w.text, "meaning": w.meaning} for w in lst.words.all()]
    return data


def report(child, now=None) -> dict:
    """The settings, every list with the child's progress in it, the last week and the hard words."""
    now = now or timezone.now()
    today = family_today(child.family, now)
    settings = settings_of(child)
    picked = {lst.id for lst in chosen(child, settings, today)}
    states = WordState.objects.filter(child=child)
    started = dict(states.values_list("word__word_list").annotate(n=Count("id")))
    learned = dict(states.filter(learned_at__isnull=False).values_list("word__word_list").annotate(n=Count("id")))
    lists = WordList.objects.filter(Q(child=None) | Q(child=child)).annotate(words_count=Count("words"))
    builtin = [list_data(child, lst, picked, learned, started) for lst in lists if lst.child_id is None]
    own = [
        list_data(child, lst, picked, learned, started, words=True)
        for lst in lists.filter(child=child).prefetch_related("words")
    ]
    first = today - timedelta(days=DAYS - 1)
    rows = {
        r["for_date"]: r
        for r in WordReview.objects.filter(child=child, for_date__gte=first, counted=True)
        .values("for_date")
        .annotate(answers=Count("id"), right=Count("id", filter=Q(right=True)), points=Sum("points"))
    }
    fresh = dict(states.filter(first_seen_on__gte=first).values_list("first_seen_on").annotate(n=Count("id")))
    days = []
    for back in range(DAYS):
        day = today - timedelta(days=back)
        r = rows.get(day, {})
        days.append({
            "date": day,
            "answers": r.get("answers", 0),
            "right": r.get("right", 0),
            "points": r.get("points") or 0,
            "new_words": fresh.get(day, 0),
        })
    hard = [
        {"text": s.word.text, "meaning": s.word.meaning, "wrong": s.wrong, "right": s.right, "box": s.box}
        for s in states.filter(wrong__gt=0, learned_at__isnull=True).select_related("word").order_by("-wrong", "box")[:5]
    ]
    due = states.filter(due_on__lte=today, word__word_list_id__in=[lst.id for lst in active_lists(child, settings, today)]).count()
    return {
        "enabled": settings.enabled,
        "daily_points": settings.daily_points,
        "new_per_day": settings.new_per_day,
        "points_today": points_on(child, today),
        "age": age_of(child, today),
        **counts(child, settings, today),
        "due_today": due,
        "builtin": builtin,
        "own": own,
        "days": days,
        "hard": hard,
    }
