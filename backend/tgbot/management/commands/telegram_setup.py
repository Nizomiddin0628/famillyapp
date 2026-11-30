from django.conf import settings
from django.core.management.base import BaseCommand, CommandError

from tgbot import client


class Command(BaseCommand):
    help = "Point the Telegram bot at this server (run once after setting the bot token in .env)."

    def handle(self, *args, **options):
        if not (settings.TELEGRAM_BOT_TOKEN and settings.TELEGRAM_WEBHOOK_SECRET and settings.PUBLIC_URL):
            raise CommandError("Set TELEGRAM_BOT_TOKEN, TELEGRAM_WEBHOOK_SECRET and PUBLIC_URL in .env first.")
        url = f"{settings.PUBLIC_URL.rstrip('/')}/api/v1/telegram/webhook/{settings.TELEGRAM_WEBHOOK_SECRET}/"
        client.call(
            "setWebhook",
            {"url": url, "secret_token": settings.TELEGRAM_WEBHOOK_SECRET, "allowed_updates": ["message"]},
        )
        me = client.call("getMe", {})
        self.stdout.write(f"Bot @{me.get('username')} now sends its messages to {settings.PUBLIC_URL}")
