"""Talking to the Telegram Bot API. Without TELEGRAM_BOT_TOKEN messages only go to the server log."""
import json
import logging
import urllib.error
import urllib.request

from django.conf import settings

log = logging.getLogger("tgbot")


class TelegramError(Exception):
    def __init__(self, status: int, description: str):
        super().__init__(f"{status}: {description}")
        self.status = status
        self.description = description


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
            description = json.load(exc).get("description", "")
        except ValueError:
            description = ""
        raise TelegramError(exc.code, description) from exc


def send_message(chat_id, text: str) -> bool:
    """Send HTML text. False when the chat is gone (the user blocked the bot or deleted the chat)."""
    try:
        call("sendMessage", {"chat_id": chat_id, "text": text[:4000], "parse_mode": "HTML", "disable_web_page_preview": True})
        return True
    except TelegramError as exc:
        if exc.status in (400, 403):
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
