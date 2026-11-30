"""Where push messages go. Chosen by PUSH_BACKEND in .env, like the SMS backend.

- ConsoleBackend (default): writes each message to the server log. Enough until Firebase is set up.
- MemoryBackend: keeps messages in a list, for tests.
- FcmBackend: Firebase Cloud Messaging, HTTP v1 API, signed with a service-account key file.
"""
import json
import logging
import threading
import time
import urllib.error
import urllib.parse
import urllib.request
from dataclasses import dataclass, field

import jwt
from django.conf import settings
from django.core.cache import cache
from django.utils.module_loading import import_string

log = logging.getLogger("push")


@dataclass
class Message:
    token: str
    data: dict = field(default_factory=dict)  # always sent; the app acts on data["kind"]
    title: str = ""  # with a title the phone shows a notification even when the app is closed
    body: str = ""
    high_priority: bool = False
    channel: str = ""  # Android notification channel (the app creates "alerts", "tasks", "sos")


class ConsoleBackend:
    def send(self, messages: list[Message]) -> list[str]:
        for m in messages:
            log.info("push to %s…: %s %s %s", m.token[:12], m.data.get("kind"), m.title, m.body)
        return []


class MemoryBackend:
    outbox: list[Message] = []

    def send(self, messages: list[Message]) -> list[str]:
        MemoryBackend.outbox.extend(messages)
        return [m.token for m in messages if m.token.startswith("invalid")]


class FcmBackend:
    """Firebase HTTP v1. FCM_CREDENTIALS_FILE is the JSON key of a service account of the project."""

    SCOPE = "https://www.googleapis.com/auth/firebase.messaging"
    _lock = threading.Lock()

    def __init__(self):
        with open(settings.FCM_CREDENTIALS_FILE, encoding="utf-8") as f:
            self.key = json.load(f)
        self.url = f"https://fcm.googleapis.com/v1/projects/{self.key['project_id']}/messages:send"

    def _access_token(self) -> str:
        cache_key = f"push:fcm-token:{self.key['client_email']}"
        token = cache.get(cache_key)
        if token:
            return token
        with self._lock:
            now = int(time.time())
            assertion = jwt.encode(
                {
                    "iss": self.key["client_email"],
                    "scope": self.SCOPE,
                    "aud": self.key["token_uri"],
                    "iat": now,
                    "exp": now + 3600,
                },
                self.key["private_key"],
                algorithm="RS256",
            )
            body = urllib.parse.urlencode(
                {"grant_type": "urn:ietf:params:oauth:grant-type:jwt-bearer", "assertion": assertion}
            ).encode()
            with urllib.request.urlopen(self.key["token_uri"], data=body, timeout=10) as response:
                token = json.load(response)["access_token"]
            cache.set(cache_key, token, 50 * 60)  # Google's token lives 60 minutes
            return token

    def _payload(self, m: Message) -> dict:
        android = {"priority": "HIGH" if m.high_priority else "NORMAL", "ttl": "3600s"}
        message = {"token": m.token, "data": {k: str(v) for k, v in m.data.items()}, "android": android}
        if m.title:
            message["notification"] = {"title": m.title, "body": m.body}
            if m.channel:
                android["notification"] = {"channel_id": m.channel}
        return {"message": message}

    def send(self, messages: list[Message]) -> list[str]:
        invalid = []
        headers = {"Authorization": f"Bearer {self._access_token()}", "Content-Type": "application/json"}
        for m in messages:
            request = urllib.request.Request(self.url, data=json.dumps(self._payload(m)).encode(), headers=headers)
            try:
                urllib.request.urlopen(request, timeout=10).close()
            except urllib.error.HTTPError as exc:
                detail = exc.read().decode(errors="replace")
                if exc.code == 404 or "UNREGISTERED" in detail or "registration token is not a valid" in detail:
                    invalid.append(m.token)  # the app was removed or the token replaced
                else:
                    log.warning("FCM refused a message (%s): %s", exc.code, detail[:300])
            except OSError as exc:
                log.warning("FCM not reachable: %s", exc)
        return invalid


def get_backend():
    return import_string(settings.PUSH_BACKEND)()
