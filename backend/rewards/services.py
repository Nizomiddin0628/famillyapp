"""Points and rewards.

Every change of a child's points is one ledger row (PointEntry) and the same change of
Child.points_balance, made together while the child's row is locked. So the balance always equals
the sum of the ledger, and two approvals at the same moment cannot lose points.
"""
from django.conf import settings
from django.db import transaction
from django.db.models import F
from django.utils import timezone
from rest_framework import status

from config.errors import ApiError
from families.models import Child
from push import services as push

from .models import PointEntry, Reward


def lock_child(child_id) -> Child:
    """Call inside a transaction before changing the child's points."""
    return Child.objects.select_for_update().select_related("family").get(pk=child_id)


def change_points(child: Child, amount: int, reason: str, **links) -> PointEntry:
    """Add (or take away) points. The child must be locked with lock_child()."""
    entry = PointEntry.objects.create(child=child, amount=amount, reason=reason, **links)
    Child.objects.filter(pk=child.pk).update(points_balance=F("points_balance") + amount, updated_at=timezone.now())
    child.refresh_from_db(fields=["points_balance"])
    refresh_reward_statuses(child)
    return entry


def refresh_reward_statuses(child: Child) -> None:
    """A reward is "reached" while the balance covers it, and goes back to "active" if it no longer does.

    Parents hear about each newly reached reward; the child's phones are told to refresh in any case.
    """
    now = timezone.now()
    newly = list(Reward.objects.filter(child=child, status=Reward.Status.ACTIVE, cost_points__lte=child.points_balance))
    Reward.objects.filter(pk__in=[r.pk for r in newly]).update(status=Reward.Status.REACHED, reached_at=now, updated_at=now)
    Reward.objects.filter(child=child, status=Reward.Status.REACHED, cost_points__gt=child.points_balance).update(
        status=Reward.Status.ACTIVE, reached_at=None, updated_at=now
    )
    for reward in newly:
        push.notify_parents(
            child.family_id,
            "reward_reached",
            {"child": child.name, "reward": reward.title},
            data={"reward": str(reward.pk), "child": str(child.pk)},
        )
    push.sync_child(child.pk, "rewards")


def _not_enough(child: Child, needed: int):
    return ApiError(
        "not_enough_points",
        "The child does not have enough points.",
        status.HTTP_409_CONFLICT,
        balance=child.points_balance,
        needed=needed,
    )


@transaction.atomic
def create_reward(child: Child, user, title: str, cost_points: int) -> Reward:
    child = lock_child(child.pk)
    open_count = Reward.objects.filter(child=child).exclude(status=Reward.Status.GIVEN).count()
    if open_count >= settings.MAX_OPEN_REWARDS_PER_CHILD:
        raise ApiError("too_many_rewards", "Give or delete some rewards first.", status.HTTP_409_CONFLICT)
    reward = Reward.objects.create(child=child, title=title, cost_points=cost_points, created_by=user)
    refresh_reward_statuses(child)
    reward.refresh_from_db()
    return reward


@transaction.atomic
def update_reward(reward: Reward, **fields) -> Reward:
    child = lock_child(reward.child_id)
    reward = Reward.objects.select_for_update().get(pk=reward.pk)
    if reward.status == Reward.Status.GIVEN:
        raise ApiError("reward_given", "A reward that was given cannot be changed.", status.HTTP_409_CONFLICT)
    for name, value in fields.items():
        setattr(reward, name, value)
    reward.save()
    refresh_reward_statuses(child)
    reward.refresh_from_db()
    return reward


@transaction.atomic
def delete_reward(reward: Reward) -> None:
    reward = Reward.objects.select_for_update().get(pk=reward.pk)
    if reward.status == Reward.Status.GIVEN:
        raise ApiError("reward_given", "A reward that was given stays in the history.", status.HTTP_409_CONFLICT)
    child_id = reward.child_id
    reward.delete()
    push.sync_child(child_id, "rewards")


@transaction.atomic
def give_reward(reward: Reward) -> Reward:
    """The parent hands the reward over: its points are spent."""
    child = lock_child(reward.child_id)
    reward = Reward.objects.select_for_update().get(pk=reward.pk)
    if reward.status == Reward.Status.GIVEN:
        return reward
    if child.points_balance < reward.cost_points:
        raise _not_enough(child, reward.cost_points)
    now = timezone.now()
    reward.status = Reward.Status.GIVEN
    reward.given_at = now
    reward.reached_at = reward.reached_at or now
    reward.save(update_fields=["status", "given_at", "reached_at", "updated_at"])
    change_points(child, -reward.cost_points, PointEntry.Reason.REWARD, reward=reward, note=reward.title[:120])
    return reward


@transaction.atomic
def adjust_points(child: Child, amount: int, note: str) -> PointEntry:
    """A parent adds or removes points by hand. The balance never goes below zero."""
    child = lock_child(child.pk)
    if child.points_balance + amount < 0:
        raise _not_enough(child, -amount)
    return change_points(child, amount, PointEntry.Reason.ADJUSTMENT, note=note)
