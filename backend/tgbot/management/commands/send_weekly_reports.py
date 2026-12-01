from django.core.management.base import BaseCommand

from tgbot import services


class Command(BaseCommand):
    help = "Send each linked parent the family's weekly report on Telegram. Runs on Sunday evening (family-weekly.timer)."

    def handle(self, *args, **options):
        sent, gone, failed = services.send_weekly_reports()
        self.stdout.write(f"reports sent: {sent}, chats gone: {gone}, failed: {failed}")
