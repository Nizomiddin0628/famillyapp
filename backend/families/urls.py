from django.urls import path

from .views import (
    ChildDetailView,
    ChildDeviceListView,
    ChildListCreateView,
    DeviceApproveView,
    DeviceDetailView,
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
    path("children/<uuid:child_id>/devices/", ChildDeviceListView.as_view(), name="child-devices"),
    path("devices/<uuid:device_id>/", DeviceDetailView.as_view(), name="device-detail"),
    path("devices/<uuid:device_id>/approve/", DeviceApproveView.as_view(), name="device-approve"),
    # Child app
    path("pair/", PairView.as_view(), name="pair"),
    path("device/me/", DeviceMeView.as_view(), name="device-me"),
    path("device/heartbeat/", DeviceHeartbeatView.as_view(), name="device-heartbeat"),
]
