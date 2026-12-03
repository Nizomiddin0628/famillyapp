from rest_framework import serializers

from .models import Kind, Method, Workout


class StepsSerializer(serializers.Serializer):
    date = serializers.DateField(help_text="The phone's day.")
    steps = serializers.IntegerField(min_value=0, max_value=100_000, help_text="The day's total so far.")


class WorkoutUploadSerializer(serializers.Serializer):
    client_id = serializers.UUIDField(help_text="Made by the phone once; send the same one when retrying.")
    kind = serializers.ChoiceField(choices=Kind.choices)
    method = serializers.ChoiceField(choices=Method.choices, default=Method.SENSOR)
    date = serializers.DateField()
    started_at = serializers.DateTimeField()
    count = serializers.IntegerField(min_value=0, max_value=5000, default=0)
    seconds = serializers.IntegerField(min_value=0, max_value=86_400, default=0)
    distance_m = serializers.IntegerField(min_value=0, max_value=200_000, default=0)
    steps = serializers.IntegerField(min_value=0, max_value=300_000, default=0)


class DeviceWorkoutUploadSerializer(WorkoutUploadSerializer):
    task = serializers.UUIDField(required=False, help_text="The exercise task this was done for.")


class WorkoutSerializer(serializers.ModelSerializer):
    task = serializers.UUIDField(source="task_id", read_only=True, allow_null=True)
    submission = serializers.UUIDField(source="submission_id", read_only=True, allow_null=True)

    class Meta:
        model = Workout
        fields = ["id", "client_id", "kind", "method", "date", "started_at", "count", "seconds", "distance_m", "steps", "task", "submission"]


class WorkoutResultSerializer(serializers.Serializer):
    workout = WorkoutSerializer()
    task_problem = serializers.CharField(
        help_text='Why the named task was not handed in: "" (it was, or none was named), '
        "target_not_reached, wrong_exercise, not_found, task_not_due, already_approved."
    )


class DayStepsSerializer(serializers.Serializer):
    date = serializers.DateField()
    steps = serializers.IntegerField()


class PersonSerializer(serializers.Serializer):
    kind = serializers.ChoiceField(choices=["child", "adult"])
    id = serializers.UUIDField(help_text="The child's id, or the adult's user id.")
    name = serializers.CharField()
    steps_goal = serializers.IntegerField()
    run_goal_m = serializers.IntegerField(allow_null=True, help_text="Children only.")
    steps_today = serializers.IntegerField()
    week = DayStepsSerializer(many=True, help_text="The last 7 days, oldest first; the last one is today.")
    run_m_today = serializers.IntegerField()
    run_m_week = serializers.IntegerField()
    workouts_today = WorkoutSerializer(many=True)


class FamilyHealthSerializer(serializers.Serializer):
    date = serializers.DateField(help_text="Today in the family's time zone.")
    people = PersonSerializer(many=True, help_text="Most steps today first.")


class DeviceHealthSerializer(FamilyHealthSerializer):
    me = PersonSerializer(help_text="This phone's child.")
