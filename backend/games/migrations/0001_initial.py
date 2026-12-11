import django.db.models.deletion
from django.db import migrations, models

import common.ids

GAMES = [
    ("count", "Tez hisob"),
    ("next", "Davomini top"),
    ("odd", "Ortiqchasini top"),
    ("memory", "Yodda tut"),
    ("colors", "Rang va soʻz"),
    ("compare", "Qaysi biri katta"),
]


class Migration(migrations.Migration):

    initial = True

    dependencies = [
        ("families", "0004_child_body"),
    ]

    operations = [
        migrations.CreateModel(
            name="GameSettings",
            fields=[
                ("id", models.UUIDField(default=common.ids.uuid7, editable=False, primary_key=True, serialize=False)),
                ("created_at", models.DateTimeField(auto_now_add=True)),
                ("updated_at", models.DateTimeField(auto_now=True)),
                ("enabled", models.BooleanField(default=True)),
                ("daily_points", models.PositiveSmallIntegerField(default=20, help_text="Most points a day from games. 0 = games give none.")),
                ("child", models.OneToOneField(on_delete=django.db.models.deletion.CASCADE, related_name="game_settings", to="families.child")),
            ],
            options={
                "verbose_name_plural": "game settings",
            },
        ),
        migrations.CreateModel(
            name="GameProgress",
            fields=[
                ("id", models.UUIDField(default=common.ids.uuid7, editable=False, primary_key=True, serialize=False)),
                ("created_at", models.DateTimeField(auto_now_add=True)),
                ("updated_at", models.DateTimeField(auto_now=True)),
                ("game", models.CharField(choices=GAMES, max_length=8)),
                ("level", models.PositiveSmallIntegerField(default=1)),
                ("rounds", models.PositiveIntegerField(default=0)),
                ("passed", models.PositiveIntegerField(default=0, help_text="Rounds with 7 of 10 or more right.")),
                ("correct", models.PositiveIntegerField(default=0)),
                ("answered", models.PositiveIntegerField(default=0)),
                ("last_played_at", models.DateTimeField(blank=True, null=True)),
                ("child", models.ForeignKey(on_delete=django.db.models.deletion.CASCADE, related_name="game_progress", to="families.child")),
            ],
            options={
                "verbose_name_plural": "game progress",
                "constraints": [models.UniqueConstraint(fields=("child", "game"), name="one_progress_per_game")],
            },
        ),
        migrations.CreateModel(
            name="GameRound",
            fields=[
                ("id", models.UUIDField(default=common.ids.uuid7, editable=False, primary_key=True, serialize=False)),
                ("created_at", models.DateTimeField(auto_now_add=True)),
                ("updated_at", models.DateTimeField(auto_now=True)),
                ("client_id", models.UUIDField(help_text="Made by the phone, so a round sent twice counts once.")),
                ("game", models.CharField(choices=GAMES, max_length=8)),
                ("level", models.PositiveSmallIntegerField()),
                ("correct", models.PositiveSmallIntegerField()),
                ("total", models.PositiveSmallIntegerField()),
                ("seconds", models.PositiveIntegerField()),
                ("played_at", models.DateTimeField()),
                ("for_date", models.DateField(help_text="The family's day the round was played.")),
                ("points", models.PositiveSmallIntegerField(default=0)),
                ("too_fast", models.BooleanField(default=False, help_text="Finished faster than a person can: no points, no level change.")),
                ("child", models.ForeignKey(on_delete=django.db.models.deletion.CASCADE, related_name="game_rounds", to="families.child")),
            ],
            options={
                "ordering": ["-played_at"],
                "indexes": [models.Index(fields=["child", "for_date"], name="games_round_child_date")],
                "constraints": [models.UniqueConstraint(fields=("child", "client_id"), name="one_round_per_client_id")],
            },
        ),
    ]
