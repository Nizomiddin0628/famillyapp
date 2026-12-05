"""The test family ("Sinov oilasi"): every part of the app on one phone, with data already in it.

Two adults sign in with fixed codes (deploy/set-test-code.sh --demo): a parent and a grandmother
(a guardian, view only); a third number is Laylo's kindergarten teacher (kinder/demo.py, 0.10.0). The two children have tasks, points, rewards, steps and workouts from
the last week (runs with their route on the map, near the centre of Tashkent), and one task each
waits for the parent's check. Everyone has a weight and height, so the calories are not "usual". The child part is opened on the
same phone through the app's "Sinov rejimi" (it connects the phone as Ali).

Ali has no daily limit on purpose: the phone that is connected as Ali is the developer's own.
Laylo has 90 minutes, so the parent's screens show both kinds.

Run: python manage.py demo_family (creates it when missing), --reset (deletes and makes it anew).
Nothing here touches any other family; the two numbers cannot belong to real people (no
operator uses 00).
"""

import math
import uuid
from datetime import datetime, time, timedelta

from django.db import transaction
from django.utils import timezone

from kinder.demo import TEACHER_PHONE

PARENT_PHONE = "+998000000001"
GUARDIAN_PHONE = "+998000000002"
NUMBERS = (PARENT_PHONE, GUARDIAN_PHONE, TEACHER_PHONE)
FAMILY_NAME = "Sinov oilasi"
NOTE = "Sinov oilasi (manage.py demo_family)"

# Steps of the last seven days, the oldest first (today last).
STEPS = {
    "parent": [7400, 9100, 6800, 10200, 8300, 7900, 5200],
    "guardian": [3900, 4400, 3100, 5200, 4800, 4100, 2600],
    "Ali": [6100, 8300, 5400, 9800, 7200, 8800, 4300],
    "Laylo": [4200, 5600, 6900, 3800, 6100, 7400, 3100],
}


# Where the made-up runs go round: a park-sized loop near the centre of Tashkent.
PARK = (41.3381, 69.2850)
LOOP_M = (260.0, 160.0)  # the loop's half-width east-west and half-height north-south, metres


def route(distance_m: int, seconds_per_km: int, turn: float = 0.0) -> list:
    """[[lat, lng, seconds], ...] round the park loop, a point every 8 m or so, until [distance_m]."""
    lat0, lng0 = PARK
    metres_per_lat = 111_320.0
    metres_per_lng = metres_per_lat * math.cos(math.radians(lat0))
    out, walked, angle, last = [], 0.0, turn, None
    while walked <= distance_m:
        x, y = LOOP_M[0] * math.cos(angle), LOOP_M[1] * math.sin(angle)
        if last is not None:
            walked += math.hypot(x - last[0], y - last[1])
        last = (x, y)
        out.append([round(lat0 + y / metres_per_lat, 5), round(lng0 + x / metres_per_lng, 5), round(walked * seconds_per_km / 1000)])
        angle += 8.0 / 210.0  # about 8 m along the loop
    return out


def find():
    """The test family, or None."""
    from families.models import Membership

    membership = (
        Membership.objects.filter(user__phone=PARENT_PHONE, role=Membership.Role.PARENT, family__name=FAMILY_NAME)
        .select_related("family")
        .first()
    )
    return membership.family if membership else None


def _user(phone: str, name: str, avatar: int):
    from accounts.models import User

    user = User.objects.filter(phone=phone).first()
    if user is None:
        user = User.objects.create_user(phone, full_name=name)
    user.full_name = name
    user.avatar = avatar
    user.save(update_fields=["full_name", "avatar", "updated_at"])
    return user


def _add_kindergarten(family):
    """A test family made before 0.10 has no kindergarten: Laylo's group is added now, so
    set-test-code.sh --demo is enough and nobody has to make the whole family anew."""
    from accounts.models import User
    from kinder import demo as kinder_demo
    from kinder.models import Enrollment

    laylo = family.children.filter(name="Laylo").first()
    parent = User.objects.filter(phone=PARENT_PHONE).first()
    if laylo is None or parent is None or Enrollment.objects.filter(child=laylo).exists():
        return
    kinder_demo.build(parent, laylo, _user)


@transaction.atomic
def build(reset: bool = False):
    """Make the test family when it is missing (or anew with reset). Returns (family, created)."""
    from billing import services as billing
    from common.dates import family_today
    from families import services as families
    from families.models import Family, Membership
    from health import calories
    from health.models import Workout
    from health.services import body_of, save_steps
    from rewards import services as rewards
    from rules.models import ScreenRule
    from tasks import services as tasks
    from tasks.models import Category, Exercise, Task, TaskSubmission

    existing = find()
    if existing is not None and not reset:
        _add_kindergarten(existing)
        return existing, False
    if existing is not None:
        Family.objects.filter(pk=existing.pk).delete()

    parent = _user(PARENT_PHONE, "Sinov Ota", 1)
    guardian = _user(GUARDIAN_PHONE, "Sinov Buvi", 3)
    for user, weight, height in ((parent, 78, 176), (guardian, 64, 160)):
        user.weight_kg, user.height_cm = weight, height
        user.save(update_fields=["weight_kg", "height_cm", "updated_at"])
    # The numbers belong to the test family only: no other families, so the app opens this one.
    for user in (parent, guardian):
        for membership in Membership.objects.filter(user=user).select_related("family"):
            if membership.role == Membership.Role.PARENT and membership.family.memberships.count() == 1:
                membership.family.delete()
            else:
                membership.delete()

    family = families.create_family(parent, FAMILY_NAME, "Asia/Tashkent")
    Membership.objects.create(family=family, user=guardian, role=Membership.Role.GUARDIAN)
    billing.grant(family, "premium", None, by=parent, note=NOTE)

    today = family_today(family)
    week = [today - timedelta(days=6 - i) for i in range(7)]
    start = week[0]
    ali = families.add_child(family, name="Ali", birth_year=today.year - 10, avatar="avatar_1")
    laylo = families.add_child(family, name="Laylo", birth_year=today.year - 7, avatar="avatar_2")
    for child, weight, height in ((ali, 32, 138), (laylo, 23, 122)):
        child.weight_kg, child.height_cm = weight, height
        child.save(update_fields=["weight_kg", "height_cm", "updated_at"])
    ScreenRule.objects.update_or_create(child=ali, defaults={"daily_limit_minutes": None})
    ScreenRule.objects.update_or_create(child=laylo, defaults={"daily_limit_minutes": 90})

    def task(child, title, category, points, repeat=Task.Repeat.DAILY, photo=False, exercise="", target=0):
        data = {
            "title": title,
            "category": category,
            "points": points,
            "repeat": repeat,
            "requires_photo": photo,
            "start_date": start,
        }
        if exercise:
            data.update(exercise=exercise, exercise_target=target)
        return tasks.create_task(child, parent, data)

    teeth_a = task(ali, "Tishlarni yuvish", Category.HYGIENE, 5)
    book = task(ali, "Kitob oʻqish (20 daqiqa)", Category.STUDY, 15)
    task(ali, "Uy vazifasini bajarish", Category.STUDY, 10, repeat=Task.Repeat.WEEKDAYS)
    task(ali, "Xonani yigʻishtirish", Category.HOME, 20, repeat=Task.Repeat.WEEKLY, photo=True)
    squats = task(ali, "Ertalabki mashq: oʻtirib-turish", Category.SPORT, 10, exercise=Exercise.SQUAT, target=15)
    teeth_l = task(laylo, "Tishlarni yuvish", Category.HYGIENE, 5)
    toys = task(laylo, "Oʻyinchoqlarni yigʻishtirish", Category.HOME, 10)
    jacks = task(laylo, "Ertalabki mashq: sakrash", Category.SPORT, 10, exercise=Exercise.JUMPING_JACK, target=20)
    tasks.create_adult_task(family, parent, parent, {"title": "Kechki sayr (30 daqiqa)", "category": Category.FAMILY, "repeat": Task.Repeat.DAILY, "start_date": start})

    yesterday = week[-2]
    now = timezone.now()

    def handed(item, day, approve):
        submission = TaskSubmission.objects.create(task=item, for_date=day, submitted_at=now - timedelta(hours=2 if day == today else 20))
        if approve:
            tasks.approve(submission, parent, "Barakalla!")
        return submission

    handed(teeth_a, yesterday, True)
    handed(book, yesterday, True)
    handed(toys, yesterday, True)
    handed(book, today, False)  # waits for the parent: "Tekshirish kutmoqda"
    handed(teeth_l, today, False)

    rewards.adjust_points(ali, 65, "Boshlangʻich ball (sinov)")
    rewards.adjust_points(laylo, 40, "Boshlangʻich ball (sinov)")
    rewards.create_reward(ali, parent, "Kino kechasi", 60)
    rewards.create_reward(ali, parent, "Velosiped", 300)
    rewards.create_reward(laylo, parent, "Yangi rang qalamlar", 80)  # each one checks the balance itself

    for day, steps in zip(week, STEPS["parent"]):
        save_steps(day, steps, user=parent)
    for day, steps in zip(week, STEPS["guardian"]):
        save_steps(day, steps, user=guardian)
    for child in (ali, laylo):
        for day, steps in zip(week, STEPS[child.name]):
            save_steps(day, steps, child=child)

    def workout(child, item, kind, day, count, seconds, method):
        started = timezone.make_aware(datetime.combine(day, time(7, 30)))
        kcal = calories.workout_kcal(kind, count, seconds, 0, body_of(child=child, on=day))
        Workout.objects.create(
            child=child, client_id=uuid.uuid4(), kind=kind, method=method, date=day,
            started_at=started, count=count, seconds=seconds, task=item, kcal=kcal,
        )

    def run(day, distance_m, seconds_per_km, at, child=None, user=None, turn=0.0, kind="run"):
        points = route(distance_m, seconds_per_km, turn)
        seconds = points[-1][2]
        kcal = calories.workout_kcal(kind, 0, seconds, distance_m, body_of(child=child, user=user, on=day))
        Workout.objects.create(
            child=child, user=user, client_id=uuid.uuid4(), kind=kind, method="gps", date=day,
            started_at=timezone.make_aware(datetime.combine(day, at)), seconds=seconds, distance_m=distance_m,
            steps=round(distance_m * 1.3), route=points, kcal=kcal,
        )

    workout(ali, squats, Exercise.SQUAT, week[-3], 15, 52, "camera")
    workout(ali, None, Exercise.PUSHUP, week[-4], 12, 40, "sensor")
    workout(laylo, jacks, Exercise.JUMPING_JACK, week[-3], 20, 35, "sensor")
    run(week[-1], 1800, 362, time(16, 20), child=ali)
    run(week[-4], 2500, 371, time(17, 5), child=ali, turn=1.2)
    run(week[-3], 900, 455, time(16, 40), child=laylo, turn=2.4)
    run(week[-2], 3100, 361, time(7, 10), user=parent, turn=0.6)
    # Walks (0.9.1): Laylo with the grandmother in the park today, the grandmother on her own yesterday.
    run(week[-1], 1200, 780, time(17, 30), child=laylo, turn=3.6, kind="walk")
    run(week[-2], 2000, 720, time(8, 0), user=guardian, turn=4.8, kind="walk")
    workout(laylo, None, Exercise.JUMP_ROPE, week[-1], 40, 45, "camera")
    workout(ali, None, Exercise.LUNGE, week[-2], 12, 50, "camera")
    # Bog'cha va maktab: Laylo's group, its teacher and classmates.
    from kinder import demo as kinder_demo

    kinder_demo.build(parent, laylo, _user)
    return family, True
