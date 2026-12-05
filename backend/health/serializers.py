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
    route = serializers.ListField(
        child=serializers.ListField(child=serializers.FloatField(), min_length=3, max_length=3),
        max_length=6000, required=False,
        help_text="Walks and runs only: [[latitude, longitude, seconds from the start], ...], at most 6000 points.",
    )


class DeviceWorkoutUploadSerializer(WorkoutUploadSerializer):
    task = serializers.UUIDField(required=False, help_text="The exercise task this was done for.")


class WorkoutSerializer(serializers.ModelSerializer):
    task = serializers.UUIDField(source="task_id", read_only=True, allow_null=True)
    submission = serializers.UUIDField(source="submission_id", read_only=True, allow_null=True)

    class Meta:
        model = Workout
        fields = [
            "id", "client_id", "kind", "method", "date", "started_at", "count", "seconds", "distance_m", "steps", "kcal",
            "task", "submission",
        ]


class WorkoutRouteSerializer(WorkoutSerializer):
    """With the walk's or run's route: one day's screen (lists leave it out)."""

    class Meta(WorkoutSerializer.Meta):
        fields = WorkoutSerializer.Meta.fields + ["route"]


class WorkoutResultSerializer(serializers.Serializer):
    workout = WorkoutSerializer()
    task_problem = serializers.CharField(
        help_text='Why the named task was not handed in: "" (it was, or none was named), '
        "target_not_reached, wrong_exercise, not_found, task_not_due, already_approved."
    )


class DayStepsSerializer(serializers.Serializer):
    date = serializers.DateField()
    steps = serializers.IntegerField()
    walk_m = serializers.IntegerField(
        help_text="Walked: the steps less the runs' steps, times the stride (from the height); or the GPS walks if more."
    )
    walk_gps_m = serializers.IntegerField(help_text="The day's walks with GPS (Yurish), on the map.")
    run_m = serializers.IntegerField()
    kcal = serializers.IntegerField(help_text="Walking, runs and exercises, estimated from the weight.")
    runs = serializers.IntegerField()
    walks = serializers.IntegerField()
    exercises = serializers.IntegerField()


class BodyFieldsSerializer(serializers.Serializer):
    weight_kg = serializers.IntegerField(help_text="The weight the estimates used: typed in, else the usual for the age.")
    height_cm = serializers.IntegerField()
    body_known = serializers.BooleanField(help_text="False: weight or height not typed in yet; the app asks for them.")


class DaysSerializer(BodyFieldsSerializer):
    days = DayStepsSerializer(many=True, help_text="Oldest first; the last one is today.")


class DaySerializer(DayStepsSerializer, BodyFieldsSerializer):
    workouts = WorkoutRouteSerializer(many=True, help_text="Walks and runs (with their route) and exercises, in the order done.")


class PersonSerializer(BodyFieldsSerializer):
    kind = serializers.ChoiceField(choices=["child", "adult"])
    id = serializers.UUIDField(help_text="The child's id, or the adult's user id.")
    name = serializers.CharField()
    steps_goal = serializers.IntegerField()
    run_goal_m = serializers.IntegerField(allow_null=True, help_text="Children only.")
    steps_today = serializers.IntegerField()
    week = DayStepsSerializer(many=True, help_text="The last 7 days, oldest first; the last one is today.")
    run_m_today = serializers.IntegerField()
    run_m_week = serializers.IntegerField()
    walk_m_today = serializers.IntegerField()
    walk_gps_m_today = serializers.IntegerField(help_text="Walks with GPS today: their routes are on the day's map.")
    kcal_today = serializers.IntegerField()
    kcal_week = serializers.IntegerField()
    workouts_today = WorkoutSerializer(many=True)


class FamilyHealthSerializer(serializers.Serializer):
    date = serializers.DateField(help_text="Today in the family's time zone.")
    people = PersonSerializer(many=True, help_text="Most steps today first.")


class DeviceHealthSerializer(FamilyHealthSerializer):
    me = PersonSerializer(help_text="This phone's child.")
