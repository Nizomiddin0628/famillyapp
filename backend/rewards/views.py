from drf_spectacular.types import OpenApiTypes
from drf_spectacular.utils import OpenApiParameter, extend_schema
from rest_framework import serializers, status
from rest_framework.exceptions import NotFound
from rest_framework.response import Response
from rest_framework.views import APIView

from config.errors import ApiError
from families.access import get_child, get_membership, require_parent
from families.authentication import DeviceAuthentication, IsApprovedDevice

from . import services
from .models import PointEntry, Reward
from .serializers import (
    ChildRewardsSerializer,
    PointAdjustSerializer,
    PointEntrySerializer,
    PointsPageSerializer,
    RewardSerializer,
)

PAGE = 50


def _get_reward(user, reward_id, *, write=False) -> Reward:
    reward = Reward.objects.select_related("child").filter(pk=reward_id).first()
    if reward is None:
        raise NotFound()
    membership = get_membership(user, reward.child.family_id)
    if write:
        require_parent(membership)
    return reward


def _rewards_body(child) -> dict:
    rewards = Reward.objects.filter(child=child).select_related("child").order_by("status", "cost_points", "created_at")
    return {"points_balance": child.points_balance, "rewards": rewards}


class ChildRewardListView(APIView):
    @extend_schema(responses=ChildRewardsSerializer, tags=["rewards"])
    def get(self, request, child_id):
        """The child's points and rewards (open ones first, then the ones already given)."""
        return Response(ChildRewardsSerializer(_rewards_body(get_child(request.user, child_id))).data)

    @extend_schema(request=RewardSerializer, responses={201: RewardSerializer}, tags=["rewards"])
    def post(self, request, child_id):
        """Promise a reward for a number of points. Parents only."""
        child = get_child(request.user, child_id, write=True)
        serializer = RewardSerializer(data=request.data)
        serializer.is_valid(raise_exception=True)
        reward = services.create_reward(child, request.user, **serializer.validated_data)
        return Response(RewardSerializer(reward).data, status=status.HTTP_201_CREATED)


class RewardDetailView(APIView):
    @extend_schema(request=RewardSerializer, responses=RewardSerializer, tags=["rewards"])
    def patch(self, request, reward_id):
        """Change the title or the price. Not possible once given. Parents only."""
        reward = _get_reward(request.user, reward_id, write=True)
        serializer = RewardSerializer(reward, data=request.data, partial=True)
        serializer.is_valid(raise_exception=True)
        return Response(RewardSerializer(services.update_reward(reward, **serializer.validated_data)).data)

    @extend_schema(responses={204: None}, tags=["rewards"])
    def delete(self, request, reward_id):
        """Delete a reward that was not given yet. Parents only."""
        services.delete_reward(_get_reward(request.user, reward_id, write=True))
        return Response(status=status.HTTP_204_NO_CONTENT)


class RewardGiveView(APIView):
    @extend_schema(request=None, responses=RewardSerializer, tags=["rewards"])
    def post(self, request, reward_id):
        """Hand the reward over: its points are spent. 409 not_enough_points if the child has too few. Parents only."""
        reward = services.give_reward(_get_reward(request.user, reward_id, write=True))
        reward.refresh_from_db()
        return Response(RewardSerializer(reward).data)


class ChildPointsView(APIView):
    @extend_schema(
        parameters=[OpenApiParameter("before", OpenApiTypes.UUID, description="next_before of the previous page.")],
        responses=PointsPageSerializer,
        tags=["rewards"],
    )
    def get(self, request, child_id):
        """Where the points came from and went to, newest first, 50 at a time."""
        child = get_child(request.user, child_id)
        entries = PointEntry.objects.filter(child=child).select_related("submission__task", "reward")
        before = request.query_params.get("before")
        if before:
            try:
                entries = entries.filter(id__lt=serializers.UUIDField().to_internal_value(before))
            except serializers.ValidationError as exc:
                raise ApiError("invalid_before", "before must be next_before from the previous page.") from exc
        # Ids are time-ordered (UUID7), so they page in creation order without gaps or repeats.
        page = list(entries.order_by("-id")[: PAGE + 1])
        more = len(page) > PAGE
        page = page[:PAGE]
        body = {
            "points_balance": child.points_balance,
            "entries": page,
            "next_before": page[-1].id if more else None,
        }
        return Response(PointsPageSerializer(body).data)

    @extend_schema(request=PointAdjustSerializer, responses={201: PointEntrySerializer}, tags=["rewards"])
    def post(self, request, child_id):
        """Add or take away points by hand, with a note. The balance cannot go below 0. Parents only."""
        child = get_child(request.user, child_id, write=True)
        serializer = PointAdjustSerializer(data=request.data)
        serializer.is_valid(raise_exception=True)
        entry = services.adjust_points(child, **serializer.validated_data)
        return Response(PointEntrySerializer(entry).data, status=status.HTTP_201_CREATED)


class DeviceRewardsView(APIView):
    authentication_classes = [DeviceAuthentication]
    permission_classes = [IsApprovedDevice]

    @extend_schema(responses=ChildRewardsSerializer, tags=["device"])
    def get(self, request):
        """The child's points and rewards: the "how much is left" screen."""
        child = request.auth.child
        child.refresh_from_db(fields=["points_balance"])
        return Response(ChildRewardsSerializer(_rewards_body(child)).data)
