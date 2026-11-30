from django.conf import settings
from django.db import models

from common.models import BaseModel


class SupportRequest(BaseModel):
    """A message to the team from the parent app or the child's phone ("murojaat")."""

    class Kind(models.TextChoices):
        QUESTION = "question", "Question"
        PROBLEM = "problem", "Something does not work"
        IDEA = "idea", "Idea"
        OTHER = "other", "Other"

    class Status(models.TextChoices):
        NEW = "new", "New"
        ANSWERED = "answered", "Answered"
        CLOSED = "closed", "Closed"

    user = models.ForeignKey(settings.AUTH_USER_MODEL, on_delete=models.SET_NULL, null=True, blank=True, related_name="+")
    device = models.ForeignKey("families.Device", on_delete=models.SET_NULL, null=True, blank=True, related_name="+")
    family = models.ForeignKey("families.Family", on_delete=models.SET_NULL, null=True, blank=True, related_name="+")
    kind = models.CharField(max_length=10, choices=Kind.choices, default=Kind.QUESTION)
    message = models.TextField(max_length=2000)
    contact = models.CharField(max_length=100, blank=True, help_text="How to answer: phone or Telegram, if not the account's.")
    app_version = models.CharField(max_length=20, blank=True)
    phone_model = models.CharField(max_length=80, blank=True)
    status = models.CharField(max_length=10, choices=Status.choices, default=Status.NEW)
    staff_note = models.TextField(blank=True)

    class Meta:
        indexes = [models.Index(fields=["status", "-created_at"], name="support_status_recent")]

    def __str__(self):
        return f"{self.get_kind_display()}: {self.message[:40]}"
