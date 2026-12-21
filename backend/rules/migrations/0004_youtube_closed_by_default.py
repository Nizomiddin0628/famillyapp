"""The YouTube app is closed for every child from now on (see ScreenRule.youtube_filter); the
families so far are test families, so theirs is closed too. The parents can open it again."""
from django.db import migrations, models


def close_youtube(apps, schema_editor):
    # A new version, so the phones fetch the rule again (they keep the one they have until then).
    apps.get_model("rules", "ScreenRule").objects.filter(youtube_filter=False).update(
        youtube_filter=True, version=models.F("version") + 1
    )


class Migration(migrations.Migration):
    dependencies = [("rules", "0003_safe_web_and_app_limits")]

    operations = [
        migrations.AlterField(
            model_name="screenrule",
            name="youtube_filter",
            field=models.BooleanField(
                default=True, help_text="The YouTube app is closed; the child watches only the allowed videos, inside Birga."
            ),
        ),
        migrations.RunPython(close_youtube, migrations.RunPython.noop),
    ]
