from django.urls import path

from .views import ChildPointsView, ChildRewardListView, DeviceRewardsView, RewardDetailView, RewardGiveView

urlpatterns = [
    # Parent app
    path("children/<uuid:child_id>/rewards/", ChildRewardListView.as_view(), name="child-rewards"),
    path("rewards/<uuid:reward_id>/", RewardDetailView.as_view(), name="reward-detail"),
    path("rewards/<uuid:reward_id>/give/", RewardGiveView.as_view(), name="reward-give"),
    path("children/<uuid:child_id>/points/", ChildPointsView.as_view(), name="child-points"),
    # Child app
    path("device/rewards/", DeviceRewardsView.as_view(), name="device-rewards"),
]
