from rest_framework import serializers

from .focus import TOPIC_KEYS
from .models import Grade, Homework


class SubjectSerializer(serializers.Serializer):
    id = serializers.UUIDField()
    name = serializers.CharField()
    average = serializers.FloatField(allow_null=True, help_text="Average mark of the last 90 days; null without marks.")
    grades = serializers.IntegerField(help_text="Marks in the last 90 days.")
    mark = serializers.IntegerField(allow_null=True, help_text="The parents' own mark for how the child does, 2 to 5.")
    low_interest = serializers.BooleanField(help_text="The parents say the child is not interested.")
    topic = serializers.CharField(help_text="What the subject is about: math, physics, ... or other.")
    level = serializers.FloatField(help_text="2 to 5: the parents' mark, else the average, else 4.5; one lower when not interested.")
    share = serializers.IntegerField(help_text="Percent of the video lessons for this subject; weaker subjects get more.")


class TimetableLessonSerializer(serializers.Serializer):
    weekday = serializers.IntegerField(min_value=1, max_value=6, help_text="1 Monday ... 6 Saturday.")
    position = serializers.IntegerField(min_value=1, max_value=10, help_text="Which lesson of the day, from 1.")
    subject = serializers.UUIDField()


class HomeworkSerializer(serializers.ModelSerializer):
    subject = serializers.UUIDField(source="subject_id")
    from_class = serializers.CharField(read_only=True, help_text="The group's name when the teacher gave it to the class.")

    class Meta:
        model = Homework
        fields = ["id", "subject", "due_date", "text", "done", "done_at", "by_child", "from_class"]


class GradeSerializer(serializers.ModelSerializer):
    subject = serializers.UUIDField(source="subject_id")

    class Meta:
        model = Grade
        fields = ["id", "subject", "date", "value", "note", "by_child"]


class DiarySerializer(serializers.Serializer):
    today = serializers.DateField(help_text="The family's today.")
    subjects = SubjectSerializer(many=True)
    timetable = TimetableLessonSerializer(many=True)
    homework = HomeworkSerializer(many=True, help_text="Due from a week ago on, the soonest first.")
    grades = GradeSerializer(many=True, help_text="The last 30 days, the newest first.")


class NewSubjectSerializer(serializers.Serializer):
    name = serializers.CharField(max_length=60)


class SubjectChangeSerializer(serializers.Serializer):
    name = serializers.CharField(max_length=60, required=False)
    mark = serializers.IntegerField(min_value=2, max_value=5, required=False, allow_null=True, help_text="null = the average of the marks.")
    low_interest = serializers.BooleanField(required=False)
    topic = serializers.ChoiceField(choices=TOPIC_KEYS, required=False, allow_blank=True, help_text="Empty = from the name.")


class FocusSerializer(serializers.Serializer):
    subject = serializers.UUIDField()
    name = serializers.CharField()
    topic = serializers.CharField()
    level = serializers.FloatField()
    share = serializers.IntegerField(help_text="Percent of the videos.")


class VideoSerializer(serializers.Serializer):
    id = serializers.CharField(help_text="The YouTube video's id.")
    title = serializers.CharField()
    channel = serializers.CharField()
    subject = serializers.UUIDField()
    subject_name = serializers.CharField()
    topic = serializers.CharField()


class VideosSerializer(serializers.Serializer):
    focus = FocusSerializer(many=True, help_text="The subjects, the biggest share first.")
    videos = VideoSerializer(many=True, help_text="The day's videos, mixed, the weakest subject first.")
    searching = serializers.BooleanField(help_text="The server searches YouTube; false = only the videos the parents allowed.")
    school_class = serializers.IntegerField(allow_null=True, source="class", help_text="The class the search is for, from the birth year.")


class HideVideoSerializer(serializers.Serializer):
    video = serializers.RegexField(r"^[A-Za-z0-9_-]{6,16}$")
    title = serializers.CharField(max_length=200, required=False, allow_blank=True, default="")
    hidden = serializers.BooleanField(default=True)


class HiddenVideoSerializer(serializers.Serializer):
    video = serializers.CharField()
    title = serializers.CharField()


class TimetableSerializer(serializers.Serializer):
    lessons = TimetableLessonSerializer(many=True, max_length=60)


class NewHomeworkSerializer(serializers.Serializer):
    subject = serializers.UUIDField()
    due_date = serializers.DateField()
    text = serializers.CharField(max_length=500)


class HomeworkChangeSerializer(serializers.Serializer):
    done = serializers.BooleanField(required=False)
    text = serializers.CharField(max_length=500, required=False)
    due_date = serializers.DateField(required=False)


class NewGradeSerializer(serializers.Serializer):
    subject = serializers.UUIDField()
    date = serializers.DateField()
    value = serializers.IntegerField(min_value=1, max_value=5)
    note = serializers.CharField(max_length=200, required=False, allow_blank=True, default="")


class DeviceHomeworkSerializer(NewHomeworkSerializer):
    id = serializers.UUIDField(help_text="Made by the phone; sent again, it is saved once.")


class DeviceGradeSerializer(NewGradeSerializer):
    id = serializers.UUIDField(help_text="Made by the phone; sent again, it is saved once.")


class DeviceDoneSerializer(serializers.Serializer):
    homework = serializers.UUIDField()
    done = serializers.BooleanField()
