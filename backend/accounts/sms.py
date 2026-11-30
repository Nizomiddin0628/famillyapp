"""SMS delivery. Choose the implementation with the SMS_BACKEND setting.

To connect a real provider, add a class here with the same `send` method and point
SMS_BACKEND at it. Until then ConsoleSmsBackend writes the message to the server log.
"""
import json
import logging
import urllib.error
import urllib.parse
import urllib.request

from django.conf import settings
from django.core.cache import cache
from django.utils.module_loading import import_string
from rest_framework import status

from config.errors import ApiError

logger = logging.getLogger(__name__)


class ConsoleSmsBackend:
    def send(self, phone: str, text: str) -> None:
        logger.info("SMS to %s: %s", phone, text)


class MemorySmsBackend:
    """Keeps messages in a list. Used by the tests."""

    outbox: list[tuple[str, str]] = []

    def send(self, phone: str, text: str) -> None:
        self.outbox.append((phone, text))


class EskizSmsBackend:
    """Eskiz.uz (notify.eskiz.uz). Needs ESKIZ_EMAIL and ESKIZ_PASSWORD in .env.

    Eskiz sends only texts that match a template approved in its cabinet, so SMS_CODE_TEXT must be
    exactly the approved wording. The sign-in token lives about 30 days; it is kept in the cache and
    taken again when Eskiz refuses it.
    """

    BASE = "https://notify.eskiz.uz/api"
    TOKEN_KEY = "sms:eskiz-token"

    def _post(self, path: str, fields: dict, token: str = "") -> dict:
        request = urllib.request.Request(f"{self.BASE}{path}", data=urllib.parse.urlencode(fields).encode())
        if token:
            request.add_header("Authorization", f"Bearer {token}")
        with urllib.request.urlopen(request, timeout=15) as response:
            return json.load(response)

    def _token(self, fresh: bool = False) -> str:
        token = None if fresh else cache.get(self.TOKEN_KEY)
        if not token:
            answer = self._post("/auth/login", {"email": settings.ESKIZ_EMAIL, "password": settings.ESKIZ_PASSWORD})
            token = answer["data"]["token"]
            cache.set(self.TOKEN_KEY, token, 25 * 24 * 3600)
        return token

    def send(self, phone: str, text: str) -> None:
        fields = {"mobile_phone": phone.lstrip("+"), "message": text, "from": settings.ESKIZ_FROM}
        try:
            try:
                self._post("/message/sms/send", fields, self._token())
            except urllib.error.HTTPError as exc:
                if exc.code != 401:
                    raise
                self._post("/message/sms/send", fields, self._token(fresh=True))  # the token expired
        except (urllib.error.URLError, OSError, KeyError, ValueError) as exc:
            detail = exc.read().decode(errors="replace")[:300] if isinstance(exc, urllib.error.HTTPError) else str(exc)
            logger.error("Eskiz did not send the SMS to %s: %s", phone, detail)
            raise ApiError("sms_failed", "The SMS could not be sent. Try again later.", status.HTTP_503_SERVICE_UNAVAILABLE)


def get_sms_backend():
    return import_string(settings.SMS_BACKEND)()
