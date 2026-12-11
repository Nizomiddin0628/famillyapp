import django.db.models.deletion
from django.db import migrations, models

import common.ids


class Migration(migrations.Migration):

    initial = True

    dependencies = [
        ("families", "0001_initial"),
    ]

    operations = [
        migrations.CreateModel(
            name="Medicine",
            fields=[
                ("id", models.UUIDField(default=common.ids.uuid7, editable=False, primary_key=True, serialize=False)),
                ("created_at", models.DateTimeField(auto_now_add=True)),
                ("updated_at", models.DateTimeField(auto_now=True)),
                ("name", models.CharField(max_length=80)),
                ("dose", models.CharField(blank=True, help_text="How much at a time: 1 tabletka, 5 ml.", max_length=60)),
                ("times", models.JSONField(default=list, help_text='Times of the day, family time: ["08:00", "20:00"].')),
                ("start_date", models.DateField()),
                ("end_date", models.DateField(blank=True, help_text="The last day. Empty = until stopped.", null=True)),
                ("note", models.CharField(blank=True, help_text="After a meal, with water...", max_length=200)),
                ("stopped_at", models.DateTimeField(blank=True, help_text="Stopped by a parent: no more reminders.", null=True)),
                ("child", models.ForeignKey(on_delete=django.db.models.deletion.CASCADE, related_name="medicines", to="families.child")),
            ],
            options={
                "ordering": ["name", "created_at"],
            },
        ),
        migrations.CreateModel(
            name="Appointment",
            fields=[
                ("id", models.UUIDField(default=common.ids.uuid7, editable=False, primary_key=True, serialize=False)),
                ("created_at", models.DateTimeField(auto_now_add=True)),
                ("updated_at", models.DateTimeField(auto_now=True)),
                ("kind", models.CharField(choices=[("doctor", "Doctor's visit"), ("vaccine", "Vaccine")], default="doctor", max_length=8)),
                ("title", models.CharField(help_text="Pediatr, Qizamiqqa qarshi emlash...", max_length=100)),
                ("place", models.CharField(blank=True, max_length=120)),
                ("at", models.DateTimeField()),
                ("note", models.CharField(blank=True, max_length=300)),
                ("done_at", models.DateTimeField(blank=True, help_text="It happened: a vaccine is now on the record.", null=True)),
                ("day_notice_at", models.DateTimeField(blank=True, null=True)),
                ("hour_notice_at", models.DateTimeField(blank=True, null=True)),
                ("child", models.ForeignKey(on_delete=django.db.models.deletion.CASCADE, related_name="appointments", to="families.child")),
            ],
            options={
                "ordering": ["at"],
                "indexes": [models.Index(fields=["child", "at"], name="care_appt_child_at")],
            },
        ),
        migrations.CreateModel(
            name="DoseLog",
            fields=[
                ("id", models.UUIDField(default=common.ids.uuid7, editable=False, primary_key=True, serialize=False)),
                ("created_at", models.DateTimeField(auto_now_add=True)),
                ("updated_at", models.DateTimeField(auto_now=True)),
                ("date", models.DateField()),
                ("time", models.CharField(max_length=5)),
                ("taken_at", models.DateTimeField(blank=True, null=True)),
                ("by", models.CharField(blank=True, choices=[("child", "The child, on the phone"), ("parent", "Given by an adult")], max_length=8)),
                ("late_notified_at", models.DateTimeField(blank=True, help_text="The parents were told it was not taken.", null=True)),
                ("child", models.ForeignKey(on_delete=django.db.models.deletion.CASCADE, related_name="doses", to="families.child")),
                ("medicine", models.ForeignKey(on_delete=django.db.models.deletion.CASCADE, related_name="doses", to="care.medicine")),
            ],
            options={
                "ordering": ["date", "time"],
                "indexes": [models.Index(fields=["child", "date"], name="care_dose_child_date")],
                "constraints": [models.UniqueConstraint(fields=("medicine", "date", "time"), name="one_dose_log")],
            },
        ),
    ]
