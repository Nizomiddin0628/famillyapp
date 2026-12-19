"""Kundalik: what the parents and the child see, and the checks on what they add."""
from datetime import timedelta

from django.db.models import Avg, Count
from rest_framework import status

from common.dates import family_today
from config.errors import ApiError
from push import services as push

from . import focus
from .models import Grade, Homework, Subject, TimetableLesson

MAX_SUBJECTS = 30
HOMEWORK_BACK = 7  # done or not, homework stays in view this many days after it was due
GRADES_BACK = 30  # the marks listed
AVERAGE_BACK = 90  # the days the average of a subject is taken over
GRADE_OLDEST = 60  # a mark older than this many days is not taken from the phone


def changed(child_id) -> None:
    push.sync_child(child_id, "diary")


def subject_of(child, subject_id) -> Subject:
    subject = Subject.objects.filter(child=child, pk=subject_id).first()
    if subject is None:
        raise ApiError("bad_subject", "No such subject for this child.", status.HTTP_400_BAD_REQUEST)
    return subject


def add_subject(child, name: str) -> Subject:
    name = " ".join(name.split())
    if Subject.objects.filter(child=child).count() >= MAX_SUBJECTS:
        raise ApiError("too_many", "Too many subjects.", status.HTTP_400_BAD_REQUEST)
    if Subject.objects.filter(child=child, name__iexact=name).exists():
        raise ApiError("exists", "This subject is already there.", status.HTTP_400_BAD_REQUEST)
    return Subject.objects.create(child=child, name=name)


def rename_subject(subject, name: str) -> None:
    name = " ".join(name.split())
    if Subject.objects.filter(child_id=subject.child_id, name__iexact=name).exclude(pk=subject.pk).exists():
        raise ApiError("exists", "This subject is already there.", status.HTTP_400_BAD_REQUEST)
    subject.name = name
    subject.save(update_fields=["name", "updated_at"])


def change_subject(subject, data: dict) -> None:
    """The parents' mark, "not interested", the topic or the name."""
    if "name" in data:
        rename_subject(subject, data["name"])
    fields = [key for key in ("mark", "low_interest", "topic") if key in data]
    for key in fields:
        setattr(subject, key, data[key])
    if fields:
        subject.save(update_fields=fields + ["updated_at"])


def set_timetable(child, lessons: list[dict]) -> None:
    """The whole week at once: what is not in [lessons] is removed."""
    places = set()
    rows = []
    for item in lessons:
        place = (item["weekday"], item["position"])
        if place in places:
            raise ApiError("twice", "Two subjects at one place.", status.HTTP_400_BAD_REQUEST)
        places.add(place)
        rows.append(TimetableLesson(child=child, weekday=place[0], position=place[1], subject=subject_of(child, item["subject"])))
    TimetableLesson.objects.filter(child=child).delete()
    TimetableLesson.objects.bulk_create(rows)


def check_grade_date(child, day, now=None) -> None:
    today = family_today(child.family, now)
    if day > today:
        raise ApiError("bad_date", "The mark is from the future.", status.HTTP_400_BAD_REQUEST)
    if day < today - timedelta(days=GRADE_OLDEST):
        raise ApiError("too_old", "The mark is too old.", status.HTTP_400_BAD_REQUEST)


def homework_from_phone(child, data: dict) -> Homework:
    existing = Homework.objects.filter(child=child, client_id=data["id"]).first()
    if existing is not None:
        return existing
    subject = subject_of(child, data["subject"])
    return Homework.objects.create(
        child=child, subject=subject, due_date=data["due_date"], text=data["text"].strip(), by_child=True, client_id=data["id"],
    )


def grade_from_phone(child, data: dict, now=None) -> tuple[Grade, bool]:
    existing = Grade.objects.filter(child=child, client_id=data["id"]).first()
    if existing is not None:
        return existing, False
    subject = subject_of(child, data["subject"])
    check_grade_date(child, data["date"], now)
    grade = Grade.objects.create(
        child=child, subject=subject, date=data["date"], value=data["value"], note=data.get("note", "").strip(),
        by_child=True, client_id=data["id"],
    )
    return grade, True


def tell_parents(grade) -> None:
    child = grade.child
    params = {"child": child.name, "subject": grade.subject.name, "value": grade.value}
    push.notify_parents(child.family_id, "grade_new", params, data={"child": str(child.id)})


def mark_done(homework, done: bool, now) -> None:
    homework.done = done
    homework.done_at = now if done else None
    homework.save(update_fields=["done", "done_at", "updated_at"])


def snapshot(child, now=None) -> dict:
    """The diary: subjects with their averages, the week, homework in view and the latest marks."""
    today = family_today(child.family, now)
    averages = {
        row["subject"]: row
        for row in Grade.objects.filter(child=child, date__gte=today - timedelta(days=AVERAGE_BACK)).order_by()
        .values("subject")
        .annotate(average=Avg("value"), count=Count("id"))
    }
    subjects = []
    raw = []
    for subject in Subject.objects.filter(child=child):
        row = averages.get(subject.id)
        raw.append(focus.level(subject.mark, row["average"] if row else None, subject.low_interest))
        subjects.append({
            "id": subject.id,
            "name": subject.name,
            "average": round(row["average"], 1) if row else None,
            "grades": row["count"] if row else 0,
            "mark": subject.mark,
            "low_interest": subject.low_interest,
            "topic": focus.topic_of(subject),
            "level": round(raw[-1], 1),
        })
    for subject, share in zip(subjects, focus.shares(raw)):
        subject["share"] = share
    timetable = [
        {"weekday": lesson.weekday, "position": lesson.position, "subject": lesson.subject_id}
        for lesson in TimetableLesson.objects.filter(child=child)
    ]
    homework = list(Homework.objects.filter(child=child, due_date__gte=today - timedelta(days=HOMEWORK_BACK)).select_related("assigned__group"))
    grades = list(Grade.objects.filter(child=child, date__gte=today - timedelta(days=GRADES_BACK)))
    return {"today": today, "subjects": subjects, "timetable": timetable, "homework": homework, "grades": grades}
