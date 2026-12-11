from django.db import migrations, models


class Migration(migrations.Migration):

    dependencies = [
        ("accounts", "0006_user_notify_kinder"),
    ]

    operations = [
        migrations.AddField(
            model_name="user",
            name="notify_health",
            field=models.BooleanField(default=True, help_text="Medicine not taken, a doctor's visit or vaccine soon."),
        ),
    ]
