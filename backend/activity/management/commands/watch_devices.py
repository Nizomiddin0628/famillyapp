from datetime import timedelta

from django.conf import settings
from django.core.management.base import BaseCommand
from django.utils import timezone

from activity import alerts
from activity.models import Alert
from families.models import Device
from push import services as push


class Command(BaseCommand):
    help = (
        "Tell the parents when a child's phone has been silent for DEVICE_SILENT_MINUTES "
        "(the app was stopped, removed or lost its connection). Runs every 5 minutes (family-watch.timer)."
    )

    def handle(self, *args, **options):
        now = timezone.now()
        minutes = settings.DEVICE_SILENT_MINUTES
        quiet = Device.objects.filter(
            status=Device.Status.ACTIVE,
            last_seen_at__lt=now - timedelta(minutes=minutes),
            silent_alerted_at__isnull=True,
            powered_off_at__isnull=True,
        ).select_related("child")
        count = 0
        for device in quiet[:5000]:
            # Claim the phone first, so two runs at once never alert twice.
            if not Device.objects.filter(pk=device.pk, silent_alerted_at__isnull=True).update(silent_alerted_at=now):
                continue
            silent_for = int((now - device.last_seen_at).total_seconds() // 60)
            alerts.raise_alert(
                device.child,
                Alert.Kind.DEVICE_SILENT,
                device=device,
                data={"last_seen_at": device.last_seen_at.isoformat(), "battery_percent": device.battery_percent},
                params={"minutes": silent_for},
            )
            count += 1
        # A quiet ping to each connected phone now and then: Firebase answers that a token is dead
        # once Birga was removed, and push._send_now tells the parents (app_removed).
        pinged = 0
        hours = settings.DEVICE_PING_HOURS
        for device in Device.objects.filter(status=Device.Status.ACTIVE).exclude(fcm_token="").select_related("child")[:5000]:
            if alerts.first_in(f"ping:{device.pk}", hours * 3600):
                push.notify_device(device, "ping")
                pinged += 1
        push.wait_for_sending()
        self.stdout.write(f"silent phones reported: {count}; phones pinged: {pinged}")
