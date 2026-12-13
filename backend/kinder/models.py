"""Bog'cha va maktab (0.10.0): a child's kindergarten group or school class, and what the parents
and the teacher tell each other about the child.

A teacher with the app makes a group and gives the parents its 6-letter code; a parent joins with
it and the teacher approves. A teacher without the app is a name and a phone number: the parents'
notes go to them by SMS, with a link to a small page where they can mark them seen and answer.

The teacher sees only the children of their groups, the parents' names and phone numbers, and what
the parents wrote: never the family's locations, screen time or anything else.
"""
from django.conf import settings
from django.db import models
from django.db.models import Q

from common.models import BaseModel


class Group(BaseModel):
    class Kind(models.TextChoices):
        KINDERGARTEN = "kindergarten", "Kindergarten group"
        SCHOOL = "school", "School class"

    name = models.CharField(max_length=80, help_text="«Quyoshcha» guruhi, 3-«A» sinf.")
    place = models.CharField(max_length=120, blank=True, help_text="12-son bog'cha, 45-maktab.")
    kind = models.CharField(max_length=12, choices=Kind.choices, default=Kind.KINDERGARTEN)
    code = models.CharField(max_length=6, unique=True, help_text="Parents join with it; the teacher can change it.")
    staff_code = models.CharField(
        max_length=8, unique=True,
        help_text="A second teacher joins with it. Never the parents' code: whoever has it sees every child of the group.",
    )
    is_active = models.BooleanField(default=True)
    created_by = models.ForeignKey(settings.AUTH_USER_MODEL, on_delete=models.SET_NULL, null=True, related_name="+")

    def __str__(self):
        return f"{self.name} ({self.place})" if self.place else self.name


class Teacher(BaseModel):
    group = models.ForeignKey(Group, on_delete=models.CASCADE, related_name="teachers")
    user = models.ForeignKey(settings.AUTH_USER_MODEL, on_delete=models.CASCADE, related_name="teaching")
    is_lead = models.BooleanField(default=False, help_text="The one who made the group.")

    class Meta:
        constraints = [models.UniqueConstraint(fields=["group", "user"], name="one_teacher_row_per_group")]


class Enrollment(BaseModel):
    """A child in a group (a teacher with the app), or a child's teacher who has no app (by SMS)."""

    class Status(models.TextChoices):
        PENDING = "pending", "Waiting for the teacher"
        ACTIVE = "active", "Active"
        ENDED = "ended", "Ended"

    child = models.ForeignKey("families.Child", on_delete=models.CASCADE, related_name="enrollments")
    group = models.ForeignKey(Group, on_delete=models.CASCADE, null=True, blank=True, related_name="enrollments")
    contact_name = models.CharField(max_length=80, blank=True, help_text="A teacher without the app.")
    contact_phone = models.CharField(max_length=16, blank=True)
    contact_token = models.CharField(max_length=32, unique=True, null=True, blank=True, help_text="Their page: /t/<token>/.")
    status = models.CharField(max_length=8, choices=Status.choices, default=Status.PENDING)
    requested_by = models.ForeignKey(settings.AUTH_USER_MODEL, on_delete=models.SET_NULL, null=True, related_name="+")
    approved_at = models.DateTimeField(null=True, blank=True)
    ended_at = models.DateTimeField(null=True, blank=True)

    class Meta:
        constraints = [
            models.CheckConstraint(
                condition=(Q(group__isnull=False) & Q(contact_phone="")) | (Q(group__isnull=True) & ~Q(contact_phone="")),
                name="enrollment_group_or_contact",
            ),
            models.UniqueConstraint(
                fields=["child", "group"], condition=~Q(status="ended") & Q(group__isnull=False), name="child_once_in_group",
            ),
        ]

    @property
    def by_sms(self) -> bool:
        return self.group_id is None

    def __str__(self):
        return f"{self.child} -> {self.group or self.contact_name}"


class StandingNote(BaseModel):
    """What the teacher must remember every day: an allergy, a food the child never eats."""

    class Kind(models.TextChoices):
        ALLERGY = "allergy", "Allergy"
        FOOD = "food", "Food"
        MEDICINE = "medicine", "Medicine"
        OTHER = "other", "Other"

    enrollment = models.ForeignKey(Enrollment, on_delete=models.CASCADE, related_name="standing")
    kind = models.CharField(max_length=8, choices=Kind.choices, default=Kind.OTHER)
    text = models.CharField(max_length=300)
    author = models.ForeignKey(settings.AUTH_USER_MODEL, on_delete=models.SET_NULL, null=True, related_name="+")


class Note(BaseModel):
    """A parent's note to the teacher: what not to give, a medicine, who picks up, absent."""

    class Kind(models.TextChoices):
        FOOD = "food", "Food"
        MEDICINE = "medicine", "Medicine"
        PICKUP = "pickup", "Pick-up"
        ABSENT = "absent", "Absent"
        OTHER = "other", "Other"

    class Span(models.TextChoices):
        TODAY = "today", "Today only"
        DAYS = "days", "Until a date"
        ALWAYS = "always", "Always (becomes a standing note)"

    enrollment = models.ForeignKey(Enrollment, on_delete=models.CASCADE, related_name="notes")
    author = models.ForeignKey(settings.AUTH_USER_MODEL, on_delete=models.SET_NULL, null=True, related_name="+")
    kind = models.CharField(max_length=8, choices=Kind.choices)
    text = models.CharField(max_length=500, blank=True)
    items = models.JSONField(default=list, blank=True, help_text="Food: the dishes of the day's menu not to give.")
    medicine = models.CharField(max_length=120, blank=True)
    dose = models.CharField(max_length=60, blank=True)
    at_time = models.TimeField(null=True, blank=True, help_text="Medicine: when to give it; pick-up: when.")
    person = models.CharField(max_length=80, blank=True, help_text="Pick-up: who comes.")
    span = models.CharField(max_length=6, choices=Span.choices, default=Span.TODAY)
    date = models.DateField(help_text="The day it starts, in the family's time zone.")
    until = models.DateField(null=True, blank=True, help_text="The last day (span=days).")
    sms_wanted = models.BooleanField(default=False, help_text="SMS the teacher if not seen in 15 minutes.")
    sms_sent_at = models.DateTimeField(null=True, blank=True)
    seen_at = models.DateTimeField(null=True, blank=True)
    seen_by = models.ForeignKey(settings.AUTH_USER_MODEL, on_delete=models.SET_NULL, null=True, blank=True, related_name="+")
    done_at = models.DateTimeField(null=True, blank=True, help_text="Medicine given (the teacher's «Berdim»).")
    done_by = models.ForeignKey(settings.AUTH_USER_MODEL, on_delete=models.SET_NULL, null=True, blank=True, related_name="+")

    class Meta:
        indexes = [models.Index(fields=["enrollment", "date"])]

    @property
    def author_name(self) -> str:
        return (self.author.full_name or self.author.phone) if self.author else ""

    def active_on(self, day) -> bool:
        if self.span == self.Span.ALWAYS:
            return self.date <= day
        if self.span == self.Span.DAYS and self.until:
            return self.date <= day <= self.until
        return self.date == day


class Reply(BaseModel):
    """A message in the child's thread from either side, or a teacher's mark (ate, slept, mood)."""

    class Kind(models.TextChoices):
        TEXT = "text", "Message"
        MEAL = "meal", "Meal"
        SLEEP = "sleep", "Sleep"
        MOOD = "mood", "Mood"

    enrollment = models.ForeignKey(Enrollment, on_delete=models.CASCADE, related_name="replies")
    note = models.ForeignKey(Note, on_delete=models.SET_NULL, null=True, blank=True, related_name="replies")
    author = models.ForeignKey(settings.AUTH_USER_MODEL, on_delete=models.SET_NULL, null=True, blank=True, related_name="+")
    by_teacher = models.BooleanField()
    kind = models.CharField(max_length=5, choices=Kind.choices, default=Kind.TEXT)
    text = models.CharField(max_length=500)
    seen_at = models.DateTimeField(null=True, blank=True, help_text="Seen by the other side.")

    @property
    def author_name(self) -> str:
        if self.author:
            return self.author.full_name or self.author.phone
        return self.enrollment.contact_name if self.by_teacher else ""


class Attendance(BaseModel):
    class Status(models.TextChoices):
        PRESENT = "present", "Came"
        ABSENT = "absent", "Absent"
        LEFT = "left", "Picked up"

    group = models.ForeignKey(Group, on_delete=models.CASCADE, related_name="attendance")
    child = models.ForeignKey("families.Child", on_delete=models.CASCADE, related_name="attendance")
    date = models.DateField()
    status = models.CharField(max_length=7, choices=Status.choices)
    arrived_at = models.DateTimeField(null=True, blank=True)
    left_at = models.DateTimeField(null=True, blank=True)
    picked_by = models.CharField(max_length=80, blank=True)
    marked_by = models.ForeignKey(settings.AUTH_USER_MODEL, on_delete=models.SET_NULL, null=True, related_name="+")

    class Meta:
        constraints = [models.UniqueConstraint(fields=["group", "child", "date"], name="attendance_once_a_day")]


class Menu(BaseModel):
    group = models.ForeignKey(Group, on_delete=models.CASCADE, related_name="menus")
    date = models.DateField()
    items = models.JSONField(default=list)

    class Meta:
        constraints = [models.UniqueConstraint(fields=["group", "date"], name="menu_once_a_day")]


class Announcement(BaseModel):
    group = models.ForeignKey(Group, on_delete=models.CASCADE, related_name="announcements")
    author = models.ForeignKey(settings.AUTH_USER_MODEL, on_delete=models.SET_NULL, null=True, related_name="+")
    text = models.CharField(max_length=1000)
    ask = models.BooleanField(default=False, help_text="Asks each child's family yes or no: a trip, a meeting, a payment for the class.")

    @property
    def author_name(self) -> str:
        return (self.author.full_name or self.author.phone) if self.author else ""


class AnnouncementAnswer(BaseModel):
    """What one child's family did with an announcement: saw it, and (when it asks) yes or no."""

    class Answer(models.TextChoices):
        YES = "yes", "Yes"
        NO = "no", "No"

    announcement = models.ForeignKey(Announcement, on_delete=models.CASCADE, related_name="answers")
    enrollment = models.ForeignKey(Enrollment, on_delete=models.CASCADE, related_name="announcement_answers")
    seen_at = models.DateTimeField(null=True, blank=True)
    answer = models.CharField(max_length=3, choices=Answer.choices, blank=True)
    answered_at = models.DateTimeField(null=True, blank=True)
    answered_by = models.ForeignKey(settings.AUTH_USER_MODEL, on_delete=models.SET_NULL, null=True, blank=True, related_name="+")

    class Meta:
        constraints = [models.UniqueConstraint(fields=["announcement", "enrollment"], name="one_answer_per_child")]


class GroupHomework(BaseModel):
    """Sinf vazifasi: homework the teacher gives the whole class. Each child gets a copy in their
    Kundalik (diary.Homework.assigned), so it is ticked off there like any other homework."""

    group = models.ForeignKey(Group, on_delete=models.CASCADE, related_name="homework")
    author = models.ForeignKey(settings.AUTH_USER_MODEL, on_delete=models.SET_NULL, null=True, related_name="+")
    subject = models.CharField(max_length=60)
    text = models.CharField(max_length=500)
    due_date = models.DateField()

    class Meta:
        ordering = ["-due_date", "-created_at"]

    @property
    def author_name(self) -> str:
        return (self.author.full_name or self.author.phone) if self.author else ""
