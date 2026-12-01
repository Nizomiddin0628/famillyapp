"""Talking to the Telegram Bot API. Without TELEGRAM_BOT_TOKEN messages only go to the server log."""
import json
import logging
import urllib.error
import urllib.request

from django.conf import settings

log = logging.getLogger("tgbot")


class TelegramError(Exception):
    def __init__(self, status: int, description: str, retry_after: int = 0):
        super().__init__(f"{status}: {description}")
        self.status = status
        self.description = description
        self.retry_after = retry_after  # seconds Telegram asks us to wait (status 429)

    @property
    def chat_is_gone(self) -> bool:
        """The user blocked the bot, deleted the chat or the account. Any other refusal (a text
        Telegram cannot parse, too many messages) says nothing about the chat."""
        text = self.description.lower()
        return self.status == 403 or (self.status == 400 and "chat not found" in text)


def call(method: str, payload: dict) -> dict:
    if not settings.TELEGRAM_BOT_TOKEN:
        log.info("telegram %s (no bot token): %s", method, payload)
        return {}
    url = f"https://api.telegram.org/bot{settings.TELEGRAM_BOT_TOKEN}/{method}"
    request = urllib.request.Request(url, data=json.dumps(payload).encode(), headers={"Content-Type": "application/json"})
    try:
        with urllib.request.urlopen(request, timeout=15) as response:
            return json.load(response).get("result", {})
    except urllib.error.HTTPError as exc:
        try:
            answer = json.load(exc)
        except ValueError:
            answer = {}
        if not isinstance(answer, dict):
            answer = {}
        retry_after = (answer.get("parameters") or {}).get("retry_after") or 0
        raise TelegramError(exc.code, str(answer.get("description", "")), int(retry_after)) from exc


def send_message(chat_id, text: str) -> bool:
    """Send HTML text. False when the chat is gone (the user blocked the bot or deleted the chat)."""
    try:
        call("sendMessage", {"chat_id": chat_id, "text": text[:4000], "parse_mode": "HTML", "disable_web_page_preview": True})
        return True
    except TelegramError as exc:
        if exc.chat_is_gone:
            return False
        raise


def notify_staff(text: str) -> None:
    """A message to the team's own chat (TELEGRAM_ALERT_CHAT_ID). Never raises."""
    if not settings.TELEGRAM_ALERT_CHAT_ID:
        return
    try:
        send_message(settings.TELEGRAM_ALERT_CHAT_ID, text)
    except Exception:  # noqa: BLE001 - an alert must never break the request that raised it
        log.warning("could not send a staff alert to Telegram", exc_info=True)
