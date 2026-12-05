from django.core.management.base import BaseCommand

from families import demo


class Command(BaseCommand):
    help = (
        "Make the test family (Sinov oilasi): a parent and a grandmother who sign in with fixed codes, "
        "two children with a week of data. See families/demo.py."
    )

    def add_arguments(self, parser):
        parser.add_argument("--reset", action="store_true", help="Delete the test family and make it anew (today's dates).")

    def handle(self, *args, reset=False, **options):
        family, created = demo.build(reset=reset)
        if created:
            self.stdout.write(f"{demo.FAMILY_NAME} is ready: two children, tasks, points, rewards and a week of steps.")
        else:
            self.stdout.write(f"{demo.FAMILY_NAME} is already there (made {family.created_at:%Y-%m-%d}); --reset makes it anew.")
        self.stdout.write(f"  Parent:      {demo.PARENT_PHONE}")
        self.stdout.write(f"  Grandmother: {demo.GUARDIAN_PHONE} (view only)")
        self.stdout.write(f"  Teacher:     {demo.TEACHER_PHONE} (group «Quyoshcha», Laylo is in it)")
        self.stdout.write("  The child part: in the app, Sinov rejimi, connect this phone as Ali.")
