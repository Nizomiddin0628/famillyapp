# Homework the teacher gave the whole class: each child's copy points to it.
import django.db.models.deletion
from django.db import migrations, models


class Migration(migrations.Migration):
    dependencies = [
        ("diary", "0001_initial"),
        ("kinder", "0002_homework_answers"),
    ]

    operations = [
        migrations.AddField(
            model_name="homework",
            name="assigned",
            field=models.ForeignKey(
                blank=True, null=True, on_delete=django.db.models.deletion.CASCADE, related_name="copies", to="kinder.grouphomework",
                help_text="The class homework the teacher gave; empty when the family or the child wrote it.",
            ),
        ),
    ]
