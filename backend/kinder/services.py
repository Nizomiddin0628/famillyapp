"""Bog'cha va maktab: who may see what, joining, notes, the teacher's day, SMS to teachers."""
import logging
import secrets
import zoneinfo
from datetime import date, timedelta

from django.conf import settings
from django.db import IntegrityError, transaction
from django.db.models import Q
from django.utils import timezone
from rest_framework import status
from rest_framework.exceptions import NotFound, PermissionDenied

from accounts.services import sms_allowed
from accounts.sms import get_sms_backend
from config.errors import ApiError
from families.access import get_child
from families.models import Membership
from push import services as push

from . import texts
from .models import (
    Announcement,
    AnnouncementAnswer,
    Attendance,
    Enrollment,
    Group,
    GroupHomework,
    Menu,
    Note,
    Reply,
    StandingNote,
    Teacher,
)

log = logging.getLogger("kinder")
ZONE = zoneinfo.ZoneInfo("Asia/Tashkent")
CODE_LETTERS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"  # no O/0 or I/1 to mix up
UNSEEN_SMS_MINUTES = 15
THREAD_DAYS = 7


def today() -> date:
    return timezone.now().astimezone(ZONE).date()


def clock(moment) -> str:
    return moment.astimezone(ZONE).strftime("%H:%M") if moment else ""


# --- Who may see what -------------------------------------------------------------------------------


def teacher_group(user, group_id) -> Group:
    group = Group.objects.filter(pk=group_id, teachers__user=user, is_active=True).first()
    if group is None:
        raise NotFound()
    return group


def access(user, enrollment_id, *, write=False) -> tuple[Enrollment, str]:
    """The enrollment and who is asking: "parent" (an adult of the child's family; writing needs a
    parent, not a grandparent) or "teacher" (a teacher of its group). Anyone else: 404."""
    enrollment = Enrollment.objects.select_related("child__family", "group").filter(pk=enrollment_id).first()
    if enrollment is None or enrollment.status == Enrollment.Status.ENDED:
        raise NotFound()
    membership = Membership.objects.filter(user=user, family_id=enrollment.child.family_id).first()
    if membership is not None:
        if write and membership.role != Membership.Role.PARENT:
            raise PermissionDenied("Only a parent can write.")
        return enrollment, "parent"
    if enrollment.group_id and Teacher.objects.filter(group_id=enrollment.group_id, user=user).exists():
        if enrollment.status != Enrollment.Status.ACTIVE and write:
            raise ApiError("not_approved", "Approve the child first.")
        return enrollment, "teacher"
    raise NotFound()


def family_adults(enrollment, roles=push.ALL_ADULTS):
    return list(
        Membership.objects.filter(family_id=enrollment.child.family_id, role__in=roles).values_list("user_id", flat=True)
    )


def teachers_of(enrollment) -> list:
    if not enrollment.group_id:
        return []
    return list(Teacher.objects.filter(group_id=enrollment.group_id).values_list("user_id", flat=True))


def teacher_name(enrollment) -> str:
    if enrollment.by_sms:
        return enrollment.contact_name
    lead = Teacher.objects.filter(group_id=enrollment.group_id).select_related("user").order_by("-is_lead", "created_at").first()
    return (lead.user.full_name or lead.user.phone) if lead else ""


def notify_family(enrollment, kind: str, params: dict) -> None:
    """A push to the family's adults whose phones have the app; the alert list is not used for these."""
    push.notify_users(family_adults(enrollment), kind, {"child": enrollment.child.name, **params},
                      data={"child": str(enrollment.child_id), "child_name": enrollment.child.name, "enrollment": str(enrollment.pk)})


# --- Groups -------------------------------------------------------------------------------------------


def new_code() -> str:
    for _ in range(20):
        code = "".join(secrets.choice(CODE_LETTERS) for _ in range(6))
        if not Group.objects.filter(code=code).exists():
            return code
    raise ApiError("try_again", "Could not make a code; try again.", status.HTTP_503_SERVICE_UNAVAILABLE)


def new_staff_code() -> str:
    """The teachers' own code: eight letters, so it cannot be taken for the parents' six."""
    for _ in range(20):
        code = "".join(secrets.choice(CODE_LETTERS) for _ in range(8))
        if not Group.objects.filter(staff_code=code).exists():
            return code
    raise ApiError("try_again", "Could not make a code; try again.", status.HTTP_503_SERVICE_UNAVAILABLE)


def create_group(user, name: str, place: str, kind: str) -> Group:
    with transaction.atomic():
        group = Group.objects.create(
            name=name, place=place, kind=kind, code=new_code(), staff_code=new_staff_code(), created_by=user,
        )
        Teacher.objects.create(group=group, user=user, is_lead=True)
    return group


def join_as_teacher(user, code: str) -> Group:
    """A second teacher (an assistant) joins a group with the teachers' code.

    Not with the parents' code: every parent of the group has that one, and a teacher sees every
    child, the parents' names and phone numbers and who takes each child home.
    """
    group = Group.objects.filter(staff_code=code.strip().upper(), is_active=True).first()
    if group is None:
        raise ApiError("invalid_code", "No group has this teachers' code. Ask the group's first teacher for it.")
    Teacher.objects.get_or_create(group=group, user=user)
    return group


# --- Joining (the parent's side) ------------------------------------------------------------------------


def join(user, child_id, code: str) -> Enrollment:
    child = get_child(user, child_id, write=True)
    group = Group.objects.filter(code=code.strip().upper(), is_active=True).first()
    if group is None:
        raise ApiError("invalid_code", "No group has this code. Ask the teacher for it again.")
    existing = Enrollment.objects.filter(child=child, group=group).exclude(status=Enrollment.Status.ENDED).first()
    if existing is not None:
        return existing
    try:
        with transaction.atomic():
            enrollment = Enrollment.objects.create(child=child, group=group, requested_by=user)
    except IntegrityError:
        return Enrollment.objects.get(child=child, group=group, status__in=["pending", "active"])
    push.notify_users(
        teachers_of(enrollment), "kinder_join",
        {"child": child.name, "parent": user.full_name or user.phone, "group": group.name},
        data={"group": str(group.pk), "enrollment": str(enrollment.pk)},
    )
    return enrollment


def add_contact(user, child_id, name: str, phone: str) -> Enrollment:
    child = get_child(user, child_id, write=True)
    existing = Enrollment.objects.filter(child=child, group__isnull=True, contact_phone=phone, status=Enrollment.Status.ACTIVE).first()
    if existing is not None:
        return existing
    return Enrollment.objects.create(
        child=child, contact_name=name, contact_phone=phone, contact_token=secrets.token_urlsafe(18)[:24],
        status=Enrollment.Status.ACTIVE, requested_by=user, approved_at=timezone.now(),
    )


def approve(user, enrollment: Enrollment) -> Enrollment:
    if enrollment.status == Enrollment.Status.PENDING:
        enrollment.status = Enrollment.Status.ACTIVE
        enrollment.approved_at = timezone.now()
        enrollment.save(update_fields=["status", "approved_at", "updated_at"])
        notify_family(enrollment, "kinder_approved", {"group": enrollment.group.name})
    return enrollment


def end(enrollment: Enrollment) -> None:
    enrollment.status = Enrollment.Status.ENDED
    enrollment.ended_at = timezone.now()
    enrollment.save(update_fields=["status", "ended_at", "updated_at"])


# --- Notes --------------------------------------------------------------------------------------------


def note_text(note: Note, lang: str) -> str:
    """The note in one line, for a push or an SMS."""
    parts = []
    if note.kind == Note.Kind.FOOD and note.items:
        parts.append(texts.t("not_give", lang, items=", ".join(note.items)))
    if note.kind == Note.Kind.MEDICINE and note.medicine:
        parts.append(texts.t("medicine_at", lang, medicine=note.medicine, dose=note.dose, time=note.at_time.strftime("%H:%M") if note.at_time else "—").replace("  ", " "))
    if note.kind == Note.Kind.PICKUP and note.person:
        key = "pickup_by" if note.at_time else "pickup_person"
        parts.append(texts.t(key, lang, person=note.person, time=note.at_time.strftime("%H:%M") if note.at_time else ""))
    if note.kind == Note.Kind.ABSENT:
        parts.append(texts.t("absent_until", lang, until=note.until.strftime("%d.%m")) if note.until else texts.t("absent_today", lang))
    if note.text:
        parts.append(note.text)
    return " ".join(parts)


STANDING_KIND = {Note.Kind.FOOD: StandingNote.Kind.FOOD, Note.Kind.MEDICINE: StandingNote.Kind.MEDICINE}


def add_note(user, enrollment: Enrollment, data: dict) -> Note:
    kind = data["kind"]
    span = data.get("span", Note.Span.TODAY)
    if kind == Note.Kind.FOOD and not (data.get("items") or data.get("text")):
        raise ApiError("note_empty", "Write which food, or pick it from the menu.")
    if kind == Note.Kind.MEDICINE and not data.get("medicine"):
        raise ApiError("note_empty", "Write the medicine.")
    if kind == Note.Kind.PICKUP and not data.get("person"):
        raise ApiError("note_empty", "Write who picks the child up.")
    if kind == Note.Kind.OTHER and not data.get("text"):
        raise ApiError("note_empty", "Write the message.")
    day = today()
    if span == Note.Span.DAYS and (not data.get("until") or data["until"] < day):
        raise ApiError("invalid_until", "The last day must be today or later.")
    if kind in (Note.Kind.PICKUP, Note.Kind.ABSENT) and span == Note.Span.ALWAYS:
        span = Note.Span.TODAY  # who picks up and being absent are about a day, never "always"
    with transaction.atomic():
        note = Note.objects.create(
            enrollment=enrollment, author=user, kind=kind, text=data.get("text", ""), items=data.get("items", []),
            medicine=data.get("medicine", ""), dose=data.get("dose", ""), at_time=data.get("at_time"),
            person=data.get("person", ""), span=span, date=day, until=data.get("until") if span == Note.Span.DAYS else None,
            sms_wanted=bool(data.get("sms_wanted")) and not enrollment.by_sms,
        )
        if span == Note.Span.ALWAYS:
            line = note_text(note, user.language) or note.text
            StandingNote.objects.create(enrollment=enrollment, kind=STANDING_KIND.get(kind, StandingNote.Kind.OTHER), text=line[:300], author=user)
        if kind == Note.Kind.ABSENT and enrollment.group_id:
            last = note.until or day
            current = day
            while current <= last and current <= day + timedelta(days=31):
                Attendance.objects.update_or_create(
                    group_id=enrollment.group_id, child=enrollment.child, date=current,
                    defaults={"status": Attendance.Status.ABSENT, "marked_by": user},
                )
                current += timedelta(days=1)
    if enrollment.by_sms:
        transaction.on_commit(lambda: _sms_contact(note))
    else:
        for teacher in Teacher.objects.filter(group_id=enrollment.group_id).select_related("user"):
            push.notify_users(
                [teacher.user_id], "kinder_note",
                {"child": enrollment.child.name, "kind": texts.kind_name(kind, teacher.user.language), "text": note_text(note, teacher.user.language)[:300]},
                data={"enrollment": str(enrollment.pk), "note": str(note.pk), "child_name": enrollment.child.name},
            )
    return note


def link(enrollment) -> str:
    return f"{settings.PUBLIC_URL.rstrip('/')}/t/{enrollment.contact_token}/" if settings.PUBLIC_URL else f"/t/{enrollment.contact_token}/"


def send_sms(phone: str, text: str) -> bool:
    if not sms_allowed():
        return False
    try:
        get_sms_backend().send(phone, text[:600])
        return True
    except ApiError:
        return False


def _sms_contact(note: Note) -> None:
    enrollment = note.enrollment
    lang = note.author.language if note.author else "uz"
    text = texts.t("sms_contact", lang, child=enrollment.child.name, kind=texts.kind_name(note.kind, lang), text=note_text(note, lang), link=link(enrollment))
    if send_sms(enrollment.contact_phone, text):
        Note.objects.filter(pk=note.pk).update(sms_sent_at=timezone.now())


def remind() -> int:
    """Notes a parent wanted by SMS if the teacher had not seen them in 15 minutes. Every 5 minutes (watch timer)."""
    sent = 0
    late = timezone.now() - timedelta(minutes=UNSEEN_SMS_MINUTES)
    notes = Note.objects.filter(sms_wanted=True, seen_at__isnull=True, sms_sent_at__isnull=True, created_at__lte=late,
                                created_at__gte=timezone.now() - timedelta(hours=12)).select_related("enrollment__child", "enrollment__group")
    for note in notes:
        lead = Teacher.objects.filter(group_id=note.enrollment.group_id).select_related("user").order_by("-is_lead", "created_at").first()
        if lead is None:
            continue
        lang = lead.user.language
        text = texts.t("sms_unseen", lang, child=note.enrollment.child.name, kind=texts.kind_name(note.kind, lang), text=note_text(note, lang))
        # Marked first: a failed SMS is not tried again and again every 5 minutes.
        Note.objects.filter(pk=note.pk).update(sms_sent_at=timezone.now())
        if send_sms(lead.user.phone, text):
            sent += 1
    return sent


def seen(user, note: Note) -> Note:
    if note.seen_at is None:
        note.seen_at = timezone.now()
        note.seen_by = user
        note.save(update_fields=["seen_at", "seen_by", "updated_at"])
    return note


def done(user, note: Note) -> Note:
    """The teacher's «Berdim» (medicine given) or «Bajarildi»."""
    seen(user, note)
    if note.done_at is None:
        note.done_at = timezone.now()
        note.done_by = user
        note.save(update_fields=["done_at", "done_by", "updated_at"])
        if note.kind == Note.Kind.MEDICINE:
            notify_family(note.enrollment, "kinder_given", {"medicine": note.medicine, "time": clock(note.done_at)})
    return note


def reply(user, enrollment: Enrollment, role: str, text: str, kind: str = Reply.Kind.TEXT, note: Note | None = None) -> Reply:
    by_teacher = role == "teacher"
    if not by_teacher:
        kind = Reply.Kind.TEXT
    item = Reply.objects.create(enrollment=enrollment, note=note, author=user, by_teacher=by_teacher, kind=kind, text=text)
    if note is not None and by_teacher:
        seen(user, note)
    if by_teacher:
        notify_family(enrollment, "kinder_reply", {"teacher": user.full_name or user.phone, "text": text[:300]})
    elif enrollment.group_id:
        push.notify_users(teachers_of(enrollment), "kinder_parent_message", {"child": enrollment.child.name, "text": text[:300]},
                          data={"enrollment": str(enrollment.pk), "child_name": enrollment.child.name})
    elif enrollment.by_sms:
        lang = user.language
        sms = texts.t("sms_contact", lang, child=enrollment.child.name, kind=texts.kind_name("other", lang), text=text, link=link(enrollment))
        transaction.on_commit(lambda: send_sms(enrollment.contact_phone, sms))
    return item


def thread(enrollment: Enrollment, role: str, days: int = THREAD_DAYS, *, mark_seen: bool = True) -> list:
    """The last [days] of notes and replies, oldest first. What the other side wrote is marked seen
    (not by the parents' card: only opening the thread counts)."""
    since = timezone.now() - timedelta(days=days)
    notes = list(enrollment.notes.filter(Q(created_at__gte=since) | Q(span=Note.Span.ALWAYS)).select_related("author", "seen_by", "done_by"))
    replies = list(enrollment.replies.filter(created_at__gte=since).select_related("author"))
    unseen = [r.pk for r in replies if r.seen_at is None and r.by_teacher == (role == "parent")]
    if unseen and mark_seen:
        Reply.objects.filter(pk__in=unseen).update(seen_at=timezone.now())
    items = [("note", n.created_at, n) for n in notes] + [("reply", r.created_at, r) for r in replies]
    items.sort(key=lambda item: item[1])
    return items


# --- The teacher's day -----------------------------------------------------------------------------------


def children_of(group: Group, statuses=(Enrollment.Status.ACTIVE,)) -> list:
    return list(group.enrollments.filter(status__in=statuses).select_related("child__family").order_by("child__name"))


def day_of(group: Group, day: date | None = None) -> dict:
    """The «Bugun» screen: attendance, and what to watch today (food, medicine, pick-ups, absent)."""
    day = day or today()
    enrollments = children_of(group)
    by_child = {e.child_id: e for e in enrollments}
    marks = {a.child_id: a for a in Attendance.objects.filter(group=group, date=day)}
    notes = [n for n in Note.objects.filter(enrollment__in=enrollments).filter(
        Q(date=day) | Q(span=Note.Span.ALWAYS, date__lte=day) | Q(span=Note.Span.DAYS, date__lte=day, until__gte=day)
    ).select_related("enrollment__child").order_by("at_time", "created_at")]
    standing = list(StandingNote.objects.filter(enrollment__in=enrollments).select_related("enrollment__child"))
    unread = Reply.objects.filter(enrollment__in=enrollments, by_teacher=False, seen_at__isnull=True).count() + sum(
        1 for n in notes if n.seen_at is None and n.date == day
    )
    menu = Menu.objects.filter(group=group, date=day).first()
    present = sum(1 for a in marks.values() if a.status in (Attendance.Status.PRESENT, Attendance.Status.LEFT))
    absent = sum(1 for a in marks.values() if a.status == Attendance.Status.ABSENT)
    return {
        "date": day,
        "group": group,
        "counts": {"present": present, "absent": absent, "unmarked": len(enrollments) - present - absent, "total": len(enrollments)},
        "children": [
            {"enrollment": e, "attendance": marks.get(e.child_id)} for e in enrollments
        ],
        "notes": [n for n in notes if n.enrollment.child_id in by_child],
        "standing": standing,
        "menu": menu.items if menu else [],
        "unread": unread,
        "pending": group.enrollments.filter(status=Enrollment.Status.PENDING).count(),
    }


def mark(user, group: Group, child_id, state: str, picked_by: str = "") -> Attendance:
    enrollment = group.enrollments.filter(child_id=child_id, status=Enrollment.Status.ACTIVE).select_related("child").first()
    if enrollment is None:
        raise NotFound()
    now = timezone.now()
    row, created = Attendance.objects.get_or_create(group=group, child_id=child_id, date=today(), defaults={"status": state, "marked_by": user})
    before = "" if created else row.status
    row.status = state
    row.marked_by = user
    if state == Attendance.Status.PRESENT and row.arrived_at is None:
        row.arrived_at = now
    if state == Attendance.Status.LEFT:
        row.arrived_at = row.arrived_at or now
        row.left_at = now
        row.picked_by = picked_by
    row.save()
    if state == Attendance.Status.PRESENT and before != Attendance.Status.PRESENT:
        notify_family(enrollment, "kinder_arrived", {"group": group.name, "time": clock(row.arrived_at)})
    if state == Attendance.Status.LEFT:
        notify_family(enrollment, "kinder_left", {"who": picked_by or "—", "time": clock(row.left_at)})
    return row


def set_menu(group: Group, items: list) -> Menu:
    menu, _ = Menu.objects.update_or_create(group=group, date=today(), defaults={"items": items})
    return menu


def announce(user, group: Group, text: str, ask: bool = False) -> Announcement:
    item = Announcement.objects.create(group=group, author=user, text=text, ask=ask)
    users = set(
        Membership.objects.filter(family__children__enrollments__group=group, family__children__enrollments__status=Enrollment.Status.ACTIVE)
        .values_list("user_id", flat=True)
    )
    push.notify_users(users, "kinder_announcement", {"group": group.name, "text": text[:300]}, data={"group": str(group.pk)})
    return item


# --- Answers to announcements ----------------------------------------------------------------------


def answer_announcement(user, announcement_id, enrollment_id, answer: str) -> AnnouncementAnswer:
    """A parent saw an announcement ("seen") or answered its question ("yes" / "no") for one child."""
    enrollment, role = access(user, enrollment_id, write=answer != "seen")
    if role != "parent":
        raise NotFound()
    item = Announcement.objects.filter(pk=announcement_id, group_id=enrollment.group_id).first()
    if item is None or enrollment.status != Enrollment.Status.ACTIVE:
        raise NotFound()
    if answer != "seen" and not item.ask:
        raise ApiError("no_question", "This announcement asks nothing.", status.HTTP_400_BAD_REQUEST)
    now = timezone.now()
    row, _ = AnnouncementAnswer.objects.get_or_create(announcement=item, enrollment=enrollment)
    row.seen_at = row.seen_at or now
    if answer != "seen":
        row.answer, row.answered_at, row.answered_by = answer, now, user
    row.save()
    return row


def announcement_for_family(item: Announcement, enrollment) -> dict:
    row = item.answers.filter(enrollment=enrollment).first()
    return {
        "id": item.pk, "text": item.text, "author": item.author_name, "created_at": item.created_at, "ask": item.ask,
        "seen": bool(row and row.seen_at), "answer": row.answer if row else "", "counts": None, "waiting": None,
    }


def announcement_for_teacher(item: Announcement, children: list) -> dict:
    """With how the class answered: [children] are the group's active enrollments now."""
    active = {e.pk for e in children}
    rows = {r.enrollment_id: r for r in item.answers.all() if r.enrollment_id in active}
    yes = sum(1 for r in rows.values() if r.answer == AnnouncementAnswer.Answer.YES)
    no = sum(1 for r in rows.values() if r.answer == AnnouncementAnswer.Answer.NO)
    seen = sum(1 for r in rows.values() if r.seen_at)
    if item.ask:
        waiting = [e.child.name for e in children if not (e.pk in rows and rows[e.pk].answer)]
    else:
        waiting = [e.child.name for e in children if not (e.pk in rows and rows[e.pk].seen_at)]
    return {
        "id": item.pk, "text": item.text, "author": item.author_name, "created_at": item.created_at, "ask": item.ask,
        "seen": True, "answer": "", "counts": {"total": len(children), "seen": seen, "yes": yes, "no": no},
        "waiting": sorted(waiting, key=str.lower),
    }


# --- Sinf vazifasi ------------------------------------------------------------------------------------

HOMEWORK_AHEAD = 60  # days


def active_children(group: Group) -> list:
    return list(group.enrollments.filter(status=Enrollment.Status.ACTIVE).select_related("child").order_by("child__name"))


def subject_key(name: str) -> str:
    """A subject's name as it is compared: "Oʻzbek tili", "O'zbek  tili" and "o`zbek tili." are one subject.
    The apostrophe of oʻ and gʻ is typed in half a dozen ways, and a teacher's spelling is not the family's."""
    for mark in "ʻʼ‘’`´":
        name = name.replace(mark, "'")
    return " ".join(name.casefold().replace(".", " ").split())


def subject_for(child, name: str):
    """The child's own subject of this name, or a new one: class homework must not open a second
    "Ona tili" beside the one the parents made."""
    from diary.models import Subject

    key = subject_key(name)
    for subject in Subject.objects.filter(child=child).order_by("created_at"):
        if subject_key(subject.name) == key:
            return subject
    return Subject.objects.create(child=child, name=name)


@transaction.atomic
def give_homework(user, group: Group, subject: str, text: str, due_date) -> GroupHomework:
    """Homework for the whole class: a copy goes into each child's Kundalik, the families hear of it."""
    from diary import services as diary
    from diary.models import Homework

    day = today()
    if due_date < day or due_date > day + timedelta(days=HOMEWORK_AHEAD):
        raise ApiError("bad_date", "The day it is due is in the past or too far ahead.", status.HTTP_400_BAD_REQUEST)
    subject = " ".join(subject.split())
    item = GroupHomework.objects.create(group=group, author=user, subject=subject, text=text.strip(), due_date=due_date)
    children = active_children(group)
    for enrollment in children:
        child = enrollment.child
        Homework.objects.create(child=child, subject=subject_for(child, subject), due_date=due_date, text=item.text, assigned=item)
    users = set(
        Membership.objects.filter(family__children__in=[e.child for e in children]).values_list("user_id", flat=True)
    )

    def tell():
        for enrollment in children:
            diary.changed(enrollment.child_id)
        push.notify_users(users, "kinder_homework", {"group": group.name, "subject": subject, "text": item.text[:300]},
                          data={"group": str(group.pk)})

    transaction.on_commit(tell)
    return item


def homework_data(item: GroupHomework) -> dict:
    copies = item.copies.all()
    return {
        "id": item.pk, "subject": item.subject, "text": item.text, "due_date": item.due_date,
        "author": item.author_name, "created_at": item.created_at,
        "total": copies.count(), "done": copies.filter(done=True).count(),
    }


def remove_homework(group: Group, homework_id) -> None:
    from diary import services as diary

    item = GroupHomework.objects.filter(pk=homework_id, group=group).first()
    if item is None:
        raise NotFound()
    children = list(item.copies.values_list("child_id", flat=True))
    item.delete()
    for child_id in children:
        transaction.on_commit(lambda c=child_id: diary.changed(c))
