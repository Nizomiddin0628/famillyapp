import logging
from datetime import timedelta

from django.conf import settings
from django.core.management.base import BaseCommand, CommandError
from django.db.models import Q
from django.utils import timezone

from accounts.models import AuthSession, PhoneCode
from activity.models import Alert, DeviceDailyUsage, LocationPoint
from common.batch import delete_in_batches
from families.models import Device, FamilyInvite, PairingCode
from families.services import pending_cutoff
from kinder.models import Announcement, Attendance, Enrollment, Group, Menu, Note, Reply
from tasks import photos
from tasks.models import TaskSubmission

log = logging.getLogger(__name__)


class Command(BaseCommand):
    help = "Delete or close records that are no longer needed. The server runs it every hour (family-cleanup.timer)."

    def handle(self, *args, **options):
        now = timezone.now()
        kinder_cutoff = now - timedelta(days=settings.KINDER_RETENTION_DAYS)
        kinder_day = kinder_cutoff.date()
        ended_cutoff = now - timedelta(days=settings.ENDED_KINDER_DAYS)
        # Each step stands on its own: when one fails, the others still run, the error goes to the
        # log (and the team's chat), and the command ends with an error so systemd shows the run as failed.
        steps = {
            "sign-in codes deleted": lambda: delete_in_batches(PhoneCode.objects.filter(created_at__lt=now - timedelta(days=1))),
            "pairing codes closed": lambda: PairingCode.objects.filter(closed_at__isnull=True, expires_at__lte=now).update(
                closed_at=now, updated_at=now
            ),
            "old pairing codes deleted": lambda: delete_in_batches(
                PairingCode.objects.filter(closed_at__lt=now - timedelta(days=30))
            ),
            "unapproved phones refused": lambda: Device.objects.filter(
                status=Device.Status.PENDING, created_at__lt=pending_cutoff()
            ).update(status=Device.Status.REVOKED, revoked_at=now, updated_at=now),
            "old locations deleted": lambda: delete_in_batches(
                LocationPoint.objects.filter(recorded_at__lt=now - timedelta(days=settings.LOCATION_RETENTION_DAYS))
            ),
            "old usage days deleted": lambda: delete_in_batches(
                DeviceDailyUsage.objects.filter(date__lt=(now - timedelta(days=settings.USAGE_RETENTION_DAYS)).date())
            ),
            "unused sign-ins deleted": lambda: delete_in_batches(
                AuthSession.objects.filter(last_used_at__lt=now - settings.SIMPLE_JWT["REFRESH_TOKEN_LIFETIME"])
            ),
            "ended sign-ins deleted": lambda: delete_in_batches(
                AuthSession.objects.filter(revoked_at__lt=now - timedelta(days=30))
            ),
            "invites closed": lambda: FamilyInvite.objects.filter(closed_at__isnull=True, expires_at__lte=now).update(
                closed_at=now, updated_at=now
            ),
            "old invites deleted": lambda: delete_in_batches(FamilyInvite.objects.filter(closed_at__lt=now - timedelta(days=30))),
            "old alerts deleted": lambda: delete_in_batches(
                Alert.objects.filter(created_at__lt=now - timedelta(days=settings.ALERT_RETENTION_DAYS))
            ),
            "old kindergarten notes deleted": lambda: delete_in_batches(
                Note.objects.filter(date__lt=kinder_day).filter(Q(until__isnull=True) | Q(until__lt=kinder_day))
            ),
            "old kindergarten replies deleted": lambda: delete_in_batches(Reply.objects.filter(created_at__lt=kinder_cutoff)),
            "old attendance deleted": lambda: delete_in_batches(Attendance.objects.filter(date__lt=kinder_day)),
            "old menus deleted": lambda: delete_in_batches(Menu.objects.filter(date__lt=kinder_day)),
            "old announcements deleted": lambda: delete_in_batches(Announcement.objects.filter(created_at__lt=kinder_cutoff)),
            "children who left a group deleted": lambda: delete_in_batches(
                Enrollment.objects.filter(status=Enrollment.Status.ENDED, ended_at__lt=ended_cutoff)
            ),
            "closed groups deleted": lambda: delete_in_batches(Group.objects.filter(is_active=False, updated_at__lt=ended_cutoff)),
            "task photos deleted": lambda: self.delete_old_photos(now),
            "unused photo files deleted": lambda: photos.sweep_old_files(now),
        }
        failed = []
        for name, step in steps.items():
            try:
                self.stdout.write(f"{name}: {step()}")
            except Exception:
                log.exception("cleanup step failed: %s", name)
                self.stdout.write(f"{name}: FAILED")
                failed.append(name)
        if failed:
            raise CommandError(f"{len(failed)} cleanup step(s) failed: {', '.join(failed)}")

    @staticmethod
    def delete_old_photos(now, size: int = 1000) -> int:
        """Photos are kept 7 days after the hand-in; the hand-in itself stays (without the photo).

        photos.delete() never raises, so a file that cannot be removed does not hold up the rest:
        its hand-in loses the key all the same, and the sweep of old files takes the file later.
        """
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
