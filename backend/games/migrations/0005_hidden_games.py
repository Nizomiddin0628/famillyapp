# The parents may close single games for a child (the rest stay open).
from django.db import migrations, models


class Migration(migrations.Migration):

    dependencies = [
        ("games", "0004_adult_rounds"),
    ]

    operations = [
        migrations.AddField(
            model_name="gamesettings",
            name="hidden",
            field=models.JSONField(blank=True, default=list, help_text="Games the parents closed for this child (codes of Game)."),
        ),
    ]
