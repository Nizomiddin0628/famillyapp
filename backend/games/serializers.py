from rest_framework import serializers

from .models import Game, GameRound, GameSettings
from .services import MAX_LEVEL


class ProgressSerializer(serializers.Serializer):
    game = serializers.ChoiceField(choices=Game.choices)
    level = serializers.IntegerField(help_text="1 to 10.")
    rounds = serializers.IntegerField()
    passed = serializers.IntegerField(help_text="Rounds with 7 of 10 or more right.")
    correct = serializers.IntegerField()
    answered = serializers.IntegerField()
    last_played_at = serializers.DateTimeField(allow_null=True)


class ChallengeSerializer(serializers.Serializer):
    game = serializers.ChoiceField(choices=Game.choices, help_text="Kunning oʻyini: the same game for the whole family today.")
    date = serializers.DateField()
    bonus = serializers.IntegerField(help_text="Extra points for the first good round of it today.")
    done = serializers.BooleanField(help_text="This child already had a good round of it today.")


class FamilyPlaceSerializer(serializers.Serializer):
    child_id = serializers.UUIDField(allow_null=True, help_text="Empty for an adult.")
    user_id = serializers.UUIDField(allow_null=True, help_text="The adult, for a parent or grandparent who played.")
    adult = serializers.BooleanField()
    name = serializers.CharField()
    avatar = serializers.CharField()
    me = serializers.BooleanField(help_text="The child (or adult) this answer is for.")
    rank = serializers.IntegerField(help_text="1 is first; equal results share a place.")
    week_points = serializers.IntegerField(help_text="Points from games since Monday.")
    week_rounds = serializers.IntegerField(help_text="Good rounds since Monday.")
    streak = serializers.IntegerField(help_text="Days in a row with a good round.")
    challenge_percent = serializers.IntegerField(allow_null=True, help_text="Best share right in today's family game.")
    challenge_seconds = serializers.IntegerField(allow_null=True)


class DeviceGamesSerializer(serializers.Serializer):
    enabled = serializers.BooleanField(help_text="false = the parents turned the games off.")
    daily_points = serializers.IntegerField(help_text="Most points a day from games.")
    points_today = serializers.IntegerField()
    age = serializers.IntegerField(allow_null=True)
    hidden = serializers.ListField(child=serializers.ChoiceField(choices=Game.choices), help_text="Games the parents closed.")
    progress = ProgressSerializer(many=True)
    challenge = ChallengeSerializer()
    family = FamilyPlaceSerializer(many=True, help_text="Oila reytingi: the family's children, best first.")


class DaySerializer(serializers.Serializer):
    date = serializers.DateField()
    rounds = serializers.IntegerField()
    correct = serializers.IntegerField()
    total = serializers.IntegerField()
    points = serializers.IntegerField()
    minutes = serializers.IntegerField()


class RoundSerializer(serializers.ModelSerializer):
    class Meta:
        model = GameRound
        fields = ["id", "game", "level", "correct", "total", "seconds", "played_at", "for_date", "points", "too_fast"]


class GamesSerializer(DeviceGamesSerializer):
    days = DaySerializer(many=True, help_text="The last 7 days, today first.")
    recent = RoundSerializer(many=True, help_text="The last 20 rounds.")


class GameSettingsSerializer(serializers.ModelSerializer):
    class Meta:
        model = GameSettings
        fields = ["enabled", "daily_points", "hidden"]
        extra_kwargs = {"daily_points": {"min_value": 0, "max_value": 100}}

    hidden = serializers.ListField(
        child=serializers.ChoiceField(choices=Game.choices), required=False, max_length=len(Game.choices),
        help_text="Games the child does not see. Empty = all games.",
    )

    def validate_hidden(self, value):
        return sorted(set(value))


class NewRoundSerializer(serializers.Serializer):
    id = serializers.UUIDField(help_text="Made by the phone; the same round sent again counts once.")
    game = serializers.ChoiceField(choices=Game.choices)
    level = serializers.IntegerField(min_value=1, max_value=MAX_LEVEL)
    correct = serializers.IntegerField(min_value=0)
    total = serializers.IntegerField(min_value=1, max_value=20)
    seconds = serializers.IntegerField(min_value=0, max_value=3600)
    played_at = serializers.DateTimeField(help_text="When the round ended.")

    def validate(self, data):
        if data["correct"] > data["total"]:
            raise serializers.ValidationError({"correct": "More right answers than questions."}, code="invalid")
        return data


class RoundResultSerializer(serializers.Serializer):
    points = serializers.IntegerField(help_text="Points this round earned, the bonus included.")
    bonus = serializers.IntegerField(help_text="Of those, the bonus for today's family game.")
    points_today = serializers.IntegerField()
    level = serializers.IntegerField(help_text="The child's level in this game now.")
    balance = serializers.IntegerField(help_text="The child's points now.")


class AdultLevelSerializer(serializers.Serializer):
    game = serializers.ChoiceField(choices=Game.choices)
    level = serializers.IntegerField()


class AdultGamesSerializer(serializers.Serializer):
    challenge = ChallengeSerializer()
    family = FamilyPlaceSerializer(many=True, help_text="Oila reytingi: children and adults, best first.")
    levels = AdultLevelSerializer(many=True, help_text="The adult's level in each game of the family game.")
    points_today = serializers.IntegerField(help_text="The adult's board points today (at most 20).")


class AdultRoundResultSerializer(serializers.Serializer):
    points = serializers.IntegerField(help_text="Board points this round earned, the bonus included.")
    bonus = serializers.IntegerField()
    points_today = serializers.IntegerField()
    level = serializers.IntegerField(help_text="The adult's level in this game now.")
