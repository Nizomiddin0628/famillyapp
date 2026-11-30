from datetime import timedelta

from django.core.management.base import BaseCommand
from django.db.models import Q
from django.utils import timezone

from accounts.models import AuthSession
from activity.models import Alert
from billing.models import Subscription
from families.models import Device, Family
from tasks.models import TaskSubmission


class Command(BaseCommand):
    help = "Pilot numbers in one go: active families, task use, and how many children's phones are alive."

    def add_arguments(self, parser):
        parser.add_argument("--days", type=int, default=7, help="Length of the period, counted back from now.")

    def handle(self, *args, days, **options):
        now = timezone.now()
        since = now - timedelta(days=days)
        families = Family.objects.all()
        total = families.count()
        new = families.filter(created_at__gte=since).count()

        with_parent = set(
            AuthSession.objects.filter(last_used_at__gte=since).values_list("user__memberships__family_id", flat=True)
        )
        with_phone = set(
            Device.objects.filter(status=Device.Status.ACTIVE, last_seen_at__gte=since).values_list(
                "child__family_id", flat=True
            )
        )
        active = len((with_parent | with_phone) - {None})
        handed_in = TaskSubmission.objects.filter(submitted_at__gte=since, task__child__isnull=False)
        approved = handed_in.filter(status=TaskSubmission.Status.APPROVED)
        with_tasks = approved.values("task__family_id").distinct().count()

        phones = Device.objects.filter(status=Device.Status.ACTIVE)
        alive = phones.filter(Q(last_seen_at__gte=now - timedelta(hours=24)) | Q(powered_off_at__isnull=False)).count()
        phone_count = phones.count()
        premium = (
            Subscription.objects.filter(status=Subscription.Status.ACTIVE, plan__code="premium", starts_at__lte=now)
            .filter(Q(ends_at__isnull=True) | Q(ends_at__gt=now))
            .values("family_id")
            .distinct()
            .count()
        )
        alerts = Alert.objects.filter(created_at__gte=since)

        def share(part, whole):
            return f"{(100 * part / whole):.0f}%" if whole else "-"

        rows = [
            (f"Families (new in {days} days)", f"{total} ({new})"),
            (f"Active families in {days} days", f"{active} = {share(active, total)}   <- pilot goal: 30%"),
            ("Children's phones alive (24 h)", f"{alive} of {phone_count} = {share(alive, phone_count)}   <- pilot goal: 90%"),
            ("Tasks handed in / approved", f"{handed_in.count()} / {approved.count()}"),
            ("Families with an approved task", f"{with_tasks} = {share(with_tasks, total)}"),
            ("Families on Premium", str(premium)),
            ("SOS / silent-phone alerts", f"{alerts.filter(kind='sos').count()} / {alerts.filter(kind='device_silent').count()}"),
        ]
        width = max(len(label) for label, _ in rows)
        for label, value in rows:
            self.stdout.write(f"{label.ljust(width)}  {value}")
