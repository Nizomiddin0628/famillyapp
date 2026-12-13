# Xavfsiz zonalar (the family's places, with who is there) and two new kinds of alert:
# a child came to or left a zone, and "Meni olib keting".
import django.db.models.deletion
from django.conf import settings
from django.db import migrations, models

import common.ids


class Migration(migrations.Migration):
    dependencies = [
        ("activity", "0003_one_point_per_moment"),
        ("families", "0001_initial"),
        migrations.swappable_dependency(settings.AUTH_USER_MODEL),
    ]

    operations = [
        migrations.AlterField(
            model_name="alert",
            name="kind",
            field=models.CharField(
                choices=[
                    ("sos", "SOS button"),
                    ("device_silent", "Phone went silent"),
                    ("device_back", "Phone is back"),
                    ("protection_off", "A permission was removed"),
                    ("uninstall_attempt", "Tried to remove the app"),
                    ("zone_enter", "Came to a place"),
                    ("zone_exit", "Left a place"),
                    ("pickup", "Asks to be picked up"),
                ],
                max_length=20,
            ),
        ),
        migrations.CreateModel(
            name="Zone",
            fields=[
                ("id", models.UUIDField(default=common.ids.uuid7, editable=False, primary_key=True, serialize=False)),
                ("created_at", models.DateTimeField(auto_now_add=True)),
                ("updated_at", models.DateTimeField(auto_now=True)),
                ("name", models.CharField(max_length=60)),
                ("latitude", models.DecimalField(decimal_places=6, max_digits=9)),
                ("longitude", models.DecimalField(decimal_places=6, max_digits=9)),
                ("radius_m", models.PositiveIntegerField(default=200)),
                ("created_by", models.ForeignKey(blank=True, null=True, on_delete=django.db.models.deletion.SET_NULL, related_name="+", to=settings.AUTH_USER_MODEL)),
                ("family", models.ForeignKey(on_delete=django.db.models.deletion.CASCADE, related_name="zones", to="families.family")),
            ],
            options={"ordering": ["created_at"]},
        ),
        migrations.CreateModel(
            name="ZonePresence",
            fields=[
                ("id", models.UUIDField(default=common.ids.uuid7, editable=False, primary_key=True, serialize=False)),
                ("created_at", models.DateTimeField(auto_now_add=True)),
                ("updated_at", models.DateTimeField(auto_now=True)),
                ("inside", models.BooleanField()),
                ("changed_at", models.DateTimeField()),
                ("child", models.ForeignKey(on_delete=django.db.models.deletion.CASCADE, related_name="+", to="families.child")),
                ("zone", models.ForeignKey(on_delete=django.db.models.deletion.CASCADE, related_name="presences", to="activity.zone")),
            ],
            options={
                "constraints": [models.UniqueConstraint(fields=("zone", "child"), name="one_presence_per_zone_and_child")],
            },
        ),
    ]
