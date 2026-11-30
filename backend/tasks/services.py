"""Tasks: which ones fall on a day, handing them in, and the parent's decision.

An approved task gives the child its points and, when the screen-time rule allows it, bonus
minutes for the day of approval (never more than the rule's daily bonus cap).
"""
from datetime import date, timedelta

from django.conf import settings
from django.db import transaction
from django.utils import timezone
from rest_framework import status

from common.dates import family_today
from config.errors import ApiError
from families.models import Child
from rewards import services as points
from rewards.models import PointEntry
from rules import services as rules

from . import photos
from .models import Task, TaskSubmission, TaskTemplate

OPEN_STATUSES = [TaskSubmission.Status.PENDING, TaskSubmission.Status.APPROVED]


# --- Schedule ------------------------------------------------------------------------------


def falls_on(task: Task, day: date) -> bool:
    """Whether the task is due on this day by its dates and repeat rule (a one-time task is due
    every day from its start until it is handed in, so a missed day does not lose it)."""
    if not task.is_active or day < task.start_date or (task.end_date and day > task.end_date):
        return False
    if task.repeat == Task.Repeat.WEEKDAYS:
        return day.weekday() < 5
    if task.repeat == Task.Repeat.WEEKLY:
        return day.weekday() == task.start_date.weekday()
    return True  # daily and once


def day_list(child: Child, day: date) -> list[tuple[Task, TaskSubmission | None]]:
    """The child's tasks on a day, each with that day's hand-in (or None)."""
    tasks = [
        t
        for t in Task.objects.filter(child=child, is_active=True, start_date__lte=day).order_by("due_time", "created_at")
        if falls_on(t, day)
    ]
    if not tasks:
        return []
    ids = [t.pk for t in tasks]
    on_day = {s.task_id: s for s in TaskSubmission.objects.filter(task_id__in=ids, for_date=day)}
    once_ids = [t.pk for t in tasks if t.repeat == Task.Repeat.ONCE]
    done_before = set(
        TaskSubmission.objects.filter(task_id__in=once_ids, for_date__lt=day, status__in=OPEN_STATUSES).values_list(
            "task_id", flat=True
        )
    )
    return [(t, on_day.get(t.pk)) for t in tasks if t.pk not in done_before]


# --- Parent: creating and changing tasks ----------------------------------------------------


def _check_dates(start: date, end: date | None) -> None:
    if end is not None and end < start:
        raise ApiError("invalid_dates", "end_date is before start_date.")


@transaction.atomic
def create_task(child: Child, user, data: dict) -> Task:
    child = points.lock_child(child.pk)  # one task count check at a time per child
    if Task.objects.filter(child=child, is_active=True).count() >= settings.MAX_ACTIVE_TASKS_PER_CHILD:
        raise ApiError("too_many_tasks", "Archive some tasks first.", status.HTTP_409_CONFLICT)
    template: TaskTemplate | None = data.get("template")
    fields = {}
    if template is not None:
        lang = getattr(user, "language", "uz")
        fields = {
            "title": getattr(template, f"title_{lang}", "") or template.title_uz,
            "category": template.category,
            "points": template.points,
            "bonus_minutes": template.bonus_minutes,
            "requires_photo": template.requires_photo,
        }
    else:
        fields["bonus_minutes"] = rules.rule_for(child).bonus_per_task_minutes
    fields.update({k: v for k, v in data.items() if k not in {"template", "child"}})
    if not fields.get("title"):
        raise ApiError("title_required", "Give a title or choose a template.")
    fields.setdefault("start_date", family_today(child.family))
    _check_dates(fields["start_date"], fields.get("end_date"))
    return Task.objects.create(family=child.family, child=child, template=template, created_by=user, **fields)


def update_task(task: Task, data: dict) -> Task:
    for name, value in data.items():
        setattr(task, name, value)
    _check_dates(task.start_date, task.end_date)
    task.save()
    return task


def archive_task(task: Task) -> None:
    """Tasks are archived, not deleted, so the history of hand-ins and points stays."""
    if task.is_active:
        task.is_active = False
        task.save(update_fields=["is_active", "updated_at"])


# --- Child: handing a task in ---------------------------------------------------------------


@transaction.atomic
def submit(device, task_id, for_date: date, photo_key: str) -> tuple[TaskSubmission, bool]:
    """Hand in a task for a day. Returns the submission and whether it was newly created.

    Sending the same hand-in again (the phone retries after a lost answer) changes nothing.
    A rejected task may be handed in again; a pending one may get a new photo.
    """
    child = device.child
    task = Task.objects.select_for_update().filter(pk=task_id, child=child).first()
    if task is None:
        raise ApiError("not_found", "No such task.", status.HTTP_404_NOT_FOUND)
    today = family_today(child.family)
    if not today - timedelta(days=settings.TASK_SUBMIT_DAYS_BACK) <= for_date <= today:
        raise ApiError("invalid_date", "Only today's (or yesterday's) task can be handed in.")
    existing = TaskSubmission.objects.select_for_update().filter(task=task, for_date=for_date).first()
    if existing is None and (not falls_on(task, for_date) or _once_done_before(task, for_date)):
        raise ApiError("task_not_due", "This task is not due on that day.")
    if task.requires_photo and not photo_key:
        raise ApiError("photo_required", "This task needs a photo.")
    if photo_key and not photos.belongs_to(photo_key, child.pk):
        raise ApiError("invalid_photo", "Upload the photo first (POST /device/photos/).")

    now = timezone.now()
    if existing is None:
        submission = TaskSubmission.objects.create(task=task, for_date=for_date, photo_key=photo_key, submitted_at=now)
        return submission, True
    if existing.status == TaskSubmission.Status.APPROVED:
        if existing.photo_key == photo_key:
            return existing, False
        raise ApiError("already_approved", "This task is already approved.", status.HTTP_409_CONFLICT)
    if existing.status == TaskSubmission.Status.PENDING and existing.photo_key == photo_key:
        return existing, False
    if existing.photo_key and existing.photo_key != photo_key:
        old_key = existing.photo_key
        transaction.on_commit(lambda: photos.delete(old_key))
    existing.photo_key = photo_key
    existing.status = TaskSubmission.Status.PENDING
    existing.submitted_at = now
    existing.reviewed_by = None
    existing.reviewed_at = None
    existing.review_note = ""
    existing.save()
    return existing, False


def _once_done_before(task: Task, day: date) -> bool:
    return (
        task.repeat == Task.Repeat.ONCE
        and TaskSubmission.objects.filter(task=task, for_date__lt=day, status__in=OPEN_STATUSES).exists()
    )


# --- Parent: the decision -------------------------------------------------------------------


@transaction.atomic
def approve(submission: TaskSubmission, user, note: str = "") -> TaskSubmission:
    child = points.lock_child(submission.task.child_id)
    submission = TaskSubmission.objects.select_for_update().select_related("task").get(pk=submission.pk)
    if submission.status == TaskSubmission.Status.APPROVED:
        return submission
    task = submission.task
    rule = rules.rule_for(child)
    today = family_today(child.family)
    bonus = 0
    if rule.task_bonus_enabled:
        room = max(0, rule.bonus_daily_cap_minutes - rules.bonus_minutes_on(child, today))
        bonus = min(task.bonus_minutes, room)

    submission.status = TaskSubmission.Status.APPROVED
    submission.reviewed_by = user
    submission.reviewed_at = timezone.now()
    submission.review_note = note
    submission.points_awarded = task.points
    submission.bonus_minutes_awarded = bonus
    submission.bonus_date = today if bonus else None
    submission.save()
    if task.points:
        points.change_points(child, task.points, PointEntry.Reason.TASK, submission=submission, note=task.title[:120])
    return submission


@transaction.atomic
def reject(submission: TaskSubmission, user, note: str = "") -> TaskSubmission:
    submission = TaskSubmission.objects.select_for_update().get(pk=submission.pk)
    if submission.status == TaskSubmission.Status.REJECTED:
        return submission
    if submission.status == TaskSubmission.Status.APPROVED:
        raise ApiError("already_approved", "An approved task cannot be rejected.", status.HTTP_409_CONFLICT)
    submission.status = TaskSubmission.Status.REJECTED
    submission.reviewed_by = user
    submission.reviewed_at = timezone.now()
    submission.review_note = note
    submission.save()
    return submission
