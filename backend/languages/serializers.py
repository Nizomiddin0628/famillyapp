from rest_framework import serializers

from .models import Language, LanguageSettings
from .services import LESSON_KEY


class LessonSerializer(serializers.Serializer):
    lang = serializers.ChoiceField(choices=Language.choices)
    lesson = serializers.CharField(help_text="The lesson's key in the app.")
    tries = serializers.IntegerField()
    best = serializers.IntegerField(help_text="The most right answers in one try.")
    total = serializers.IntegerField(help_text="Questions in the lesson.")
    passed = serializers.BooleanField(help_text="Passed at least once (8 of 10 or more right).")
    last_at = serializers.DateTimeField()


class DeviceLanguagesSerializer(serializers.Serializer):
    enabled = serializers.BooleanField(help_text="false = the parents turned the lessons off.")
    daily_points = serializers.IntegerField(help_text="Most points a day from lessons.")
    languages = serializers.ListField(child=serializers.ChoiceField(choices=Language.choices))
    points_today = serializers.IntegerField()
    lessons = LessonSerializer(many=True, help_text="The lessons the child has done.")


class DaySerializer(serializers.Serializer):
    date = serializers.DateField()
    lessons = serializers.IntegerField()
    passed = serializers.IntegerField()
    points = serializers.IntegerField()
    minutes = serializers.IntegerField()


class LanguagesSerializer(DeviceLanguagesSerializer):
    days = DaySerializer(many=True, help_text="The last 7 days, today first.")


class LanguageSettingsSerializer(serializers.ModelSerializer):
    languages = serializers.ListField(child=serializers.ChoiceField(choices=Language.choices), min_length=1, max_length=len(Language.values))

    class Meta:
        model = LanguageSettings
        fields = ["enabled", "daily_points", "languages"]
        extra_kwargs = {"daily_points": {"min_value": 0, "max_value": 100}}

    def validate_languages(self, value):
        return [lang for lang in Language.values if lang in value]


class NewResultSerializer(serializers.Serializer):
    id = serializers.UUIDField(help_text="Made by the phone; the same lesson sent again counts once.")
    lang = serializers.ChoiceField(choices=Language.choices)
    lesson = serializers.RegexField(LESSON_KEY, max_length=40)
    correct = serializers.IntegerField(min_value=0)
    total = serializers.IntegerField(min_value=1, max_value=30)
    seconds = serializers.IntegerField(min_value=0, max_value=7200)
    done_at = serializers.DateTimeField(help_text="When the lesson ended.")

    def validate(self, data):
        if data["correct"] > data["total"]:
            raise serializers.ValidationError({"correct": "More right answers than questions."}, code="invalid")
        return data


class ResultSerializer(serializers.Serializer):
    points = serializers.IntegerField(help_text="Points this lesson earned.")
    points_today = serializers.IntegerField()
    passed = serializers.BooleanField()
    balance = serializers.IntegerField(help_text="The child's points now.")
