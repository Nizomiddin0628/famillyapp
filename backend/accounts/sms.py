"""SMS delivery. Choose the implementation with the SMS_BACKEND setting.

To connect a real provider, add a class here with the same `send` method and point
SMS_BACKEND at it. Until then ConsoleSmsBackend writes the message to the server log.
"""
import logging

from django.conf import settings
from django.utils.module_loading import import_string

logger = logging.getLogger(__name__)


class ConsoleSmsBackend:
    def send(self, phone: str, text: str) -> None:
        logger.info("SMS to %s: %s", phone, text)


class MemorySmsBackend:
    """Keeps messages in a list. Used by the tests."""

    outbox: list[tuple[str, str]] = []

    def send(self, phone: str, text: str) -> None:
        self.outbox.append((phone, text))


def get_sms_backend():
    return import_string(settings.SMS_BACKEND)()
