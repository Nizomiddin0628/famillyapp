from rest_framework import serializers

from .models import PointEntry, Reward


class RewardSerializer(serializers.ModelSerializer):
    """status: active = collecting, reached = enough points now, given = handed over (points spent)."""

    points_needed = serializers.SerializerMethodField(help_text="Points still missing; 0 once reached or given.")

    class Meta:
        model = Reward
        fields = ["id", "title", "cost_points", "status", "points_needed", "created_at", "reached_at", "given_at"]
        read_only_fields = ["id", "status", "created_at", "reached_at", "given_at"]
        extra_kwargs = {"cost_points": {"min_value": 1, "max_value": 100000}}

    def get_points_needed(self, reward) -> int:
        if reward.status == Reward.Status.GIVEN:
            return 0
        return max(0, reward.cost_points - reward.child.points_balance)


class ChildRewardsSerializer(serializers.Serializer):
    points_balance = serializers.IntegerField()
    rewards = RewardSerializer(many=True)


class PointEntrySerializer(serializers.ModelSerializer):
    task_title = serializers.SerializerMethodField()
    reward_title = serializers.SerializerMethodField()

    class Meta:
        model = PointEntry
        fields = ["id", "amount", "reason", "note", "task_title", "reward_title", "created_at"]

    def get_task_title(self, entry) -> str | None:
        return entry.submission.task.title if entry.submission_id else None

    def get_reward_title(self, entry) -> str | None:
        return entry.reward.title if entry.reward_id else None


class PointAdjustSerializer(serializers.Serializer):
    amount = serializers.IntegerField(min_value=-10000, max_value=10000, help_text="Negative takes points away.")
    note = serializers.CharField(max_length=120, required=False, allow_blank=True, default="")

    def validate_amount(self, value):
        if value == 0:
            raise serializers.ValidationError("Must not be 0.", code="zero")
        return value


class PointsPageSerializer(serializers.Serializer):
    points_balance = serializers.IntegerField()
    entries = PointEntrySerializer(many=True)
    next_before = serializers.UUIDField(allow_null=True, help_text="Pass as ?before= for older entries; null = no more.")
