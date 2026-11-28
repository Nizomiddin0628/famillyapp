from django.urls import path

from .views import (
    ChildDetailView,
    ChildListCreateView,
    DeviceHeartbeatView,
    DeviceMeView,
    FamilyListCreateView,
    PairingCodeView,
    PairView,
)

urlpatterns = [
    # Parent app
    path("families/", FamilyListCreateView.as_view(), name="family-list"),
    path("families/<uuid:family_id>/children/", ChildListCreateView.as_view(), name="child-list"),
    path("children/<uuid:child_id>/", ChildDetailView.as_view(), name="child-detail"),
    path("children/<uuid:child_id>/pairing-code/", PairingCodeView.as_view(), name="pairing-code"),
    # Child app
    path("pair/", PairView.as_view(), name="pair"),
    path("device/me/", DeviceMeView.as_view(), name="device-me"),
    path("device/heartbeat/", DeviceHeartbeatView.as_view(), name="device-heartbeat"),
]
