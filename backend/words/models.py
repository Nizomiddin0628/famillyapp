"""Soʻz yodlash: the child learns words on their phone, hears them and says them aloud.

Word lists are either Birga's own (child is empty; English and Russian starter lists) or a list the
parents typed for their child. Each word moves through five boxes: a right answer moves it on and
brings it back later (1, 2, 4, 7 and 14 days), a wrong one sends it back to the first box. A word
answered right in the fifth box is learned and comes back once a month.
"""
from django.db import models

from common.models import BaseModel


class WordList(BaseModel):
    child = models.ForeignKey(
        "families.Child", on_delete=models.CASCADE, null=True, blank=True, related_name="word_lists",
        help_text="Empty for Birga's own lists; the child for a list their parents made.",
    )
    key = models.SlugField(max_length=40, blank=True, help_text="Birga's own lists only: a fixed name (en-animals).")
    title = models.CharField(max_length=80)
    lang = models.CharField(max_length=8, help_text="The language of the words: en, ru, uz, de...")
    min_age = models.PositiveSmallIntegerField(null=True, blank=True)
    max_age = models.PositiveSmallIntegerField(null=True, blank=True)
    position = models.PositiveSmallIntegerField(default=0)

    class Meta:
        ordering = ["position", "created_at"]

    def __str__(self):
        return self.title


class Word(BaseModel):
    word_list = models.ForeignKey(WordList, on_delete=models.CASCADE, related_name="words")
    text = models.CharField(max_length=80)
    meaning = models.CharField(max_length=160, help_text="In Uzbek for Birga's lists; as the parents typed it for theirs.")
    meanings = models.JSONField(default=dict, blank=True, help_text='The meaning in other languages: {"ru": "...", "en": "..."}.')
    position = models.PositiveSmallIntegerField(default=0)

    class Meta:
        ordering = ["position", "created_at"]

    def __str__(self):
        return f"{self.text} – {self.meaning}"


class WordSettings(BaseModel):
    """The parents' choices. A child with no row has the defaults (two of Birga's lists for the age)."""

    child = models.OneToOneField("families.Child", on_delete=models.CASCADE, related_name="word_settings")
    enabled = models.BooleanField(default=True)
    daily_points = models.PositiveSmallIntegerField(default=10, help_text="Most points a day from words. 0 = words give none.")
    new_per_day = models.PositiveSmallIntegerField(default=5, help_text="New words a day.")
    lists = models.ManyToManyField(WordList, blank=True, related_name="+", help_text="Birga's lists the child learns.")

    class Meta:
        verbose_name_plural = "word settings"


class WordState(BaseModel):
    """Where one word stands for one child."""

    child = models.ForeignKey("families.Child", on_delete=models.CASCADE, related_name="word_states")
    word = models.ForeignKey(Word, on_delete=models.CASCADE, related_name="states")
    box = models.PositiveSmallIntegerField(default=1)
    due_on = models.DateField()
    right = models.PositiveIntegerField(default=0)
    wrong = models.PositiveIntegerField(default=0)
    first_seen_on = models.DateField()
    last_seen_on = models.DateField()
    learned_at = models.DateTimeField(null=True, blank=True)

    class Meta:
        constraints = [models.UniqueConstraint(fields=["child", "word"], name="one_state_per_word")]
        indexes = [models.Index(fields=["child", "due_on"], name="words_state_child_due")]

    def __str__(self):
        return f"{self.word} box {self.box}"


class WordReview(BaseModel):
    class Way(models.TextChoices):
        CHOOSE = "choose", "Picked the meaning"
        LISTEN = "listen", "Heard the word and picked it"
        PICK = "pick", "Picked the word for a meaning"
        WRITE = "write", "Wrote the word"
        SAY = "say", "Said the word aloud"

    child = models.ForeignKey("families.Child", on_delete=models.CASCADE, related_name="word_reviews")
    client_id = models.UUIDField(help_text="Made by the phone, so an answer sent twice counts once.")
    word = models.ForeignKey(Word, on_delete=models.CASCADE, related_name="reviews")
    right = models.BooleanField()
    way = models.CharField(max_length=8, choices=Way.choices)
    at = models.DateTimeField()
    for_date = models.DateField(help_text="The family's day of the answer.")
    counted = models.BooleanField(default=False, help_text="The word's first answer of a day it was due: only this one moves it.")
    points = models.PositiveSmallIntegerField(default=0)

    class Meta:
        ordering = ["-at"]
        constraints = [models.UniqueConstraint(fields=["child", "client_id"], name="one_review_per_client_id")]
        indexes = [models.Index(fields=["child", "for_date"], name="words_review_child_date")]

    def __str__(self):
        return f"{self.word.text} {'right' if self.right else 'wrong'}"
