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
from push import services as push
from rewards import services as points
from rewards.models import PointEntry
from rules import services as rules

from . import photos
from .models import Category, Task, TaskSubmission, TaskTemplate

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
    return tasks_on(Task.objects.filter(child=child), day)


def tasks_on(queryset, day: date) -> list[tuple[Task, TaskSubmission | None]]:
    tasks = [
        t
        for t in queryset.filter(is_active=True, start_date__lte=day).order_by("due_time", "created_at")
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


# --- Adults' own tasks (self-reported, no points) -------------------------------------------


@transaction.atomic
def create_adult_task(family, assignee, user, data: dict) -> Task:
    family = type(family).objects.select_for_update().get(pk=family.pk)
    if Task.objects.filter(assignee=assignee, family=family, is_active=True).count() >= settings.MAX_ACTIVE_TASKS_PER_CHILD:
        raise ApiError("too_many_tasks", "Archive some tasks first.", status.HTTP_409_CONFLICT)
    template: TaskTemplate | None = data.get("template")
    fields = {"bonus_minutes": 0, "points": 0}
    if template is not None:
        lang = getattr(user, "language", "uz")
        fields.update(title=getattr(template, f"title_{lang}", "") or template.title_uz, category=template.category)
    fields.update({k: v for k, v in data.items() if k not in {"template", "child", "assignee"}})
    fields["requires_photo"] = False  # adults mark their own tasks done
    fields["exercise"], fields["exercise_target"] = "", 0  # an adult's own exercise is a plain task
    if not fields.get("title"):
        raise ApiError("title_required", "Give a title or choose a template.")
    fields.setdefault("start_date", family_today(family))
    _check_dates(fields["start_date"], fields.get("end_date"))
    return Task.objects.create(family=family, assignee=assignee, template=template, created_by=user, **fields)


@transaction.atomic
def mark_done(task: Task, user, for_date: date) -> TaskSubmission:
    # Lock the task, so a double tap makes one mark instead of failing on the second insert.
    task = Task.objects.select_for_update().select_related("family").get(pk=task.pk)
    today = family_today(task.family)
    if not today - timedelta(days=6) <= for_date <= today:
        raise ApiError("invalid_date", "Only this week's days can be marked.")
    existing = TaskSubmission.objects.select_for_update().filter(task=task, for_date=for_date).first()
    if existing is not None:
        return existing
    if not falls_on(task, for_date) or _once_done_before(task, for_date):
        raise ApiError("task_not_due", "This task is not due on that day.")
    now = timezone.now()
    return TaskSubmission.objects.create(
        task=task,
        for_date=for_date,
        submitted_at=now,
        status=TaskSubmission.Status.APPROVED,
        reviewed_by=user,
        reviewed_at=now,
    )


def unmark_done(task: Task, for_date: date) -> None:
    TaskSubmission.objects.filter(task=task, for_date=for_date).delete()


def week_start(day: date) -> date:
    return day - timedelta(days=day.weekday())  # Monday


def week_summary(tasks: list[Task], monday: date) -> tuple[int, int]:
    """How many task-days fall in the week and how many of them were done."""
    days = [monday + timedelta(days=i) for i in range(7)]
    ids = [t.pk for t in tasks]
    done_in_week = set(
        TaskSubmission.objects.filter(
            task_id__in=ids, for_date__range=(days[0], days[-1]), status=TaskSubmission.Status.APPROVED
        ).values_list("task_id", "for_date")
    )
    done_before = set(
        TaskSubmission.objects.filter(task_id__in=ids, for_date__lt=monday, status__in=OPEN_STATUSES).values_list(
            "task_id", flat=True
        )
    )
    due = done = 0
    for task in tasks:
        if task.repeat == Task.Repeat.ONCE:
            if task.pk in done_before or not any(falls_on(task, d) for d in days):
                continue
            due += 1
            done += int(any((task.pk, d) in done_in_week for d in days))
            continue
        for d in days:
            if falls_on(task, d):
                due += 1
                done += int((task.pk, d) in done_in_week)
    return due, done


def family_week(family, monday: date) -> dict:
    """The weekly goal of every adult and every child of a family (the week starting on monday)."""
    from django.db.models import Sum

    from families.models import Membership

    tasks = list(Task.objects.filter(family=family, is_active=True))
    adults = []
    for member in Membership.objects.filter(family=family).select_related("user").order_by("created_at"):
        due, done = week_summary([t for t in tasks if t.assignee_id == member.user_id], monday)
        adults.append({"user_id": member.user_id, "full_name": member.user.full_name, "due": due, "done": done})
    children = []
    for child in family.children.all():
        due, done = week_summary([t for t in tasks if t.child_id == child.pk], monday)
        earned = TaskSubmission.objects.filter(
            task__child=child,
            status=TaskSubmission.Status.APPROVED,
            for_date__range=(monday, monday + timedelta(days=6)),
        ).aggregate(total=Sum("points_awarded"))["total"]
        children.append(
            {"child_id": child.pk, "name": child.name, "due": due, "done": done, "points_earned": earned or 0, "child": child}
        )
    return {"week_start": monday, "adults": adults, "children": children}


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
    if fields.get("exercise"):
        fields.setdefault("category", Category.SPORT)
    _check_exercise(fields)
    if not fields.get("title"):
        raise ApiError("title_required", "Give a title or choose a template.")
    fields.setdefault("start_date", family_today(child.family))
    _check_dates(fields["start_date"], fields.get("end_date"))
    task = Task.objects.create(family=child.family, child=child, template=template, created_by=user, **fields)
    push.sync_child(child.pk, "tasks")
    return task


def _check_exercise(fields: dict) -> None:
    """An exercise task needs a target, and the phone's count is its proof: no photo."""
    if not fields.get("exercise"):
        fields["exercise_target"] = 0
        return
    if fields.get("exercise_target", 0) < 1:
        raise ApiError("target_required", "Say how many times (or seconds) the exercise is done.")
    fields["requires_photo"] = False


def update_task(task: Task, data: dict) -> Task:
    for name, value in data.items():
        setattr(task, name, value)
    if task.child_id:
        fields = {"exercise": task.exercise, "exercise_target": task.exercise_target, "requires_photo": task.requires_photo}
        _check_exercise(fields)
        task.exercise_target, task.requires_photo = fields["exercise_target"], fields["requires_photo"]
    _check_dates(task.start_date, task.end_date)
    task.save()
    if task.child_id:
        push.sync_child(task.child_id, "tasks")
    return task


def archive_task(task: Task) -> None:
    """Tasks are archived, not deleted, so the history of hand-ins and points stays."""
    if task.is_active:
        task.is_active = False
        task.save(update_fields=["is_active", "updated_at"])
        if task.child_id:
            push.sync_child(task.child_id, "tasks")


# --- Child: handing a task in ---------------------------------------------------------------


@transaction.atomic
def submit(device, task_id, for_date: date, photo_key: str, counted: bool = False) -> tuple[TaskSubmission, bool]:
    """Hand in a task for a day. Returns the submission and whether it was newly created.

    Sending the same hand-in again (the phone retries after a lost answer) changes nothing.
    A rejected task may be handed in again; a pending one may get a new photo.
    An exercise task is handed in only by a workout that reached its target ([counted], from
    health.services.record_workout), never by the plain "done" request.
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
    if task.exercise and not counted:
        raise ApiError("workout_required", "An exercise task is handed in by counting it (POST device/workouts/).")
    if task.requires_photo and not photo_key:
        raise ApiError("photo_required", "This task needs a photo.")
    if photo_key and not photos.belongs_to(photo_key, child.pk):
        raise ApiError("invalid_photo", "Upload the photo first (POST /device/photos/).")

    now = timezone.now()
    if existing is None:
        submission = TaskSubmission.objects.create(task=task, for_date=for_date, photo_key=photo_key, submitted_at=now)
        _tell_parents(child, task, submission)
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
    _tell_parents(child, task, existing)
    return existing, False


def _tell_parents(child: Child, task: Task, submission: TaskSubmission) -> None:
    push.notify_parents(
        child.family_id,
        "submission_new",
        {"child": child.name, "task": task.title},
        data={"submission": str(submission.pk), "child": str(child.pk)},
    )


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
    push.sync_child(child.pk, "tasks", "rules", "rewards")
    return submission


@transaction.atomic
def reject(submission: TaskSubmission, user, note: str = "") -> TaskSubmission:
    submission = TaskSubmission.objects.select_for_update().select_related("task").get(pk=submission.pk)
    if submission.status == TaskSubmission.Status.REJECTED:
        return submission
    if submission.status == TaskSubmission.Status.APPROVED:
        raise ApiError("already_approved", "An approved task cannot be rejected.", status.HTTP_409_CONFLICT)
    submission.status = TaskSubmission.Status.REJECTED
    submission.reviewed_by = user
    submission.reviewed_at = timezone.now()
    submission.review_note = note
    submission.save()
    push.sync_child(submission.task.child_id, "tasks")
    return submission
