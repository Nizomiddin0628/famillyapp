"""Server errors to the team's Telegram chat, so a crash is seen within a minute, not next week.

The same error is sent at most once in 10 minutes, and sending happens in a background thread,
so a burst of failing requests neither floods the chat nor slows the API down.
"""
import hashlib
import logging
import threading
import traceback

_local = threading.local()


class TelegramErrorHandler(logging.Handler):
    def emit(self, record: logging.LogRecord) -> None:
        from django.conf import settings

        if getattr(_local, "busy", False) or not (settings.TELEGRAM_BOT_TOKEN and settings.TELEGRAM_ALERT_CHAT_ID):
            return
        if settings.RUNNING_TESTS:
            return
        try:
            _local.busy = True
            text = self._text(record)
            if self._first_time(record):
                threading.Thread(target=self._send, args=(text,), daemon=True).start()
        except Exception:  # logging must never raise
            pass
        finally:
            _local.busy = False

    @staticmethod
    def _first_time(record) -> bool:
        from django.core.cache import cache

        where = f"{record.name}:{record.pathname}:{record.lineno}:{record.getMessage()[:200]}"
        key = "log-alert:" + hashlib.sha1(where.encode()).hexdigest()
        return cache.add(key, 1, 600)

    @staticmethod
    def _text(record) -> str:
        import html

        message = record.getMessage()
        details = ""
        if record.exc_info:
            details = "".join(traceback.format_exception(*record.exc_info))[-2500:]
        return f"⚠️ <b>famillyapp {record.levelname}</b>\n{html.escape(record.name)}: {html.escape(message[:500])}" + (
            f"\n<pre>{html.escape(details)}</pre>" if details else ""
        )

    @staticmethod
    def _send(text: str) -> None:
        from tgbot.client import notify_staff

        _local.busy = True
        notify_staff(text)
