from django.urls import path

from .views import DeviceSupportView, SupportView

urlpatterns = [
    path("support/", SupportView.as_view(), name="support"),
    path("device/support/", DeviceSupportView.as_view(), name="device-support"),
]
