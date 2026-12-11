from django.core.management.base import BaseCommand

from care import services


class Command(BaseCommand):
    help = "Tell parents about doses not taken and doctor's visits or vaccines coming up. Run every few minutes."

    def handle(self, *args, **options):
        sent = services.remind()
        self.stdout.write(f"care reminders: {sent}")
