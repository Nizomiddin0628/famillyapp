from rest_framework import serializers


class ParentLessonSummarySerializer(serializers.Serializer):
    key = serializers.CharField()
    title = serializers.CharField()
    intro = serializers.CharField()
    minutes = serializers.IntegerField(help_text="About how long it takes to read.")
    ages = serializers.CharField(help_text="Child ages the lesson is for, like 6-14.")
    free = serializers.BooleanField(help_text="Open on every plan.")
    locked = serializers.BooleanField(help_text="Needs Premium to open.")
    read = serializers.BooleanField(help_text="This adult has marked it read.")


class ParentLessonsSerializer(serializers.Serializer):
    lessons = ParentLessonSummarySerializer(many=True)
    read = serializers.IntegerField(help_text="Lessons this adult has read.")
    total = serializers.IntegerField()
    all_open = serializers.BooleanField(help_text="The family's plan opens every lesson.")


class ParentLessonSerializer(ParentLessonSummarySerializer):
    points = serializers.ListField(child=serializers.CharField())
    try_today = serializers.CharField(help_text="One small thing to try today.")
