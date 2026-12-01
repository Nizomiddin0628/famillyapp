from django.db import migrations, models
from django.db.models import Count


def drop_repeated_points(apps, schema_editor):
    """Before 0.5.3 a phone that sent the same points twice stored them twice; keep the first of each.

    PostgreSQL has no MIN() for UUIDs, so each repeated group is read in id order instead.
    """
    LocationPoint = apps.get_model("activity", "LocationPoint")
    repeated = (
        LocationPoint.objects.values("device_id", "recorded_at")
        .annotate(n=Count("id"))
        .filter(n__gt=1)
        .order_by()
    )
    for row in list(repeated):
        same = LocationPoint.objects.filter(device_id=row["device_id"], recorded_at=row["recorded_at"])
        ids = list(same.order_by("id").values_list("id", flat=True))
        LocationPoint.objects.filter(id__in=ids[1:]).delete()


class Migration(migrations.Migration):
    dependencies = [
        ("activity", "0002_alerts"),
    ]

    operations = [
        migrations.RunPython(drop_repeated_points, migrations.RunPython.noop),
        migrations.AddConstraint(
            model_name="locationpoint",
            constraint=models.UniqueConstraint(fields=("device", "recorded_at"), name="one_point_per_device_moment"),
        ),
    ]
