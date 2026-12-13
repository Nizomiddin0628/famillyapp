import django.db.models.deletion
from django.db import migrations, models

import common.ids


def base():
    return [
        ("id", models.UUIDField(default=common.ids.uuid7, editable=False, primary_key=True, serialize=False)),
        ("created_at", models.DateTimeField(auto_now_add=True)),
        ("updated_at", models.DateTimeField(auto_now=True)),
    ]


class Migration(migrations.Migration):

    initial = True

    dependencies = [
        ("families", "0004_child_body"),
    ]

    operations = [
        migrations.CreateModel(
            name="Subject",
            fields=base() + [
                ("name", models.CharField(max_length=60)),
                ("child", models.ForeignKey(on_delete=django.db.models.deletion.CASCADE, related_name="subjects", to="families.child")),
            ],
            options={
                "ordering": ["name"],
                "constraints": [models.UniqueConstraint(fields=("child", "name"), name="one_subject_name_per_child")],
            },
        ),
        migrations.CreateModel(
            name="TimetableLesson",
            fields=base() + [
                ("weekday", models.PositiveSmallIntegerField(help_text="1 Monday ... 6 Saturday.")),
                ("position", models.PositiveSmallIntegerField(help_text="Which lesson of the day, from 1.")),
                ("child", models.ForeignKey(on_delete=django.db.models.deletion.CASCADE, related_name="timetable", to="families.child")),
                ("subject", models.ForeignKey(on_delete=django.db.models.deletion.CASCADE, related_name="lessons", to="diary.subject")),
            ],
            options={
                "ordering": ["weekday", "position"],
                "constraints": [models.UniqueConstraint(fields=("child", "weekday", "position"), name="one_lesson_per_place")],
            },
        ),
        migrations.CreateModel(
            name="Homework",
            fields=base() + [
                ("due_date", models.DateField(help_text="The day it is due at school.")),
                ("text", models.CharField(max_length=500)),
                ("done", models.BooleanField(default=False)),
                ("done_at", models.DateTimeField(blank=True, null=True)),
                ("by_child", models.BooleanField(default=False, help_text="The child wrote it down.")),
                ("client_id", models.UUIDField(blank=True, help_text="Made by the phone, so it is saved once.", null=True)),
                ("child", models.ForeignKey(on_delete=django.db.models.deletion.CASCADE, related_name="homework", to="families.child")),
                ("subject", models.ForeignKey(on_delete=django.db.models.deletion.CASCADE, related_name="homework", to="diary.subject")),
            ],
            options={
                "ordering": ["due_date", "created_at"],
                "indexes": [models.Index(fields=["child", "due_date"], name="homework_child_due")],
                "constraints": [models.UniqueConstraint(fields=("child", "client_id"), name="one_homework_per_client_id")],
            },
        ),
        migrations.CreateModel(
            name="Grade",
            fields=base() + [
                ("date", models.DateField()),
                ("value", models.PositiveSmallIntegerField(help_text="1 to 5.")),
                ("note", models.CharField(blank=True, help_text="What it was for: a test, homework...", max_length=200)),
                ("by_child", models.BooleanField(default=False, help_text="The child added it.")),
                ("client_id", models.UUIDField(blank=True, help_text="Made by the phone, so it is saved once.", null=True)),
                ("child", models.ForeignKey(on_delete=django.db.models.deletion.CASCADE, related_name="grades", to="families.child")),
                ("subject", models.ForeignKey(on_delete=django.db.models.deletion.CASCADE, related_name="grades", to="diary.subject")),
            ],
            options={
                "ordering": ["-date", "-created_at"],
                "indexes": [models.Index(fields=["child", "date"], name="grade_child_date")],
                "constraints": [models.UniqueConstraint(fields=("child", "client_id"), name="one_grade_per_client_id")],
            },
        ),
    ]
