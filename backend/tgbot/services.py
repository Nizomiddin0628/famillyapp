"""Linking a parent's Telegram, the bot's answers, and the weekly report."""
import html
import logging
import secrets
import time
from concurrent.futures import ThreadPoolExecutor
from datetime import date, timedelta

from django.conf import settings
from django.core.cache import cache
from django.db import transaction
from django.db.models import Sum
from rest_framework import status

from accounts.models import User
from common.dates import day_bounds, family_today
from config.errors import ApiError
from families.models import Family

from . import client
from .models import TelegramLink
from .texts import t

LINK_SECONDS = 600
# Telegram lets a bot send about 30 messages a second; staying well under it avoids refusals.
REPORT_PAUSE_SECONDS = 0.05
MAX_RETRY_WAIT_SECONDS = 30

log = logging.getLogger("tgbot")
_pool = ThreadPoolExecutor(max_workers=2, thread_name_prefix="tg-sos")


def link_url(user) -> str:
    """A t.me link with a one-time code. Opening it and pressing Start links the chat to this user."""
    if not settings.TELEGRAM_BOT_USERNAME:
        raise ApiError("telegram_not_configured", "The Telegram bot is not set up yet.", status.HTTP_503_SERVICE_UNAVAILABLE)
    code = secrets.token_urlsafe(16)
    cache.set(f"tg-link:{code}", str(user.pk), LINK_SECONDS)
    return f"https://t.me/{settings.TELEGRAM_BOT_USERNAME}?start={code}"


def handle_update(update: dict) -> None:
    """One update from the webhook. Only private text messages matter: /start <code> and /stop."""
    message = update.get("message") or {}
    chat = message.get("chat") or {}
    text = (message.get("text") or "").strip()
    if chat.get("type") != "private" or not text.startswith("/"):
        return
    chat_id = chat["id"]
    sender = message.get("from") or {}
    lang = (sender.get("language_code") or "uz")[:2]
    command, _, argument = text.partition(" ")
    command = command.split("@")[0].lower()

    if command == "/start" and argument:
        user_id = cache.get(f"tg-link:{argument.strip()}")
        user = User.objects.filter(pk=user_id, is_active=True).first() if user_id else None
        if user is None:
            client.send_message(chat_id, t("bad_code", lang))
            return
        cache.delete(f"tg-link:{argument.strip()}")
        TelegramLink.objects.filter(chat_id=chat_id).exclude(user=user).delete()  # this chat belonged to another account
        TelegramLink.objects.update_or_create(
            user=user, defaults={"chat_id": chat_id, "username": (sender.get("username") or "")[:64], "weekly_report": True}
        )
        client.send_message(chat_id, t("linked", user.language))
    elif command == "/start":
        client.send_message(chat_id, t("hello", lang))
    elif command == "/stop":
        link = TelegramLink.objects.filter(chat_id=chat_id).select_related("user").first()
        if link is not None:
            link.weekly_report = False
            link.save(update_fields=["weekly_report", "updated_at"])
            lang = link.user.language
        client.send_message(chat_id, t("stopped", lang))


# --- Weekly report ---------------------------------------------------------------------------


def _duration(seconds: int, lang: str) -> str:
    minutes = seconds // 60
    if minutes >= 60:
        return t("hours", lang).format(h=minutes // 60, m=minutes % 60)
    return t("minutes", lang).format(m=minutes)


def family_report(family: Family, lang: str, today: date | None = None) -> str:
    from activity.models import Alert, DeviceDailyUsage
    from rewards.models import Reward
    from tasks import services as tasks

    today = today or family_today(family)
    monday = tasks.week_start(today)
    sunday = monday + timedelta(days=6)
    start, _ = day_bounds(family, monday)
    _, end = day_bounds(family, sunday)
    week = tasks.family_week(family, monday)
    e = html.escape
    lines = [f"<b>{t('report_title', lang)}: {e(family.name)}</b>", f"{monday:%d.%m} – {sunday:%d.%m.%Y}"]

    for row in week["children"]:
        child = row["child"]
        lines += ["", f"<b>{e(child.name)}</b>"]
        tasks_line = f"{row['done']} / {row['due']}" if row["due"] else t("no_tasks", lang)
        lines.append(f"✅ {t('tasks', lang)}: {tasks_line}")
        lines.append(f"⭐ {t('points', lang)}: +{row['points_earned']} ({t('total', lang)} {child.points_balance})")
        reached = Reward.objects.filter(child=child, reached_at__gte=start, reached_at__lt=end).values_list("title", flat=True)
        if reached:
            lines.append(f"🎁 {t('rewards', lang)}: {e(', '.join(reached))}")
        per_day = (
            DeviceDailyUsage.objects.filter(child=child, date__range=(monday, sunday))
            .values("date")
            .annotate(total=Sum("total_seconds"))
        )
        days = [d["total"] for d in per_day]
        if days:
            lines.append(f"📱 {t('screen', lang)} {_duration(sum(days) // len(days), lang)}")
        sos = Alert.objects.filter(child=child, kind=Alert.Kind.SOS, created_at__gte=start, created_at__lt=end).count()
        if sos:
            lines.append(f"🆘 {t('sos', lang)}: {sos} {t('times', lang)}")

    adults = [a for a in week["adults"] if a["due"]]
    if adults:
        lines += ["", f"<b>{t('adults', lang)}</b>"]
        lines += [f"{e(a['full_name'] or '—')}: {a['done']} / {a['due']}" for a in adults]
    return "\n".join(lines)


def sos_text(child_name: str, lang: str, latitude=None, longitude=None) -> str:
    lines = [t("sos_pressed", lang).format(child=html.escape(child_name))]
    if latitude is not None and longitude is not None:
        lines.append(t("sos_where", lang).format(url=f"https://maps.google.com/?q={latitude},{longitude}"))
    else:
        lines.append(t("sos_no_place", lang))
    lines.append(t("sos_call", lang))
    return "\n".join(lines)


def _send_sos(messages: list) -> None:
    for chat_id, text in messages:
        try:
            client.send_message(chat_id, text)
        except Exception:  # one chat's trouble must not stop the others
            log.exception("SOS not sent to chat %s", chat_id)


def sos(child, latitude=None, longitude=None) -> None:
    """An SOS goes also to every adult of the family who linked Telegram (whether or not they get
    the weekly report): a second way in, which works before push is set up and when a phone's push
    is late. Sent after the request, in the background."""
    if not settings.TELEGRAM_BOT_TOKEN:
        return
    links = TelegramLink.objects.filter(user__is_active=True, user__memberships__family_id=child.family_id).select_related("user").distinct()
    messages = [(link.chat_id, sos_text(child.name, link.user.language, latitude, longitude)) for link in links]
    if not messages:
        return
    if settings.PUSH_SYNC:
        transaction.on_commit(lambda: _send_sos(messages))
    else:
        transaction.on_commit(lambda: _pool.submit(_send_sos, messages))


def _send_report(chat_id, text: str) -> bool:
    """Send one report; when Telegram says "too many messages", wait as long as it asks and try once more."""
    try:
        return client.send_message(chat_id, text)
    except client.TelegramError as exc:
        if exc.status != 429:
            raise
        time.sleep(min(max(exc.retry_after, 1), MAX_RETRY_WAIT_SECONDS))
        return client.send_message(chat_id, text)


def send_weekly_reports() -> tuple[int, int, int]:
    """Send every linked parent the report of each of their families.

    Returns (sent, chats gone, failed). One parent's failure (Telegram is unreachable or refuses
    the message) is logged and the run goes on, so the others still get their reports.
    """
    sent = gone = failed = 0
    links = TelegramLink.objects.filter(weekly_report=True, user__is_active=True).select_related("user")
    for link in links.iterator():
        try:
            families = Family.objects.filter(memberships__user=link.user).prefetch_related("children")
            for family in families:
                if not family.children.exists():
                    continue
                if _send_report(link.chat_id, family_report(family, link.user.language)):
                    sent += 1
                    time.sleep(REPORT_PAUSE_SECONDS)
                else:
                    gone += 1
                    link.delete()  # the parent blocked the bot
                    break
        except Exception:
            failed += 1
            log.exception("weekly report not sent to chat %s", link.chat_id)
    return sent, gone, failed
