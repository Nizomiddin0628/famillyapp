import django.db.models.deletion
from django.db import migrations, models

import common.ids

WAYS = [
    ("choose", "Picked the meaning"),
    ("listen", "Heard the word and picked it"),
    ("pick", "Picked the word for a meaning"),
    ("write", "Wrote the word"),
    ("say", "Said the word aloud"),
]


def base():
    return [
        ("id", models.UUIDField(default=common.ids.uuid7, editable=False, primary_key=True, serialize=False)),
        ("created_at", models.DateTimeField(auto_now_add=True)),
        ("updated_at", models.DateTimeField(auto_now=True)),
    ]


class Migration(migrations.Migration):

    initial = True

    dependencies = [
        ("families", "0004_child_body"),
    ]

    operations = [
        migrations.CreateModel(
            name="WordList",
            fields=base() + [
                ("key", models.SlugField(blank=True, help_text="Birga's own lists only: a fixed name (en-animals).", max_length=40)),
                ("title", models.CharField(max_length=80)),
                ("lang", models.CharField(help_text="The language of the words: en, ru, uz, de...", max_length=8)),
                ("min_age", models.PositiveSmallIntegerField(blank=True, null=True)),
                ("max_age", models.PositiveSmallIntegerField(blank=True, null=True)),
                ("position", models.PositiveSmallIntegerField(default=0)),
                ("child", models.ForeignKey(blank=True, help_text="Empty for Birga's own lists; the child for a list their parents made.", null=True, on_delete=django.db.models.deletion.CASCADE, related_name="word_lists", to="families.child")),
            ],
            options={
                "ordering": ["position", "created_at"],
            },
        ),
        migrations.CreateModel(
            name="Word",
            fields=base() + [
                ("text", models.CharField(max_length=80)),
                ("meaning", models.CharField(help_text="In Uzbek for Birga's lists; as the parents typed it for theirs.", max_length=160)),
                ("meanings", models.JSONField(blank=True, default=dict, help_text='The meaning in other languages: {"ru": "...", "en": "..."}.')),
                ("position", models.PositiveSmallIntegerField(default=0)),
                ("word_list", models.ForeignKey(on_delete=django.db.models.deletion.CASCADE, related_name="words", to="words.wordlist")),
            ],
            options={
                "ordering": ["position", "created_at"],
            },
        ),
        migrations.CreateModel(
            name="WordSettings",
            fields=base() + [
                ("enabled", models.BooleanField(default=True)),
                ("daily_points", models.PositiveSmallIntegerField(default=10, help_text="Most points a day from words. 0 = words give none.")),
                ("new_per_day", models.PositiveSmallIntegerField(default=5, help_text="New words a day.")),
                ("child", models.OneToOneField(on_delete=django.db.models.deletion.CASCADE, related_name="word_settings", to="families.child")),
                ("lists", models.ManyToManyField(blank=True, help_text="Birga's lists the child learns.", related_name="+", to="words.wordlist")),
            ],
            options={
                "verbose_name_plural": "word settings",
            },
        ),
        migrations.CreateModel(
            name="WordState",
            fields=base() + [
                ("box", models.PositiveSmallIntegerField(default=1)),
                ("due_on", models.DateField()),
                ("right", models.PositiveIntegerField(default=0)),
                ("wrong", models.PositiveIntegerField(default=0)),
                ("first_seen_on", models.DateField()),
                ("last_seen_on", models.DateField()),
                ("learned_at", models.DateTimeField(blank=True, null=True)),
                ("child", models.ForeignKey(on_delete=django.db.models.deletion.CASCADE, related_name="word_states", to="families.child")),
                ("word", models.ForeignKey(on_delete=django.db.models.deletion.CASCADE, related_name="states", to="words.word")),
            ],
            options={
                "indexes": [models.Index(fields=["child", "due_on"], name="words_state_child_due")],
                "constraints": [models.UniqueConstraint(fields=("child", "word"), name="one_state_per_word")],
            },
        ),
        migrations.CreateModel(
            name="WordReview",
            fields=base() + [
                ("client_id", models.UUIDField(help_text="Made by the phone, so an answer sent twice counts once.")),
                ("right", models.BooleanField()),
                ("way", models.CharField(choices=WAYS, max_length=8)),
                ("at", models.DateTimeField()),
                ("for_date", models.DateField(help_text="The family's day of the answer.")),
                ("counted", models.BooleanField(default=False, help_text="The word's first answer of a day it was due: only this one moves it.")),
                ("points", models.PositiveSmallIntegerField(default=0)),
                ("child", models.ForeignKey(on_delete=django.db.models.deletion.CASCADE, related_name="word_reviews", to="families.child")),
                ("word", models.ForeignKey(on_delete=django.db.models.deletion.CASCADE, related_name="reviews", to="words.word")),
            ],
            options={
                "ordering": ["-at"],
                "indexes": [models.Index(fields=["child", "for_date"], name="words_review_child_date")],
                "constraints": [models.UniqueConstraint(fields=("child", "client_id"), name="one_review_per_client_id")],
            },
        ),
    ]
