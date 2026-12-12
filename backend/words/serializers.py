from rest_framework import serializers

from .models import WordList, WordReview, WordSettings
from .services import MAX_WORDS


class WordSerializer(serializers.Serializer):
    id = serializers.UUIDField()
    text = serializers.CharField()
    meaning = serializers.CharField(help_text="In Uzbek for Birga's lists; as typed for the parents' lists.")
    meanings = serializers.DictField(child=serializers.CharField(), help_text='Other languages: {"ru": "...", "en": "..."}.')
    lang = serializers.CharField(help_text="The language of the word: en, ru...")
    list = serializers.CharField(help_text="The list's title.")
    box = serializers.IntegerField(help_text="0 = new, 1 to 5 = the box it is in.")
    new = serializers.BooleanField()
    learned = serializers.BooleanField()


class ExtraWordSerializer(serializers.Serializer):
    id = serializers.UUIDField()
    text = serializers.CharField()
    meaning = serializers.CharField()
    meanings = serializers.DictField(child=serializers.CharField())
    lang = serializers.CharField()


class DeviceWordsSerializer(serializers.Serializer):
    enabled = serializers.BooleanField(help_text="false = the parents turned words off.")
    daily_points = serializers.IntegerField()
    new_per_day = serializers.IntegerField()
    points_today = serializers.IntegerField()
    learned = serializers.IntegerField()
    learning = serializers.IntegerField()
    words = WordSerializer(many=True, help_text="Today's words: the ones due, then the new ones.")
    extra = ExtraWordSerializer(many=True, help_text="Other words of the same lists, for the wrong choices.")


class ListWordSerializer(serializers.Serializer):
    id = serializers.UUIDField(read_only=True)
    text = serializers.CharField(max_length=80)
    meaning = serializers.CharField(max_length=160)


class ListSerializer(serializers.Serializer):
    id = serializers.UUIDField()
    title = serializers.CharField()
    lang = serializers.CharField()
    own = serializers.BooleanField(help_text="true = the parents made it.")
    on = serializers.BooleanField(help_text="Whether the child learns it.")
    min_age = serializers.IntegerField(allow_null=True)
    max_age = serializers.IntegerField(allow_null=True)
    words_count = serializers.IntegerField()
    learned = serializers.IntegerField()
    started = serializers.IntegerField(help_text="Words of this list the child has met.")


class OwnListSerializer(ListSerializer):
    words = ListWordSerializer(many=True)


class DaySerializer(serializers.Serializer):
    date = serializers.DateField()
    answers = serializers.IntegerField(help_text="Answers that moved a word.")
    right = serializers.IntegerField()
    points = serializers.IntegerField()
    new_words = serializers.IntegerField()


class HardWordSerializer(serializers.Serializer):
    text = serializers.CharField()
    meaning = serializers.CharField()
    wrong = serializers.IntegerField()
    right = serializers.IntegerField()
    box = serializers.IntegerField()


class WordsSerializer(serializers.Serializer):
    enabled = serializers.BooleanField()
    daily_points = serializers.IntegerField()
    new_per_day = serializers.IntegerField()
    points_today = serializers.IntegerField()
    age = serializers.IntegerField(allow_null=True)
    learned = serializers.IntegerField()
    learning = serializers.IntegerField()
    due_today = serializers.IntegerField()
    builtin = ListSerializer(many=True, help_text="Birga's own lists.")
    own = OwnListSerializer(many=True, help_text="The lists the parents made for this child.")
    days = DaySerializer(many=True, help_text="The last 7 days, today first.")
    hard = HardWordSerializer(many=True, help_text="Up to 5 words the child gets wrong most.")


class WordSettingsSerializer(serializers.ModelSerializer):
    lists = serializers.PrimaryKeyRelatedField(
        many=True, required=False, queryset=WordList.objects.filter(child=None), help_text="Birga's lists the child learns."
    )

    class Meta:
        model = WordSettings
        fields = ["enabled", "daily_points", "new_per_day", "lists"]
        extra_kwargs = {
            "daily_points": {"min_value": 0, "max_value": 100},
            "new_per_day": {"min_value": 1, "max_value": 30},
        }


class NewListSerializer(serializers.Serializer):
    title = serializers.CharField(max_length=80)
    lang = serializers.RegexField(r"^[a-z]{2,3}$", max_length=8, help_text="The language of the words: en, ru, de...")
    words = ListWordSerializer(many=True, max_length=MAX_WORDS)


class ChangeListSerializer(NewListSerializer):
    title = serializers.CharField(max_length=80, required=False)
    lang = serializers.RegexField(r"^[a-z]{2,3}$", max_length=8, required=False)
    words = ListWordSerializer(many=True, max_length=MAX_WORDS, required=False)


class NewReviewSerializer(serializers.Serializer):
    id = serializers.UUIDField(help_text="Made by the phone; the same answer sent again counts once.")
    word = serializers.UUIDField()
    right = serializers.BooleanField()
    way = serializers.ChoiceField(choices=WordReview.Way.choices)
    at = serializers.DateTimeField(help_text="When the child answered.")


class ReviewResultSerializer(serializers.Serializer):
    points = serializers.IntegerField(help_text="Points this answer earned.")
    points_today = serializers.IntegerField()
    counted = serializers.BooleanField(help_text="false = the word was answered already today, or is not due.")
    box = serializers.IntegerField()
    learned = serializers.BooleanField()
    balance = serializers.IntegerField()
