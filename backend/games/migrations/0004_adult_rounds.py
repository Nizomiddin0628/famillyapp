# Parents and grandparents play the family game too: their rounds, for the family board only.
import django.db.models.deletion
from django.conf import settings
from django.db import migrations, models

import common.ids

CHOICES = [
    ("count", "Tez hisob"),
    ("next", "Davomini top"),
    ("odd", "Ortiqchasini top"),
    ("memory", "Yodda tut"),
    ("colors", "Rang va soʻz"),
    ("compare", "Qaysi biri katta"),
    ("hands", "Qoʻl bilan javob"),
    ("simon", "Aytganimni qil"),
    ("voice", "Ogʻzaki hisob"),
    ("clock", "Soatni oʻqi"),
    ("money", "Pul sanash"),
    ("arrows", "Strelkalar"),
    ("sudoku", "Kichik sudoku"),
    ("binary", "Ikki rang"),
    ("path", "Raqamli yoʻl"),
    ("pairs", "Juftini top"),
    ("runner", "Yoʻlak poygasi"),
    ("freeze", "Toʻxta-yur"),
]


class Migration(migrations.Migration):
    dependencies = [
        ("families", "0004_child_body"),
        ("games", "0003_more_games"),
        migrations.swappable_dependency(settings.AUTH_USER_MODEL),
    ]

    operations = [
        migrations.CreateModel(
            name="AdultRound",
            fields=[
                ("id", models.UUIDField(default=common.ids.uuid7, editable=False, primary_key=True, serialize=False)),
                ("created_at", models.DateTimeField(auto_now_add=True)),
                ("updated_at", models.DateTimeField(auto_now=True)),
                ("client_id", models.UUIDField(help_text="Made by the phone, so a round sent twice counts once.")),
                ("game", models.CharField(choices=CHOICES, max_length=8)),
                ("level", models.PositiveSmallIntegerField()),
                ("correct", models.PositiveSmallIntegerField()),
                ("total", models.PositiveSmallIntegerField()),
                ("seconds", models.PositiveIntegerField()),
                ("played_at", models.DateTimeField()),
                ("for_date", models.DateField(help_text="The family's day the round was played.")),
                ("score", models.PositiveSmallIntegerField(default=0, help_text="Points by the children's rules, for the board only.")),
                ("too_fast", models.BooleanField(default=False)),
                ("family", models.ForeignKey(on_delete=django.db.models.deletion.CASCADE, related_name="adult_game_rounds", to="families.family")),
                ("user", models.ForeignKey(on_delete=django.db.models.deletion.CASCADE, related_name="adult_game_rounds", to=settings.AUTH_USER_MODEL)),
            ],
            options={
                "ordering": ["-played_at"],
                "indexes": [models.Index(fields=["family", "for_date"], name="games_adult_family_date")],
                "constraints": [models.UniqueConstraint(fields=("user", "client_id"), name="one_adult_round_per_client_id")],
            },
        ),
    ]
