"""The test family ("Sinov oilasi"): every part of the app on one phone, with data already in it.

Two adults sign in with fixed codes (deploy/set-test-code.sh --demo): a parent and a grandmother
(a guardian, view only). The two children have tasks, points, rewards, steps and workouts from
the last week, and one task each waits for the parent's check. The child part is opened on the
same phone through the app's "Sinov rejimi" (it connects the phone as Ali).

Ali has no daily limit on purpose: the phone that is connected as Ali is the developer's own.
Laylo has 90 minutes, so the parent's screens show both kinds.

Run: python manage.py demo_family (creates it when missing), --reset (deletes and makes it anew).
Nothing here touches any other family; the two numbers cannot belong to real people (no
operator uses 00).
"""

import uuid
from datetime import datetime, time, timedelta

from django.db import transaction
from django.utils import timezone

PARENT_PHONE = "+998000000001"
GUARDIAN_PHONE = "+998000000002"
NUMBERS = (PARENT_PHONE, GUARDIAN_PHONE)
FAMILY_NAME = "Sinov oilasi"
NOTE = "Sinov oilasi (manage.py demo_family)"

# Steps of the last seven days, the oldest first (today last).
STEPS = {
    "parent": [7400, 9100, 6800, 10200, 8300, 7900, 5200],
    "guardian": [3900, 4400, 3100, 5200, 4800, 4100, 2600],
    "Ali": [6100, 8300, 5400, 9800, 7200, 8800, 4300],
    "Laylo": [4200, 5600, 6900, 3800, 6100, 7400, 3100],
}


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


@transaction.atomic
def build(reset: bool = False):
    """Make the test family when it is missing (or anew with reset). Returns (family, created)."""
    from billing import services as billing
    from common.dates import family_today
    from families import services as families
    from families.models import Family, Membership
    from health.models import Workout
    from health.services import save_steps
    from rewards import services as rewards
    from rules.models import ScreenRule
    from tasks import services as tasks
    from tasks.models import Category, Exercise, Task, TaskSubmission

    existing = find()
    if existing is not None and not reset:
        return existing, False
    if existing is not None:
        Family.objects.filter(pk=existing.pk).delete()

    parent = _user(PARENT_PHONE, "Sinov Ota", 1)
    guardian = _user(GUARDIAN_PHONE, "Sinov Buvi", 3)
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
        Workout.objects.create(
            child=child, client_id=uuid.uuid4(), kind=kind, method=method, date=day,
            started_at=started, count=count, seconds=seconds, task=item,
        )

    workout(ali, squats, Exercise.SQUAT, week[-3], 15, 52, "camera")
    workout(ali, None, Exercise.PUSHUP, week[-4], 12, 40, "sensor")
    workout(laylo, jacks, Exercise.JUMPING_JACK, week[-3], 20, 35, "sensor")
    return family, True
