from django.db import migrations

from words.builtin import sync


class Migration(migrations.Migration):
    """Birga's own English and Russian word lists (words/builtin.py)."""

    dependencies = [
        ("words", "0001_initial"),
    ]

    operations = [
        migrations.RunPython(sync, migrations.RunPython.noop),
    ]
