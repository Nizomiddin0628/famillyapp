from django.urls import path

from .views import ChildUsageView, DeviceUsageView

urlpatterns = [
    path("children/<uuid:child_id>/usage/", ChildUsageView.as_view(), name="child-usage"),
    path("device/usage/", DeviceUsageView.as_view(), name="device-usage"),
]
