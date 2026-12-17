# Three more games in the same tables: two tap games (Tartib bilan bos, Yulduz ushla) and a camera
# game (Pufaklarni yor). Only the list of codes changes; no row is touched.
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
    ("order", "Tartib bilan bos"),
    ("catch", "Yulduz ushla"),
    ("bubbles", "Pufaklarni yor"),
]


class Migration(migrations.Migration):
    dependencies = [
        ("games", "0005_hidden_games"),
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
        migrations.AlterField(
            model_name="adultround",
            name="game",
            field=models.CharField(choices=CHOICES, max_length=8),
        ),
    ]
