from django.db import migrations, models


class Migration(migrations.Migration):

    dependencies = [
        ("rewards", "0003_point_entry_words"),
    ]

    operations = [
        migrations.AlterField(
            model_name="pointentry",
            name="reason",
            field=models.CharField(
                choices=[
                    ("task", "Task approved"),
                    ("reward", "Spent on a reward"),
                    ("adjustment", "Changed by a parent"),
                    ("game", "Brain game round"),
                    ("words", "Word practice"),
                    ("lesson", "Language lesson"),
                ],
                max_length=10,
            ),
        ),
        migrations.AlterField(
            model_name="pointentry",
            name="note",
            field=models.CharField(
                blank=True,
                help_text="For a game round: the game's code (count, memory...). For word practice: the word. For a lesson: its key.",
                max_length=120,
            ),
        ),
    ]
