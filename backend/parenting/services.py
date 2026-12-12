from rest_framework import status

from billing import services as billing
from config.errors import ApiError

from .content import BY_KEY, LESSONS, language
from .models import LessonRead


def all_open(family_id) -> bool:
    """True when the family's plan opens every lesson, not only the free ones."""
    return billing.current_plan(family_id).all_parent_lessons


def summary(lesson, lang, *, unlocked, read):
    text = lesson[lang]
    return {
        "key": lesson["key"],
        "title": text["title"],
        "intro": text["intro"],
        "minutes": lesson["minutes"],
        "ages": lesson["ages"],
        "free": lesson["free"],
        "locked": not (unlocked or lesson["free"]),
        "read": read,
    }


def overview(user, family_id, lang):
    lang = language(lang)
    unlocked = all_open(family_id)
    read = set(LessonRead.objects.filter(user=user).values_list("lesson", flat=True))
    lessons = [summary(lesson, lang, unlocked=unlocked, read=lesson["key"] in read) for lesson in LESSONS]
    return {
        "lessons": lessons,
        "read": sum(1 for lesson in lessons if lesson["read"]),
        "total": len(lessons),
        "all_open": unlocked,
    }


def find(key):
    lesson = BY_KEY.get(key)
    if lesson is None:
        raise ApiError("not_found", "No such lesson.", status.HTTP_404_NOT_FOUND)
    return lesson


def require_open(family_id, lesson):
    if lesson["free"]:
        return
    plan = billing.current_plan(family_id)
    if not plan.all_parent_lessons:
        raise ApiError(
            "plan_limit",
            "This lesson opens with Premium.",
            status.HTTP_403_FORBIDDEN,
            limit="all_parent_lessons",
            allowed=0,
            plan=plan.code,
        )


def detail(user, family_id, key, lang):
    lang = language(lang)
    lesson = find(key)
    require_open(family_id, lesson)
    text = lesson[lang]
    data = summary(lesson, lang, unlocked=True, read=LessonRead.objects.filter(user=user, lesson=key).exists())
    data["points"] = list(text["points"])
    data["try_today"] = text["try"]
    return data


def mark_read(user, family_id, key, lang):
    lesson = find(key)
    require_open(family_id, lesson)
    LessonRead.objects.get_or_create(user=user, lesson=key)
    return detail(user, family_id, key, lang)
