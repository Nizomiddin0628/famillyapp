from rest_framework import serializers

from .models import Grade, Homework


class SubjectSerializer(serializers.Serializer):
    id = serializers.UUIDField()
    name = serializers.CharField()
    average = serializers.FloatField(allow_null=True, help_text="Average mark of the last 90 days; null without marks.")
    grades = serializers.IntegerField(help_text="Marks in the last 90 days.")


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
