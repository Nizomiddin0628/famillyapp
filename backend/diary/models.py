"""Kundalik: the child's school diary inside Birga.

The family keeps it themselves: the subjects, the week's timetable, homework and the marks the child
got. Parents fill in everything; the child adds homework and marks from school and ticks homework
off. A mark the child adds tells the parents. Marks are the 5-point scale of Uzbek schools.

It stands on its own. Reading marks from Kundalik.com itself needs access from Kundalik.com and is
a later step.
"""
from django.db import models

from common.models import BaseModel


class Subject(BaseModel):
    child = models.ForeignKey("families.Child", on_delete=models.CASCADE, related_name="subjects")
    name = models.CharField(max_length=60)
    mark = models.PositiveSmallIntegerField(
        null=True, blank=True, help_text="The parents' own mark for how the child does, 2 to 5; empty = the average of the marks."
    )
    low_interest = models.BooleanField(default=False, help_text="The parents say the child is not interested: one mark lower.")
    topic = models.CharField(max_length=12, blank=True, help_text="What the subject is about (diary.focus.TOPICS); empty = from the name.")

    class Meta:
        ordering = ["name"]
        constraints = [models.UniqueConstraint(fields=["child", "name"], name="one_subject_name_per_child")]

    def __str__(self):
        return self.name


class TimetableLesson(BaseModel):
    """One lesson of the week: the subject at this place of this school day."""

    child = models.ForeignKey("families.Child", on_delete=models.CASCADE, related_name="timetable")
    weekday = models.PositiveSmallIntegerField(help_text="1 Monday ... 6 Saturday.")
    position = models.PositiveSmallIntegerField(help_text="Which lesson of the day, from 1.")
    subject = models.ForeignKey(Subject, on_delete=models.CASCADE, related_name="lessons")

    class Meta:
        ordering = ["weekday", "position"]
        constraints = [models.UniqueConstraint(fields=["child", "weekday", "position"], name="one_lesson_per_place")]


class Homework(BaseModel):
    child = models.ForeignKey("families.Child", on_delete=models.CASCADE, related_name="homework")
    subject = models.ForeignKey(Subject, on_delete=models.CASCADE, related_name="homework")
    due_date = models.DateField(help_text="The day it is due at school.")
    text = models.CharField(max_length=500)
    done = models.BooleanField(default=False)
    done_at = models.DateTimeField(null=True, blank=True)
    by_child = models.BooleanField(default=False, help_text="The child wrote it down.")
    client_id = models.UUIDField(null=True, blank=True, help_text="Made by the phone, so it is saved once.")
    assigned = models.ForeignKey(
        "kinder.GroupHomework", on_delete=models.CASCADE, null=True, blank=True, related_name="copies",
        help_text="The class homework the teacher gave; empty when the family or the child wrote it.",
    )

    class Meta:
        ordering = ["due_date", "created_at"]
        constraints = [models.UniqueConstraint(fields=["child", "client_id"], name="one_homework_per_client_id")]
        indexes = [models.Index(fields=["child", "due_date"], name="homework_child_due")]

    @property
    def from_class(self) -> str:
        return self.assigned.group.name if self.assigned_id else ""


class Grade(BaseModel):
    child = models.ForeignKey("families.Child", on_delete=models.CASCADE, related_name="grades")
    subject = models.ForeignKey(Subject, on_delete=models.CASCADE, related_name="grades")
    date = models.DateField()
    value = models.PositiveSmallIntegerField(help_text="1 to 5.")
    note = models.CharField(max_length=200, blank=True, help_text="What it was for: a test, homework...")
    by_child = models.BooleanField(default=False, help_text="The child added it.")
    client_id = models.UUIDField(null=True, blank=True, help_text="Made by the phone, so it is saved once.")

    class Meta:
        ordering = ["-date", "-created_at"]
        constraints = [models.UniqueConstraint(fields=["child", "client_id"], name="one_grade_per_client_id")]
        indexes = [models.Index(fields=["child", "date"], name="grade_child_date")]

    def __str__(self):
        return f"{self.subject} {self.value}"


class HiddenVideo(BaseModel):
    """A video lesson the parents took out of the child's list."""

    child = models.ForeignKey("families.Child", on_delete=models.CASCADE, related_name="hidden_videos")
    video = models.CharField(max_length=16, help_text="The YouTube video's id.")
    title = models.CharField(max_length=200, blank=True)

    class Meta:
        constraints = [models.UniqueConstraint(fields=["child", "video"], name="one_hidden_video")]
