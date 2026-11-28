from datetime import timedelta

from django.conf import settings
from django.core.management.base import BaseCommand
from django.utils import timezone

from accounts.models import AuthSession, PhoneCode
from activity.models import DeviceDailyUsage, LocationPoint
from common.batch import delete_in_batches
from families.models import Device, PairingCode
from families.services import pending_cutoff


class Command(BaseCommand):
    help = "Delete or close records that are no longer needed. The server runs it every hour (family-cleanup.timer)."

    def handle(self, *args, **options):
        now = timezone.now()
        results = {
            "sign-in codes deleted": delete_in_batches(PhoneCode.objects.filter(created_at__lt=now - timedelta(days=1))),
            "pairing codes closed": PairingCode.objects.filter(closed_at__isnull=True, expires_at__lte=now).update(
                closed_at=now, updated_at=now
            ),
            "old pairing codes deleted": delete_in_batches(PairingCode.objects.filter(closed_at__lt=now - timedelta(days=30))),
            "unapproved phones refused": Device.objects.filter(
                status=Device.Status.PENDING, created_at__lt=pending_cutoff()
            ).update(status=Device.Status.REVOKED, revoked_at=now, updated_at=now),
            "old locations deleted": delete_in_batches(
                LocationPoint.objects.filter(recorded_at__lt=now - timedelta(days=settings.LOCATION_RETENTION_DAYS))
            ),
            "old usage days deleted": delete_in_batches(
                DeviceDailyUsage.objects.filter(date__lt=(now - timedelta(days=settings.USAGE_RETENTION_DAYS)).date())
            ),
            "unused sign-ins deleted": delete_in_batches(
                AuthSession.objects.filter(last_used_at__lt=now - settings.SIMPLE_JWT["REFRESH_TOKEN_LIFETIME"])
            ),
            "ended sign-ins deleted": delete_in_batches(AuthSession.objects.filter(revoked_at__lt=now - timedelta(days=30))),
        }
        for name, count in results.items():
            self.stdout.write(f"{name}: {count}")
