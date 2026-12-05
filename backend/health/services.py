"""Steps, workouts and the family's week: what the health screens and the hand-in of exercise tasks need."""

from datetime import date, datetime, timedelta
from zoneinfo import ZoneInfo

from django.db import IntegrityError, transaction
from django.db.models import Q

from common.dates import family_today
from config.errors import ApiError
from tasks import services as tasks
from tasks.models import Task

from . import calories
from .models import MOVES, DailySteps, Kind, Workout

DAYS_BACK = 7  # how old a day the phones may still send (a phone that was offline for a week)
WEEK = 7
MAX_DAYS = 366  # the history screen's longest view: a year
ROUTE_DIGITS = 5  # about a metre: what a phone's GPS can tell anyway


def check_date(day: date, today: date) -> None:
    if not today - timedelta(days=DAYS_BACK) <= day <= today + timedelta(days=1):
        raise ApiError("invalid_date", "Only the last 7 days can be sent.")


def _owner(child=None, user=None) -> dict:
    return {"child": child} if child is not None else {"user": user}


def adult_today(user) -> date:
    """An adult's day: in the time zone of their (first) family; Tashkent without one."""
    membership = user.memberships.select_related("family").order_by("created_at").first()
    if membership is not None:
        return family_today(membership.family)
    return datetime.now(ZoneInfo("Asia/Tashkent")).date()


def body_of(*, child=None, user=None, on: date | None = None) -> calories.Body:
    """The weight and height the estimates use: typed in, else the usual for the age."""
    if child is not None:
        year = (on or date.today()).year
        age = year - child.birth_year if child.birth_year else 8
        return calories.body(child.weight_kg, child.height_cm, age)
    return calories.body(user.weight_kg, user.height_cm, None)


def clean_route(points: list) -> list:
    """[[lat, lng, seconds], ...] rounded to about a metre, seconds whole and never going back."""
    out = []
    last = 0
    for lat, lng, seconds in points:
        if not (-90 <= lat <= 90 and -180 <= lng <= 180):
            raise ApiError("invalid_route", "A route point is outside the map.")
        last = max(last, int(seconds))
        out.append([round(lat, ROUTE_DIGITS), round(lng, ROUTE_DIGITS), last])
    return out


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
    child = device.child if device is not None else None
    owner = _owner(child, user)
    if data.get("route"):
        if data["kind"] not in MOVES:
            raise ApiError("invalid_route", "Only a walk or a run has a route.")
        data["route"] = clean_route(data["route"])
    person = body_of(child=child, user=user, on=data["date"])
    data["kcal"] = calories.workout_kcal(data["kind"], data.get("count", 0), data.get("seconds", 0), data.get("distance_m", 0), person)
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


# --- Days: steps, walking, runs and calories -------------------------------------------------------


def summary(day: date, steps: int, workouts: list, person: calories.Body) -> dict:
    """One day of one person: steps, metres walked and run, and the calories of the walking, the
    runs and the exercises.

    Walked: the steps less the runs' steps, by the stride; or the day's GPS walks if those came to
    more (a phone without a step counter, or left at home). The steps of a GPS walk are in the
    day's steps already, so the two are never added: the walking's calories come from the larger.
    """
    runs = [w for w in workouts if w.kind == Kind.RUN]
    walks = [w for w in workouts if w.kind == Kind.WALK]
    walk_gps = sum(w.distance_m for w in walks)
    walked = max(calories.walk_m(steps, sum(w.steps for w in runs), person), walk_gps)
    return {
        "date": day,
        "steps": steps,
        "walk_m": walked,
        "walk_gps_m": walk_gps,
        "run_m": sum(w.distance_m for w in runs),
        "kcal": calories.walk_kcal(walked, person) + sum(w.kcal for w in workouts if w.kind != Kind.WALK),
        "runs": len(runs),
        "walks": len(walks),
        "exercises": len(workouts) - len(runs) - len(walks),
    }


def _body_fields(person: calories.Body) -> dict:
    return {"weight_kg": person.weight_kg, "height_cm": person.height_cm, "body_known": person.known}


def days(count: int, today: date, *, child=None, user=None) -> dict:
    """The last [count] days of one person, oldest first; the last one is today. Two queries."""
    count = max(1, min(count, MAX_DAYS))
    start = today - timedelta(days=count - 1)
    owner = _owner(child, user)
    span = {"date__gte": start, "date__lte": today}
    steps = dict(DailySteps.objects.filter(**owner, **span).values_list("date", "steps"))
    by_day: dict = {}
    for workout in Workout.objects.filter(**owner, **span).defer("route"):
        by_day.setdefault(workout.date, []).append(workout)
    person = body_of(child=child, user=user, on=today)
    every = [start + timedelta(days=i) for i in range(count)]
    return {**_body_fields(person), "days": [summary(day, steps.get(day, 0), by_day.get(day, []), person) for day in every]}


def day(on: date, *, child=None, user=None) -> dict:
    """One day of one person with its runs' routes and every exercise, in the order done."""
    owner = _owner(child, user)
    row = DailySteps.objects.filter(date=on, **owner).first()
    workouts = list(Workout.objects.filter(date=on, **owner).order_by("started_at"))
    person = body_of(child=child, user=user, on=on)
    return {**summary(on, row.steps if row else 0, workouts, person), **_body_fields(person), "workouts": workouts}


# --- The family's week ---------------------------------------------------------------------------


def _person(kind: str, pk, name: str, steps_goal: int, run_goal_m, days: list[date], steps: dict, workouts: list, person: calories.Body) -> dict:
    today = days[-1]
    runs = [w for w in workouts if w.kind == Kind.RUN]
    week = [summary(day, steps.get(day, 0), [w for w in workouts if w.date == day], person) for day in days]
    return {
        "kind": kind,
        "id": pk,
        "name": name,
        "steps_goal": steps_goal,
        "run_goal_m": run_goal_m,
        "steps_today": steps.get(today, 0),
        "week": week,
        "run_m_today": sum(w.distance_m for w in runs if w.date == today),
        "run_m_week": sum(w.distance_m for w in runs),
        "walk_m_today": week[-1]["walk_m"],
        "walk_gps_m_today": week[-1]["walk_gps_m"],
        "kcal_today": week[-1]["kcal"],
        "kcal_week": sum(d["kcal"] for d in week),
        **_body_fields(person),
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
    for workout in Workout.objects.filter(mine, **in_week).defer("route").order_by("started_at"):
        workouts.setdefault(workout.child_id or workout.user_id, []).append(workout)

    people = [
        _person(
            "child", c.pk, c.name, c.steps_goal, c.run_goal_m, days, steps.get(c.pk, {}), workouts.get(c.pk, []),
            body_of(child=c, on=today),
        )
        for c in children
    ] + [
        _person(
            "adult", m.user_id, m.user.full_name or m.user.phone, m.user.steps_goal, None,
            days, steps.get(m.user_id, {}), workouts.get(m.user_id, []), body_of(user=m.user),
        )
        for m in members
    ]
    people.sort(key=lambda person: -person["steps_today"])  # stable: equal steps keep their order
    return {"date": today, "people": people}
