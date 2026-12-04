"""The Uzbek names of the ready-made tasks get the right letters: oʻ and gʻ with U+02BB, the tutuq with U+02BC.

Migrations 0003 and 0004 wrote them with the plain apostrophe of the keyboard, and the app shows
these names as they are, next to its own texts that use the right letters.
"""
import re

from django.db import migrations

PLAIN = "'\u2018\u2019`"


def uzbek(text):
    """o' and g' become oʻ and gʻ; any other apostrophe is the tutuq belgisi."""
    text = re.sub(f"([oOgG])[{PLAIN}]", "\\1\u02bb", text)
    return re.sub(f"[{PLAIN}]", "\u02bc", text)


def fix(apps, schema_editor):
    TaskTemplate = apps.get_model("tasks", "TaskTemplate")
    Task = apps.get_model("tasks", "Task")
    for template in TaskTemplate.objects.all():
        old = template.title_uz
        new = uzbek(old)
        if new == old:
            continue
        template.title_uz = new
        template.save(update_fields=["title_uz"])
        # Tasks given from the template keep its name; one the parent renamed is left alone.
        Task.objects.filter(template=template, title=old).update(title=new)


class Migration(migrations.Migration):
    dependencies = [("tasks", "0005_task_exercise")]

    operations = [migrations.RunPython(fix, migrations.RunPython.noop)]
