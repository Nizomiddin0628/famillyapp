"""Aql oʻyinlari: Birga's own short brain games, played on the child's phone.

A round is ten questions (five boards in the memory game). The phone sends each finished round;
the server keeps the child's level in each game, gives points for a round that went well (up to the
parents' daily limit) and keeps the rounds so the parents can see how the child is doing.
"""
from django.conf import settings
from django.db import models

from common.models import BaseModel


class Game(models.TextChoices):
    COUNT = "count", "Tez hisob"
    NEXT = "next", "Davomini top"
    ODD = "odd", "Ortiqchasini top"
    MEMORY = "memory", "Yodda tut"
    COLORS = "colors", "Rang va soʻz"
    COMPARE = "compare", "Qaysi biri katta"
    # Harakatli oʻyinlar: the phone's camera sees the child move, or hears the answer.
    HANDS = "hands", "Qoʻl bilan javob"
    SIMON = "simon", "Aytganimni qil"
    VOICE = "voice", "Ogʻzaki hisob"
    # More of the same kind: reading a clock, counting money, where the middle arrow points.
    CLOCK = "clock", "Soatni oʻqi"
    MONEY = "money", "Pul sanash"
    ARROWS = "arrows", "Strelkalar"
    # Jumboqlar: two boards a round; 10 less one for each mistake counts as right.
    SUDOKU = "sudoku", "Kichik sudoku"
    BINARY = "binary", "Ikki rang"
    PATH = "path", "Raqamli yoʻl"
    PAIRS = "pairs", "Juftini top"
    # Two more moving games: run the lanes with the body, and stop when told.
    RUNNER = "runner", "Yoʻlak poygasi"
    FREEZE = "freeze", "Toʻxta-yur"
    # Two quick tap games with a clock in them, and one more camera game: pop bubbles with the hands.
    ORDER = "order", "Tartib bilan bos"
    CATCH = "catch", "Yulduz ushla"
    BUBBLES = "bubbles", "Pufaklarni yor"
    # Two richer camera games in place of Aytganimni qil and Toʻxta-yur, which stay for the rounds
    # already played: hit the flying stars and get away from the bombs; take the shape of a wall.
    NINJA = "ninja", "Ninja chaqqonligi"
    WALL = "wall", "Shakl devori"


# Games where each step takes longer than a tap: a move in front of the camera, a spoken answer, a board.
SLOW = {
    Game.MEMORY, Game.HANDS, Game.SIMON, Game.VOICE,
    Game.SUDOKU, Game.BINARY, Game.PATH, Game.PAIRS, Game.RUNNER, Game.FREEZE, Game.BUBBLES,
    Game.NINJA, Game.WALL,
}


class GameSettings(BaseModel):
    """The parents' choices. A child with no row has the defaults."""

    child = models.OneToOneField("families.Child", on_delete=models.CASCADE, related_name="game_settings")
    enabled = models.BooleanField(default=True)
    daily_points = models.PositiveSmallIntegerField(default=20, help_text="Most points a day from games. 0 = games give none.")
    hidden = models.JSONField(default=list, blank=True, help_text="Games the parents closed for this child (codes of Game).")

    class Meta:
        verbose_name_plural = "game settings"


class GameProgress(BaseModel):
    """Where the child is in one game. Level 1 to 10; it moves after each round."""

    child = models.ForeignKey("families.Child", on_delete=models.CASCADE, related_name="game_progress")
    game = models.CharField(max_length=8, choices=Game.choices)
    level = models.PositiveSmallIntegerField(default=1)
    rounds = models.PositiveIntegerField(default=0)
    passed = models.PositiveIntegerField(default=0, help_text="Rounds with 7 of 10 or more right.")
    correct = models.PositiveIntegerField(default=0)
    answered = models.PositiveIntegerField(default=0)
    last_played_at = models.DateTimeField(null=True, blank=True)

    class Meta:
        verbose_name_plural = "game progress"
        constraints = [models.UniqueConstraint(fields=["child", "game"], name="one_progress_per_game")]

    def __str__(self):
        return f"{self.child} {self.game} {self.level}"


class GameRound(BaseModel):
    child = models.ForeignKey("families.Child", on_delete=models.CASCADE, related_name="game_rounds")
    client_id = models.UUIDField(help_text="Made by the phone, so a round sent twice counts once.")
    game = models.CharField(max_length=8, choices=Game.choices)
    level = models.PositiveSmallIntegerField()
    correct = models.PositiveSmallIntegerField()
    total = models.PositiveSmallIntegerField()
    seconds = models.PositiveIntegerField()
    played_at = models.DateTimeField()
    for_date = models.DateField(help_text="The family's day the round was played.")
    points = models.PositiveSmallIntegerField(default=0)
    too_fast = models.BooleanField(default=False, help_text="Finished faster than a person can: no points, no level change.")

    class Meta:
        ordering = ["-played_at"]
        constraints = [models.UniqueConstraint(fields=["child", "client_id"], name="one_round_per_client_id")]
        indexes = [models.Index(fields=["child", "for_date"], name="games_round_child_date")]

    def __str__(self):
        return f"{self.game} {self.correct}/{self.total}"


class AdultRound(BaseModel):
    """A round a parent or grandparent played in the parents' app, so the adults are on the family
    board too. It earns nothing to spend: score is what the round would earn a child, for the board."""

    family = models.ForeignKey("families.Family", on_delete=models.CASCADE, related_name="adult_game_rounds")
    user = models.ForeignKey(settings.AUTH_USER_MODEL, on_delete=models.CASCADE, related_name="adult_game_rounds")
    client_id = models.UUIDField(help_text="Made by the phone, so a round sent twice counts once.")
    game = models.CharField(max_length=8, choices=Game.choices)
    level = models.PositiveSmallIntegerField()
    correct = models.PositiveSmallIntegerField()
    total = models.PositiveSmallIntegerField()
    seconds = models.PositiveIntegerField()
    played_at = models.DateTimeField()
    for_date = models.DateField(help_text="The family's day the round was played.")
    score = models.PositiveSmallIntegerField(default=0, help_text="Points by the children's rules, for the board only.")
    too_fast = models.BooleanField(default=False)

    class Meta:
        ordering = ["-played_at"]
        constraints = [models.UniqueConstraint(fields=["user", "client_id"], name="one_adult_round_per_client_id")]
        indexes = [models.Index(fields=["family", "for_date"], name="games_adult_family_date")]

    def __str__(self):
        return f"{self.user} {self.game} {self.correct}/{self.total}"
