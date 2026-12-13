import django.db.models.deletion
from django.db import migrations, models

import common.ids
import languages.models

LANGUAGES = [("en", "Ingliz tili"), ("ru", "Rus tili")]


class Migration(migrations.Migration):

    initial = True

    dependencies = [
        ("families", "0004_child_body"),
    ]

    operations = [
        migrations.CreateModel(
            name="LanguageSettings",
            fields=[
                ("id", models.UUIDField(default=common.ids.uuid7, editable=False, primary_key=True, serialize=False)),
                ("created_at", models.DateTimeField(auto_now_add=True)),
                ("updated_at", models.DateTimeField(auto_now=True)),
                ("enabled", models.BooleanField(default=True)),
                ("daily_points", models.PositiveSmallIntegerField(default=10, help_text="Most points a day from lessons. 0 = lessons give none.")),
                ("languages", models.JSONField(default=languages.models.default_languages, help_text='The languages the child learns: ["en"], ["en", "ru"]...')),
                ("child", models.OneToOneField(on_delete=django.db.models.deletion.CASCADE, related_name="language_settings", to="families.child")),
            ],
            options={
                "verbose_name_plural": "language settings",
            },
        ),
        migrations.CreateModel(
            name="LessonResult",
            fields=[
                ("id", models.UUIDField(default=common.ids.uuid7, editable=False, primary_key=True, serialize=False)),
                ("created_at", models.DateTimeField(auto_now_add=True)),
                ("updated_at", models.DateTimeField(auto_now=True)),
                ("client_id", models.UUIDField(help_text="Made by the phone, so a lesson sent twice counts once.")),
                ("lang", models.CharField(choices=LANGUAGES, max_length=2)),
                ("lesson", models.CharField(help_text="The lesson's key in the app: en-be, ru-eto...", max_length=40)),
                ("correct", models.PositiveSmallIntegerField()),
                ("total", models.PositiveSmallIntegerField()),
                ("seconds", models.PositiveIntegerField()),
                ("done_at", models.DateTimeField()),
                ("for_date", models.DateField(help_text="The family's day the lesson was done.")),
                ("passed", models.BooleanField(default=False, help_text="8 of 10 or more right, not too fast.")),
                ("points", models.PositiveSmallIntegerField(default=0)),
                ("too_fast", models.BooleanField(default=False, help_text="Finished faster than a person can: no points, not passed.")),
                ("child", models.ForeignKey(on_delete=django.db.models.deletion.CASCADE, related_name="lesson_results", to="families.child")),
            ],
            options={
                "ordering": ["-done_at"],
                "indexes": [
                    models.Index(fields=["child", "for_date"], name="lang_result_child_date"),
                    models.Index(fields=["child", "lesson"], name="lang_result_child_lesson"),
                ],
                "constraints": [models.UniqueConstraint(fields=("child", "client_id"), name="one_lesson_per_client_id")],
            },
        ),
    ]
