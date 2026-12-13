"""Doses of the day, marking a dose taken, and the reminders that reach the parents.

The child's phone reminds the child itself (it works without internet); the server reminds the
parents: a dose not taken half an hour after its time, and a visit or a vaccine a day and an hour
before. `remind()` runs every few minutes (manage.py care_remind, with family-watch).
"""
from datetime import date, datetime, time, timedelta

from django.db import transaction
from django.utils import timezone
from rest_framework import status

from common.dates import day_bounds, family_today, family_zone
from config.errors import ApiError
from push import services as push

from .models import Appointment, DoseLog, Medicine

LATE_AFTER = timedelta(minutes=30)
DAY_NOTICE = timedelta(hours=24)
HOUR_NOTICE = timedelta(hours=1)
DAYS_BACK = 2  # a dose may be marked taken up to two days late (a phone that was offline)
HISTORY_DAYS = 14


def changed(child_id) -> None:
    push.sync_child(child_id, "care")


def moment(family, day: date, at: str) -> datetime:
    hour, minute = (int(part) for part in at.split(":"))
    return datetime.combine(day, time(hour, minute), tzinfo=family_zone(family))


def active(child, day: date):
    """Medicines taken on this day that a parent has not stopped."""
    return [m for m in Medicine.objects.filter(child=child, stopped_at__isnull=True, start_date__lte=day) if m.on(day)]


def doses(child, day: date, now: datetime | None = None, medicines=None) -> list[dict]:
    """Each dose of the day, in time order, and where it stands: taken, waiting (its time has not
    come), late (today, time passed) or missed (an earlier day)."""
    now = now or timezone.now()
    family = child.family
    today = family_today(family, now)
    medicines = medicines if medicines is not None else active(child, day)
    logs = {
        (log.medicine_id, log.time): log
        for log in DoseLog.objects.filter(child=child, date=day, medicine__in=medicines)
    }
    out = []
    for medicine in medicines:
        for at in medicine.times:
            log = logs.get((medicine.id, at))
            if log is not None and log.taken_at is not None:
                state = "taken"
            elif day < today:
                state = "missed"
            elif day > today or moment(family, day, at) > now:
                state = "waiting"
            else:
                state = "late"
            out.append({
                "medicine": medicine.id,
                "name": medicine.name,
                "dose": medicine.dose,
                "date": day,
                "time": at,
                "state": state,
                "taken_at": log.taken_at if log else None,
                "by": log.by if log else "",
            })
    out.sort(key=lambda d: (d["time"], d["name"].lower()))
    return out


def history(child, now: datetime | None = None) -> list[dict]:
    """The doses of the last two weeks before today, newest first."""
    now = now or timezone.now()
    today = family_today(child.family, now)
    start = today - timedelta(days=HISTORY_DAYS)
    medicines = list(Medicine.objects.filter(child=child, start_date__lt=today))
    out = []
    day = today - timedelta(days=1)
    while day >= start:
        # A stopped medicine still shows the days before it was stopped.
        those = [
            m for m in medicines
            if m.on(day) and (m.stopped_at is None or family_today(child.family, m.stopped_at) > day)
        ]
        if those:
            out.extend(reversed(doses(child, day, now, those)))
        day -= timedelta(days=1)
    return out


def mark(child, medicine: Medicine, day: date, at: str, by: str, when: datetime | None = None) -> DoseLog:
    """This dose was taken (on the phone, or given by an adult). Marking twice keeps the first."""
    now = timezone.now()
    today = family_today(child.family, now)
    if medicine.child_id != child.id:
        raise ApiError("not_found", "No such medicine.", status.HTTP_404_NOT_FOUND)
    if at not in medicine.times or not medicine.on(day):
        raise ApiError("no_such_dose", "The medicine is not taken at that time on that day.", status.HTTP_400_BAD_REQUEST)
    if day > today or day < today - timedelta(days=DAYS_BACK):
        raise ApiError("too_late", "Only today's and the last two days' doses can be marked.", status.HTTP_400_BAD_REQUEST)
    taken = min(when or now, now)
    with transaction.atomic():
        log, _ = DoseLog.objects.select_for_update().get_or_create(
            medicine=medicine, date=day, time=at, defaults={"child": child}
        )
        if log.taken_at is None:
            log.taken_at = taken
            log.by = by
            log.save(update_fields=["taken_at", "by", "updated_at"])
    if by == DoseLog.By.PARENT:
        changed(child.id)
    return log


def upcoming(child, now: datetime | None = None, days: int = 60):
    now = now or timezone.now()
    # A visit earlier today that is not marked done yet still shows (the parent may mark it).
    start, _ = day_bounds(child.family, family_today(child.family, now))
    return Appointment.objects.filter(child=child, done_at__isnull=True, at__gte=start, at__lt=now + timedelta(days=days))


def snapshot(child, now: datetime | None = None) -> dict:
    """What the child's phone needs to remind the child: medicines from today on, today's and
    yesterday's taken doses, and the visits of the next 60 days."""
    now = now or timezone.now()
    today = family_today(child.family, now)
    medicines = [
        m for m in Medicine.objects.filter(child=child, stopped_at__isnull=True)
        if m.end_date is None or m.end_date >= today
    ]
    taken = DoseLog.objects.filter(child=child, date__gte=today - timedelta(days=1), taken_at__isnull=False)
    return {
        "server_time": now,
        "today": today,
        "medicines": medicines,
        "taken": [{"medicine": log.medicine_id, "date": log.date, "time": log.time} for log in taken],
        "appointments": list(upcoming(child, now)),
    }


# --- Reminders to the parents ---------------------------------------------------------------


def remind(now: datetime | None = None) -> int:
    """Tell the parents about doses not taken and visits coming up. Returns how many were sent."""
    now = now or timezone.now()
    sent = 0
    since = now - timedelta(hours=6)  # a dose more than 6 hours late is not worth a push any more
    for medicine in Medicine.objects.filter(stopped_at__isnull=True).select_related("child__family"):
        child = medicine.child
        family = child.family
        today = family_today(family, now)
        for day in {family_today(family, since), today}:
            if not medicine.on(day):
                continue
            for at in medicine.times:
                due = moment(family, day, at)
                if not (since <= due <= now - LATE_AFTER):
                    continue
                with transaction.atomic():
                    log, _ = DoseLog.objects.select_for_update().get_or_create(
                        medicine=medicine, date=day, time=at, defaults={"child": child}
                    )
                    if log.taken_at is not None or log.late_notified_at is not None:
                        continue
                    log.late_notified_at = now
                    log.save(update_fields=["late_notified_at", "updated_at"])
                    push.notify_parents(
                        family.id, "dose_late",
                        {"child": child.name, "medicine": medicine.name, "time": at},
                        data={"child": str(child.id)},
                    )
                    sent += 1
    soon = Appointment.objects.filter(done_at__isnull=True, at__gt=now, at__lte=now + DAY_NOTICE).select_related("child__family")
    for visit in soon:
        family = visit.child.family
        local = visit.at.astimezone(family_zone(family))
        params = {"child": visit.child.name, "title": visit.title, "time": local.strftime("%H:%M"),
                  "day": local.strftime("%d.%m")}
        if visit.at - now <= HOUR_NOTICE:
            if visit.hour_notice_at is None:
                Appointment.objects.filter(pk=visit.pk).update(hour_notice_at=now, day_notice_at=visit.day_notice_at or now)
                push.notify_parents(family.id, "visit_hour", params, data={"child": str(visit.child_id)})
                sent += 1
        elif visit.day_notice_at is None and visit.at - visit.created_at > timedelta(hours=3):
            # Not for a visit added only an hour or two ago: the parent has it in mind.
            Appointment.objects.filter(pk=visit.pk).update(day_notice_at=now)
            push.notify_parents(family.id, "visit_day", params, data={"child": str(visit.child_id)})
            sent += 1
    return sent
