"""Video lessons: YouTube videos for the child's subjects, more of them for the weaker ones.

Where the videos come from, for each subject:
- the videos, playlists and channels the parents allowed (rules.AllowedItem) with that subject:
  a channel or a playlist gives its latest videos through YouTube's public feed, no key needed;
- with YOUTUBE_API_KEY on the server, a YouTube search for the subject and the child's class, in the
  app's language, with YouTube's strict safe search and only videos that may play inside apps.

The list is 24 videos, split between the subjects by their shares (focus.py), mixed so the weakest
subject comes first, and it changes every day. Videos the parents hid are left out. Searches and
feeds are kept for a day, so one search serves every family.
"""
import json
import logging
import random
import urllib.parse
import urllib.request
import xml.etree.ElementTree as ET

from django.conf import settings
from django.core.cache import cache

from common.dates import family_today

from . import focus
from .models import Grade, HiddenVideo, Subject

log = logging.getLogger(__name__)

FEED_SIZE = 24
KEEP_S = 24 * 3600
KEEP_FAILED_S = 600
LANGS = ("uz", "ru", "en")

ATOM = "{http://www.w3.org/2005/Atom}"
YT = "{http://www.youtube.com/xml/schemas/2015}"


def searching() -> bool:
    return bool(getattr(settings, "YOUTUBE_API_KEY", ""))


def _get(url: str) -> bytes:
    request = urllib.request.Request(url, headers={"User-Agent": "Birga/1.0"})
    with urllib.request.urlopen(request, timeout=8) as response:
        return response.read()


def search(query: str, lang: str) -> list[dict]:
    """Up to 25 videos YouTube finds for [query]; [] without a key or when YouTube does not answer."""
    if not searching():
        return []
    key = "yt:search:" + lang + ":" + query
    kept = cache.get(key)
    if kept is not None:
        return kept
    params = {
        "part": "snippet", "type": "video", "q": query, "maxResults": 25, "safeSearch": "strict",
        "videoEmbeddable": "true", "relevanceLanguage": lang, "key": settings.YOUTUBE_API_KEY,
    }
    try:
        data = json.loads(_get("https://www.googleapis.com/youtube/v3/search?" + urllib.parse.urlencode(params)))
        found = [
            {"id": item["id"]["videoId"], "title": item["snippet"].get("title", ""), "channel": item["snippet"].get("channelTitle", "")}
            for item in data.get("items", []) if item.get("id", {}).get("videoId")
        ]
    except Exception as error:  # noqa: BLE001 — a search that fails leaves the list shorter, never broken
        log.warning("YouTube search failed: %s", error)
        cache.set(key, [], KEEP_FAILED_S)
        return []
    cache.set(key, found, KEEP_S)
    return found


def latest(kind: str, ref: str) -> list[dict]:
    """The latest videos of a channel or a playlist from YouTube's public feed."""
    param = {"channel": "channel_id", "playlist": "playlist_id"}.get(kind)
    if param is None:
        return []
    key = f"yt:feed:{kind}:{ref}"
    kept = cache.get(key)
    if kept is not None:
        return kept
    try:
        root = ET.fromstring(_get(f"https://www.youtube.com/feeds/videos.xml?{param}={urllib.parse.quote(ref)}"))
        found = []
        for entry in root.findall(ATOM + "entry"):
            video = entry.findtext(YT + "videoId")
            if video:
                found.append({"id": video, "title": entry.findtext(ATOM + "title") or "", "channel": entry.findtext(ATOM + "author/" + ATOM + "name") or ""})
    except Exception as error:  # noqa: BLE001
        log.warning("YouTube feed failed: %s", error)
        cache.set(key, [], KEEP_FAILED_S)
        return []
    cache.set(key, found, KEEP_S)
    return found


def school_class(child, today) -> int | None:
    """The child's class at school from the birth year (7 years old = 1st class), 1 to 11."""
    if not child.birth_year:
        return None
    return max(1, min(11, today.year - child.birth_year - 6))


def query(subject, topic: str, lang: str, grade: int | None) -> str:
    """What to search for. In Uzbek the parents' own words ("Zoologiya" finds better than "biologiya")."""
    words = subject.name if lang == "uz" or topic not in focus.TOPICS else focus.TOPICS[topic][1][lang]
    if lang == "ru":
        return f"{words} {grade} класс урок" if grade else f"{words} урок для детей"
    if lang == "en":
        return f"{words} grade {grade} lesson" if grade else f"{words} lesson for kids"
    return f"{words} {grade}-sinf dars" if grade else f"{words} dars"


def wider(subject, topic: str, lang: str, grade: int | None, count: int) -> list[dict]:
    """The search for one subject, made wider while it finds too few: few Uzbek lessons exist for
    some subjects and classes. First the parents' words, then the subject's usual name, then the
    same lesson in Russian and in English (the app's language first). Each search is kept a day,
    so the wider ones cost nothing more for the next family."""
    wanted = 2 * count
    tries = [(lang, query(subject, topic, lang, grade))]
    if topic in focus.TOPICS:
        general = Subject(name=focus.TOPICS[topic][1]["uz"])
        tries.append(("uz", query(general, topic, "uz", grade)))
        tries += [(other, query(subject, topic, other, grade)) for other in LANGS if other != lang]
        # A class with too few lessons: the same subject without the class.
        tries.append(("ru", query(subject, topic, "ru", None)))
    found: list[dict] = []
    seen: set[str] = set()
    done: set[str] = set()
    for language, words in tries:
        if len(found) >= wanted:
            break
        if words in done:
            continue
        done.add(words)
        for video in search(words, language):
            if video["id"] not in seen:
                seen.add(video["id"])
                found.append({**video, "first": language == lang})
    return found


def levels(child, today) -> list[tuple[Subject, str, float]]:
    """Each subject with its topic and level."""
    from datetime import timedelta

    from django.db.models import Avg

    from .services import AVERAGE_BACK

    averages = {
        row["subject"]: row["average"]
        for row in Grade.objects.filter(child=child, date__gte=today - timedelta(days=AVERAGE_BACK)).order_by()
        .values("subject").annotate(average=Avg("value"))
    }
    return [
        (subject, focus.topic_of(subject), focus.level(subject.mark, averages.get(subject.id), subject.low_interest))
        for subject in Subject.objects.filter(child=child)
    ]


def focus_list(rows: list[tuple[Subject, str, float]]) -> list[dict]:
    """The subjects with their level and share of the videos, the biggest share first."""
    parts = focus.shares([value for _, _, value in rows])
    result = [
        {"subject": subject.id, "name": subject.name, "topic": topic, "level": round(value, 1), "share": share}
        for (subject, topic, value), share in zip(rows, parts)
    ]
    return sorted(result, key=lambda row: (-row["share"], row["name"]))


def _own(child, subject, topic: str) -> list[dict]:
    """The videos, playlists and channels the parents allowed with this subject."""
    from rules.models import AllowedItem

    own = []
    name = focus.plain(subject.name)
    for item in AllowedItem.objects.filter(child=child).exclude(kind=AllowedItem.Kind.SITE).order_by("created_at"):
        same = item.subject and (focus.plain(item.subject) == name or (topic != "other" and focus.guess_topic(item.subject) == topic))
        if not same:
            continue
        if item.kind == AllowedItem.Kind.VIDEO:
            own.append({"id": item.ref, "title": item.title, "channel": ""})
        else:
            own.extend(latest(item.kind, item.ref))
    return own


def feed(child, lang: str = "uz", now=None) -> dict:
    """The day's video lessons for [child]."""
    lang = lang if lang in LANGS else "uz"
    today = family_today(child.family, now)
    measured = levels(child, today)
    rows = focus_list(measured)
    grade = school_class(child, today)
    hidden = set(HiddenVideo.objects.filter(child=child).values_list("video", flat=True))
    subjects = {subject.id: (subject, topic) for subject, topic, _ in measured}
    counts = focus.split([row["share"] for row in rows], FEED_SIZE)
    seen = set(hidden)
    picked: list[list[dict]] = []
    for row, count in zip(rows, counts):
        subject, topic = subjects[row["subject"]]
        # The parents' videos stay ahead of the search; within each, the day picks other videos.
        day = random.Random(f"{child.id}:{today.isoformat()}:{subject.id}")
        own = _own(child, subject, topic)
        found = wider(subject, topic, lang, grade, count) if count else []
        day.shuffle(own)
        day.shuffle(found)
        # Lessons in the app's language before those in another one.
        found.sort(key=lambda video: not video.pop("first", True))
        pool = own + found
        chosen = []
        for video in pool:
            if len(chosen) >= count:
                break
            if video["id"] in seen:
                continue
            seen.add(video["id"])
            chosen.append({**video, "subject": row["subject"], "subject_name": row["name"], "topic": row["topic"]})
        picked.append(chosen)
    videos = []
    for index in focus.interleave([len(part) for part in picked]):
        videos.append(picked[index].pop(0))
    return {"focus": rows, "videos": videos, "searching": searching(), "class": grade}
