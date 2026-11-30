from datetime import timedelta

from django.conf import settings
from django.core.management.base import BaseCommand
from django.utils import timezone

from accounts.models import AuthSession, PhoneCode
from activity.models import Alert, DeviceDailyUsage, LocationPoint
from common.batch import delete_in_batches
from families.models import Device, FamilyInvite, PairingCode
from families.services import pending_cutoff
from tasks import photos
from tasks.models import TaskSubmission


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
            "invites closed": FamilyInvite.objects.filter(closed_at__isnull=True, expires_at__lte=now).update(
                closed_at=now, updated_at=now
            ),
            "old invites deleted": delete_in_batches(FamilyInvite.objects.filter(closed_at__lt=now - timedelta(days=30))),
            "old alerts deleted": delete_in_batches(
                Alert.objects.filter(created_at__lt=now - timedelta(days=settings.ALERT_RETENTION_DAYS))
            ),
            "task photos deleted": self.delete_old_photos(now),
            "unused photo files deleted": photos.sweep_old_files(now),
        }
        for name, count in results.items():
            self.stdout.write(f"{name}: {count}")

    @staticmethod
    def delete_old_photos(now, size: int = 1000) -> int:
        """Photos are kept 7 days after the hand-in; the hand-in itself stays (without the photo)."""
        cutoff = now - timedelta(days=settings.TASK_PHOTO_RETENTION_DAYS)
        old = TaskSubmission.objects.filter(submitted_at__lt=cutoff).exclude(photo_key="")
        total = 0
        while True:
            batch = list(old.values_list("pk", "photo_key")[:size])
            if not batch:
                return total
            for _pk, key in batch:
                photos.delete(key)
            TaskSubmission.objects.filter(pk__in=[pk for pk, _key in batch]).update(photo_key="", updated_at=now)
            total += len(batch)
