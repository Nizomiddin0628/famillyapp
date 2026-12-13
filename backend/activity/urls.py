from django.urls import path

from .views import (
    ChildLocateView,
    ChildLocationDayView,
    ChildLocationView,
    ChildUsageView,
    DeviceAlertView,
    DeviceLocationView,
    DevicePickupView,
    DeviceSosView,
    DeviceUsageView,
    DeviceZonesView,
    FamilyAlertListView,
    FamilyAlertSeenView,
    FamilyZonesView,
    FamilyZoneView,
)

urlpatterns = [
    # Parent app
    path("children/<uuid:child_id>/usage/", ChildUsageView.as_view(), name="child-usage"),
    path("children/<uuid:child_id>/location/", ChildLocationView.as_view(), name="child-location"),
    path("children/<uuid:child_id>/locations/", ChildLocationDayView.as_view(), name="child-locations"),
    path("children/<uuid:child_id>/locate/", ChildLocateView.as_view(), name="child-locate"),
    path("families/<uuid:family_id>/alerts/", FamilyAlertListView.as_view(), name="family-alerts"),
    path("families/<uuid:family_id>/alerts/seen/", FamilyAlertSeenView.as_view(), name="family-alerts-seen"),
    path("families/<uuid:family_id>/zones/", FamilyZonesView.as_view(), name="family-zones"),
    path("families/<uuid:family_id>/zones/<uuid:zone_id>/", FamilyZoneView.as_view(), name="family-zone"),
    # Child app
    path("device/usage/", DeviceUsageView.as_view(), name="device-usage"),
    path("device/locations/", DeviceLocationView.as_view(), name="device-locations"),
    path("device/sos/", DeviceSosView.as_view(), name="device-sos"),
    path("device/pickup/", DevicePickupView.as_view(), name="device-pickup"),
    path("device/zones/", DeviceZonesView.as_view(), name="device-zones"),
    path("device/alerts/", DeviceAlertView.as_view(), name="device-alerts"),
]
