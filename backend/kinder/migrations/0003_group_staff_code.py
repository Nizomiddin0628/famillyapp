# The teachers' own code: a second teacher joins with it. Until now the parents' code let anyone
# in as a teacher, and a teacher sees every child of the group.
# Two steps: the codes are made here, the next migration makes the field unique (PostgreSQL does
# not alter a table in the transaction that has just changed its rows).
import secrets

from django.db import migrations, models

LETTERS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"


def fill(apps, schema_editor):
    Group = apps.get_model("kinder", "Group")
    taken = set()
    for group in Group.objects.all():
        code = "".join(secrets.choice(LETTERS) for _ in range(8))
        while code in taken:
            code = "".join(secrets.choice(LETTERS) for _ in range(8))
        taken.add(code)
        group.staff_code = code
        group.save(update_fields=["staff_code"])


class Migration(migrations.Migration):
    dependencies = [
        ("kinder", "0002_homework_answers"),
    ]

    operations = [
        migrations.AddField(
            model_name="group",
            name="staff_code",
            field=models.CharField(max_length=8, null=True),
        ),
        migrations.RunPython(fill, migrations.RunPython.noop),
    ]
