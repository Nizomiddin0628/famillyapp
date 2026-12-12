"""Ota-onaga darslar: short lessons for parents. The lessons themselves are in content.py; the
database keeps only who has read which one, so a parent sees their progress on every phone.
"""
from django.conf import settings
from django.db import models

from common.models import BaseModel


class LessonRead(BaseModel):
    user = models.ForeignKey(settings.AUTH_USER_MODEL, on_delete=models.CASCADE, related_name="lessons_read")
    lesson = models.CharField(max_length=40, help_text="The lesson's key in content.py; never renamed.")

    class Meta:
        constraints = [models.UniqueConstraint(fields=["user", "lesson"], name="one_read_per_lesson")]

    def __str__(self):
        return f"{self.user} read {self.lesson}"
