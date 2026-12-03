"""Steps, workouts and the family's week: what the health screens and the hand-in of exercise tasks need."""

from datetime import date, timedelta

from django.db import IntegrityError, transaction
from django.db.models import Q

from common.dates import family_today
from config.errors import ApiError
from tasks import services as tasks
from tasks.models import Task

from .models import DailySteps, Kind, Workout

DAYS_BACK = 7  # how old a day the phones may still send (a phone that was offline for a week)
WEEK = 7


def check_date(day: date, today: date) -> None:
    if not today - timedelta(days=DAYS_BACK) <= day <= today + timedelta(days=1):
        raise ApiError("invalid_date", "Only the last 7 days can be sent.")


def _owner(child=None, user=None) -> dict:
    return {"child": child} if child is not None else {"user": user}


def save_steps(day: date, steps: int, *, child=None, user=None) -> DailySteps:
    """The day's total from the phone's step counter. It only grows: a phone that was reset, or a
    second phone of the same child, never takes steps away."""
    owner = _owner(child, user)
    with transaction.atomic():
        row = DailySteps.objects.select_for_update().filter(date=day, **owner).first()
        if row is None:
            try:
                with transaction.atomic():
                    return DailySteps.objects.create(date=day, steps=steps, **owner)
            except IntegrityError:  # the same phone sent it twice at the same moment
                row = DailySteps.objects.select_for_update().get(date=day, **owner)
        if steps > row.steps:
            row.steps = steps
            row.save(update_fields=["steps", "updated_at"])
        return row


def record_workout(data: dict, *, device=None, user=None) -> tuple[Workout, bool, str]:
    """Save a workout once (a retry with the same client_id changes nothing).

    For a child's exercise task, a workout that reached the target hands the task in, and the
    parents review it as any other hand-in. Returns the workout, whether it is new, and why no
    task was handed in ("" = it was, or no task was named).
    """
    data = dict(data)
    task_id = data.pop("task", None)
    owner = _owner(device.child if device is not None else None, user)
    existing = Workout.objects.filter(client_id=data["client_id"], **owner).first()
    if existing is not None:
        return existing, False, ""
    with transaction.atomic():
        try:
            with transaction.atomic():
                workout = Workout.objects.create(**owner, **data)
        except IntegrityError:
            return Workout.objects.get(client_id=data["client_id"], **owner), False, ""
        problem = _hand_in(device, workout, task_id) if task_id is not None and device is not None else ""
    return workout, True, problem


def _hand_in(device, workout: Workout, task_id) -> str:
    task = Task.objects.filter(pk=task_id, child=device.child, is_active=True).first()
    if task is None or not task.exercise:
        return "not_found"
    if task.exercise != workout.kind:
        return "wrong_exercise"
    workout.task = task
    problem = ""
    if workout.achieved < task.exercise_target:
        problem = "target_not_reached"
    else:
        try:
            with transaction.atomic():
                workout.submission, _ = tasks.submit(device, task.pk, workout.date, "", counted=True)
        except ApiError as error:  # not due that day, already approved and so on
            problem = error.detail.code
    workout.save(update_fields=["task", "submission", "updated_at"])
    return problem


# --- The family's week ---------------------------------------------------------------------------


def _person(kind: str, pk, name: str, steps_goal: int, run_goal_m, days: list[date], steps: dict, workouts: list) -> dict:
    today = days[-1]
    runs = [w for w in workouts if w.kind == Kind.RUN]
    return {
        "kind": kind,
        "id": pk,
        "name": name,
        "steps_goal": steps_goal,
        "run_goal_m": run_goal_m,
        "steps_today": steps.get(today, 0),
        "week": [{"date": day, "steps": steps.get(day, 0)} for day in days],
        "run_m_today": sum(w.distance_m for w in runs if w.date == today),
        "run_m_week": sum(w.distance_m for w in runs),
        "workouts_today": [w for w in workouts if w.date == today],
    }


def family_health(family) -> dict:
    """Every member's steps today and this week, runs and today's workouts: the family's table,
    most steps first. Four queries whatever the size of the family."""
    today = family_today(family)
    days = [today - timedelta(days=i) for i in range(WEEK - 1, -1, -1)]
    children = list(family.children.order_by("created_at"))
    members = list(family.memberships.select_related("user").order_by("created_at"))
    child_ids = [c.pk for c in children]
    user_ids = [m.user_id for m in members]
    mine = Q(child_id__in=child_ids) | Q(user_id__in=user_ids)
    in_week = {"date__gte": days[0], "date__lte": today}

    steps: dict = {}
    for row in DailySteps.objects.filter(mine, **in_week):
        steps.setdefault(row.child_id or row.user_id, {})[row.date] = row.steps
    workouts: dict = {}
    for workout in Workout.objects.filter(mine, **in_week).order_by("started_at"):
        workouts.setdefault(workout.child_id or workout.user_id, []).append(workout)

    people = [
        _person("child", c.pk, c.name, c.steps_goal, c.run_goal_m, days, steps.get(c.pk, {}), workouts.get(c.pk, []))
        for c in children
    ] + [
        _person(
            "adult", m.user_id, m.user.full_name or m.user.phone, m.user.steps_goal, None,
            days, steps.get(m.user_id, {}), workouts.get(m.user_id, []),
        )
        for m in members
    ]
    people.sort(key=lambda person: -person["steps_today"])  # stable: equal steps keep their order
    return {"date": today, "people": people}
