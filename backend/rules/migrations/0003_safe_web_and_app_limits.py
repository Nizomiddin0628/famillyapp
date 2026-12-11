import common.ids
import django.db.models.deletion
from django.db import migrations, models


class Migration(migrations.Migration):

    dependencies = [
        ("families", "0001_initial"),
        ("rules", "0002_daily_limit_optional"),
    ]

    operations = [
        migrations.AddField(
            model_name="screenrule",
            name="web_filter",
            field=models.BooleanField(
                default=False,
                help_text="Browsers are closed; the child opens only the allowed sites, inside Birga.",
            ),
        ),
        migrations.AddField(
            model_name="screenrule",
            name="youtube_filter",
            field=models.BooleanField(
                default=False,
                help_text="The YouTube app is closed; the child watches only the allowed videos, inside Birga.",
            ),
        ),
        migrations.AddField(
            model_name="screenrule",
            name="study_subject",
            field=models.CharField(
                blank=True,
                help_text="Study time: only the apps, sites and videos of this subject open.",
                max_length=40,
            ),
        ),
        migrations.AddField(
            model_name="screenrule",
            name="study_until",
            field=models.DateTimeField(
                blank=True, help_text="Study time ends at this moment. Empty = off.", null=True
            ),
        ),
        migrations.AlterField(
            model_name="apprule",
            name="mode",
            field=models.CharField(
                choices=[
                    ("normal", "Counts toward the daily limit"),
                    ("blocked", "Never allowed"),
                    ("always", "Always allowed, not counted"),
                    ("limited", "Its own daily limit, also counted"),
                ],
                max_length=8,
            ),
        ),
        migrations.AddField(
            model_name="apprule",
            name="daily_minutes",
            field=models.PositiveSmallIntegerField(blank=True, help_text="Limited apps: minutes a day.", null=True),
        ),
        migrations.AddField(
            model_name="apprule",
            name="subject",
            field=models.CharField(blank=True, help_text="Opens during study time of this subject.", max_length=40),
        ),
        migrations.CreateModel(
            name="AllowedItem",
            fields=[
                (
                    "id",
                    models.UUIDField(
                        default=common.ids.uuid7,
                        editable=False,
                        primary_key=True,
                        serialize=False,
                    ),
                ),
                ("created_at", models.DateTimeField(auto_now_add=True)),
                ("updated_at", models.DateTimeField(auto_now=True)),
                (
                    "kind",
                    models.CharField(
                        choices=[
                            ("site", "Website"),
                            ("video", "YouTube video"),
                            ("playlist", "YouTube playlist"),
                            ("channel", "YouTube channel"),
                        ],
                        max_length=8,
                    ),
                ),
                (
                    "ref",
                    models.CharField(
                        help_text="site: kitob.uz; video: the 11-letter id; playlist: PL...; channel: UC...",
                        max_length=120,
                    ),
                ),
                ("title", models.CharField(blank=True, max_length=120)),
                ("subject", models.CharField(blank=True, max_length=40)),
                (
                    "child",
                    models.ForeignKey(
                        on_delete=django.db.models.deletion.CASCADE,
                        related_name="allowed_items",
                        to="families.child",
                    ),
                ),
            ],
            options={
                "constraints": [
                    models.UniqueConstraint(fields=("child", "kind", "ref"), name="one_allowed_item")
                ],
            },
        ),
    ]
