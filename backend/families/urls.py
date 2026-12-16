from django.urls import path

from .views import (
    ChildDetailView,
    ChildDeviceListView,
    ChildListCreateView,
    DeviceApproveView,
    DeviceDetailView,
    DeviceHeartbeatView,
    DeviceMeView,
    FamilyDetailView,
    FamilyInviteListView,
    FamilyListCreateView,
    InviteAcceptView,
    InviteDetailView,
    MemberDetailView,
    PairingCodeView,
    PairView,
)
from .overview import FamilyDashboardView, FamilyOverviewView

urlpatterns = [
    # Parent app
    path("families/", FamilyListCreateView.as_view(), name="family-list"),
    path("families/<uuid:family_id>/", FamilyDetailView.as_view(), name="family-detail"),
    path("families/<uuid:family_id>/overview/", FamilyOverviewView.as_view(), name="family-overview"),
    path("families/<uuid:family_id>/dashboard/", FamilyDashboardView.as_view(), name="family-dashboard"),
    path("families/<uuid:family_id>/children/", ChildListCreateView.as_view(), name="child-list"),
    path("families/<uuid:family_id>/invites/", FamilyInviteListView.as_view(), name="family-invites"),
    path("invites/<uuid:invite_id>/", InviteDetailView.as_view(), name="invite-detail"),
    path("invites/accept/", InviteAcceptView.as_view(), name="invite-accept"),
    path(
        "families/<uuid:family_id>/members/<uuid:user_id>/", MemberDetailView.as_view(), name="family-member"
    ),
    path("children/<uuid:child_id>/", ChildDetailView.as_view(), name="child-detail"),
    path("children/<uuid:child_id>/pairing-code/", PairingCodeView.as_view(), name="pairing-code"),
    path("children/<uuid:child_id>/devices/", ChildDeviceListView.as_view(), name="child-devices"),
    path("devices/<uuid:device_id>/", DeviceDetailView.as_view(), name="device-detail"),
    path("devices/<uuid:device_id>/approve/", DeviceApproveView.as_view(), name="device-approve"),
    # Child app
    path("pair/", PairView.as_view(), name="pair"),
    path("device/me/", DeviceMeView.as_view(), name="device-me"),
    path("device/heartbeat/", DeviceHeartbeatView.as_view(), name="device-heartbeat"),
]
