# Harakatli oʻyinlar: three more games in the same tables.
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
]


class Migration(migrations.Migration):
    dependencies = [
        ("games", "0001_initial"),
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
