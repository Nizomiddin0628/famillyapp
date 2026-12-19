# The parents' own mark and "not interested" for a subject, its topic, and video lessons they hid.
import django.db.models.deletion
from django.db import migrations, models

import common.ids


class Migration(migrations.Migration):
    dependencies = [
        ("diary", "0002_homework_assigned"),
        ("families", "0004_child_body"),
    ]

    operations = [
        migrations.AddField(
            model_name="subject",
            name="mark",
            field=models.PositiveSmallIntegerField(
                blank=True, null=True, help_text="The parents' own mark for how the child does, 2 to 5; empty = the average of the marks."
            ),
        ),
        migrations.AddField(
            model_name="subject",
            name="low_interest",
            field=models.BooleanField(default=False, help_text="The parents say the child is not interested: one mark lower."),
        ),
        migrations.AddField(
            model_name="subject",
            name="topic",
            field=models.CharField(blank=True, max_length=12, help_text="What the subject is about (diary.focus.TOPICS); empty = from the name."),
        ),
        migrations.CreateModel(
            name="HiddenVideo",
            fields=[
                ("id", models.UUIDField(default=common.ids.uuid7, editable=False, primary_key=True, serialize=False)),
                ("created_at", models.DateTimeField(auto_now_add=True)),
                ("updated_at", models.DateTimeField(auto_now=True)),
                ("video", models.CharField(max_length=16, help_text="The YouTube video's id.")),
                ("title", models.CharField(blank=True, max_length=200)),
                ("child", models.ForeignKey(on_delete=django.db.models.deletion.CASCADE, related_name="hidden_videos", to="families.child")),
            ],
            options={
                "constraints": [models.UniqueConstraint(fields=("child", "video"), name="one_hidden_video")],
            },
        ),
    ]
