from django.conf import settings
from django.db import models

from common.models import BaseModel


class TelegramLink(BaseModel):
    """A parent's Telegram chat with the bot: weekly reports go there."""

    user = models.OneToOneField(settings.AUTH_USER_MODEL, on_delete=models.CASCADE, related_name="telegram")
    chat_id = models.BigIntegerField(unique=True)
    username = models.CharField(max_length=64, blank=True)
    weekly_report = models.BooleanField(default=True)

    def __str__(self):
        return f"{self.user} -> @{self.username or self.chat_id}"
