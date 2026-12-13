# Nine more games in the same tables: three quick ones, four boards and two moving games.
from django.db import migrations, models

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
        ("games", "0002_moving_games"),
    ]

    operations = [
        migrations.AlterField(
            model_name="gameprogress",
            name="game",
            field=models.CharField(choices=CHOICES, max_length=8),
        ),
        migrations.AlterField(
            model_name="gameround",
            name="game",
            field=models.CharField(choices=CHOICES, max_length=8),
        ),
    ]
