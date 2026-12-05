from django.core.management.base import BaseCommand

from kinder import services


class Command(BaseCommand):
    help = "SMS teachers the notes a parent asked to have SMSed if unseen for 15 minutes (every 5 minutes, family-watch)."

    def handle(self, *args, **options):
        sent = services.remind()
        if sent:
            self.stdout.write(f"kinder: {sent} reminder SMS sent")
