"""Tillar: short lessons of a foreign language (English, Russian) on the child's phone.

A lesson is a short rule with examples and about eight exercises: put the words in order, fill in
the missing word, pick the right sentence, write down a sentence the phone says. The lessons
themselves live in the app (child/Course.kt), so they work without the internet; the phone sends
each finished lesson, and the server keeps the results, gives points and shows the parents.
"""
from django.db import models

from common.models import BaseModel


class Language(models.TextChoices):
    EN = "en", "Ingliz tili"
    RU = "ru", "Rus tili"


def default_languages():
    return ["en"]


class LanguageSettings(BaseModel):
    """The parents' choices. A child with no row has the defaults (English, 10 points a day)."""

    child = models.OneToOneField("families.Child", on_delete=models.CASCADE, related_name="language_settings")
    enabled = models.BooleanField(default=True)
    daily_points = models.PositiveSmallIntegerField(default=10, help_text="Most points a day from lessons. 0 = lessons give none.")
    languages = models.JSONField(default=default_languages, help_text='The languages the child learns: ["en"], ["en", "ru"]...')

    class Meta:
        verbose_name_plural = "language settings"


class LessonResult(BaseModel):
    """One finished lesson."""

    child = models.ForeignKey("families.Child", on_delete=models.CASCADE, related_name="lesson_results")
    client_id = models.UUIDField(help_text="Made by the phone, so a lesson sent twice counts once.")
    lang = models.CharField(max_length=2, choices=Language.choices)
    lesson = models.CharField(max_length=40, help_text="The lesson's key in the app: en-be, ru-eto...")
    correct = models.PositiveSmallIntegerField()
    total = models.PositiveSmallIntegerField()
    seconds = models.PositiveIntegerField()
    done_at = models.DateTimeField()
    for_date = models.DateField(help_text="The family's day the lesson was done.")
    passed = models.BooleanField(default=False, help_text="8 of 10 or more right, not too fast.")
    points = models.PositiveSmallIntegerField(default=0)
    too_fast = models.BooleanField(default=False, help_text="Finished faster than a person can: no points, not passed.")

    class Meta:
        ordering = ["-done_at"]
        constraints = [models.UniqueConstraint(fields=["child", "client_id"], name="one_lesson_per_client_id")]
        indexes = [
            models.Index(fields=["child", "for_date"], name="lang_result_child_date"),
            models.Index(fields=["child", "lesson"], name="lang_result_child_lesson"),
        ]

    def __str__(self):
        return f"{self.lesson} {self.correct}/{self.total}"
