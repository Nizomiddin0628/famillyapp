# Every group has its teachers' code now (0003): the field becomes required and unique.
from django.db import migrations, models


class Migration(migrations.Migration):
    dependencies = [
        ("kinder", "0003_group_staff_code"),
    ]

    operations = [
        migrations.AlterField(
            model_name="group",
            name="staff_code",
            field=models.CharField(
                help_text="A second teacher joins with it. Never the parents' code: whoever has it sees every child of the group.",
                max_length=8,
                unique=True,
            ),
        ),
    ]
