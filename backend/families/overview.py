"""The parent app's home screen in one request.

Every child's day at a glance (today's tasks, screen time against today's limit, points, the
phone, the lock) and what waits for the adults (hand-ins to review, alerts not seen yet). Without
it the home screen would ask four questions per child every 30 seconds.
"""

from django.db.models import Sum
from django.utils import timezone
from drf_spectacular.utils import extend_schema
from rest_framework import serializers
from rest_framework.response import Response
from rest_framework.views import APIView

from common.dates import family_today

from .access import get_membership
from .serializers import ChildSerializer


class ChildTodaySerializer(ChildSerializer):
    tasks_total = serializers.IntegerField(read_only=True, help_text="Tasks due today.")
    tasks_done = serializers.IntegerField(read_only=True, help_text="Of them approved by a parent.")
    tasks_waiting = serializers.IntegerField(read_only=True, help_text="Of them handed in and waiting for a review.")
    used_seconds = serializers.IntegerField(read_only=True, help_text="Screen time today, all the child's phones together.")
    limit_minutes = serializers.IntegerField(
        read_only=True, allow_null=True, help_text="Today's limit with the bonus earned by tasks; null = no limit."
    )
    bonus_minutes = serializers.IntegerField(read_only=True, help_text="Bonus minutes earned today (inside limit_minutes).")
    locked_until = serializers.DateTimeField(read_only=True, allow_null=True, help_text="Only while the lock is on.")

    class Meta(ChildSerializer.Meta):
        fields = ChildSerializer.Meta.fields + [
            "tasks_total",
            "tasks_done",
            "tasks_waiting",
            "used_seconds",
            "limit_minutes",
            "bonus_minutes",
            "locked_until",
        ]


class OverviewSerializer(serializers.Serializer):
    date = serializers.DateField(help_text="Today in the family's time zone.")
    pending_reviews = serializers.IntegerField(help_text="Children's hand-ins waiting for a parent.")
    unseen_alerts = serializers.IntegerField()
    has_tasks = serializers.BooleanField(help_text="A child was given a task at least once (the home screen's first steps).")
    has_rewards = serializers.BooleanField(help_text="A reward was set for a child at least once.")
    children = ChildTodaySerializer(many=True)


def overview(family) -> dict:
    from activity.models import Alert, DeviceDailyUsage
    from rewards.models import Reward
    from rules.services import bonus_minutes_on, rule_for
    from tasks.models import Task, TaskSubmission
    from tasks.services import day_list

    today = family_today(family)
    now = timezone.now()
    children = list(family.children.prefetch_related("devices").order_by("created_at"))
    for child in children:
        statuses = [s.status if s else None for _, s in day_list(child, today)]
        child.tasks_total = len(statuses)
        child.tasks_done = statuses.count(TaskSubmission.Status.APPROVED)
        child.tasks_waiting = statuses.count(TaskSubmission.Status.PENDING)
        child.used_seconds = (
            DeviceDailyUsage.objects.filter(child=child, date=today).aggregate(total=Sum("total_seconds"))["total"] or 0
        )
        rule = rule_for(child)
        child.bonus_minutes = bonus_minutes_on(child, today) if rule.task_bonus_enabled else 0
        child.limit_minutes = None if rule.daily_limit_minutes is None else rule.daily_limit_minutes + child.bonus_minutes
        child.locked_until = rule.locked_until if rule.locked_until and rule.locked_until > now else None
    return {
        "date": today,
        "pending_reviews": TaskSubmission.objects.filter(
            task__family=family, task__child__isnull=False, status=TaskSubmission.Status.PENDING
        ).count(),
        "unseen_alerts": Alert.objects.filter(family=family, seen_at__isnull=True).count(),
        # Ever, not "now": a first step that was done stays done when the task is archived or the reward given.
        "has_tasks": Task.objects.filter(family=family, child__isnull=False).exists(),
        "has_rewards": Reward.objects.filter(child__family=family).exists(),
        "children": children,
    }


class FamilyOverviewView(APIView):
    @extend_schema(responses=OverviewSerializer, tags=["family"])
    def get(self, request, family_id):
        """The home screen in one request: every child's day and what waits for the adults. Any member."""
        membership = get_membership(request.user, family_id)
        return Response(OverviewSerializer(overview(membership.family)).data)


# --- Hisobot: the last seven days, as pictures for the parents --------------------------------


class DashboardDaySerializer(serializers.Serializer):
    date = serializers.DateField()
    screen_seconds = serializers.IntegerField(help_text="Screen time, all the child's phones together.")
    tasks_total = serializers.IntegerField(help_text="Tasks due that day.")
    tasks_done = serializers.IntegerField(help_text="Of them approved by a parent.")
    game_rounds = serializers.IntegerField(help_text="Brain game rounds played (too fast ones left out).")
    game_correct = serializers.IntegerField()
    game_total = serializers.IntegerField()


class DashboardChildSerializer(serializers.Serializer):
    id = serializers.UUIDField()
    name = serializers.CharField()
    avatar = serializers.CharField()
    days = DashboardDaySerializer(many=True, help_text="The last 7 days, the oldest first (today last).")


class DashboardSerializer(serializers.Serializer):
    date = serializers.DateField(help_text="Today in the family's time zone.")
    children = DashboardChildSerializer(many=True)


DASHBOARD_DAYS = 7


def dashboard(family) -> dict:
    """Each child's last seven days: screen time, tasks done of tasks due, brain game answers."""
    from datetime import timedelta

    from django.db.models import Count

    from activity.models import DeviceDailyUsage
    from games.models import GameRound
    from tasks.models import TaskSubmission
    from tasks.services import day_list

    today = family_today(family)
    days = [today - timedelta(days=back) for back in range(DASHBOARD_DAYS - 1, -1, -1)]
    children = list(family.children.order_by("created_at"))
    screen = {
        (r["child_id"], r["date"]): r["total"] or 0
        for r in DeviceDailyUsage.objects.filter(child__in=children, date__gte=days[0])
        .values("child_id", "date").annotate(total=Sum("total_seconds"))
    }
    games = {
        (r["child_id"], r["for_date"]): r
        for r in GameRound.objects.filter(child__in=children, for_date__gte=days[0], too_fast=False)
        .values("child_id", "for_date").annotate(rounds=Count("id"), correct=Sum("correct"), total=Sum("total"))
    }
    result = []
    for child in children:
        rows = []
        for day in days:
            statuses = [s.status if s else None for _, s in day_list(child, day)]
            played = games.get((child.pk, day), {})
            rows.append({
                "date": day,
                "screen_seconds": screen.get((child.pk, day), 0),
                "tasks_total": len(statuses),
                "tasks_done": statuses.count(TaskSubmission.Status.APPROVED),
                "game_rounds": played.get("rounds", 0),
                "game_correct": played.get("correct") or 0,
                "game_total": played.get("total") or 0,
            })
        result.append({"id": child.pk, "name": child.name, "avatar": child.avatar, "days": rows})
    return {"date": today, "children": result}


class FamilyDashboardView(APIView):
    @extend_schema(responses=DashboardSerializer, tags=["family"])
    def get(self, request, family_id):
        """Hisobot: each child's last seven days for the parents' charts. Any member."""
        membership = get_membership(request.user, family_id)
        return Response(DashboardSerializer(dashboard(membership.family)).data)
