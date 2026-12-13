from django.urls import path

from .views import DeviceLanguagesView, DeviceResultView, LanguagesView

urlpatterns = [
    # Parent app
    path("children/<uuid:child_id>/languages/", LanguagesView.as_view(), name="languages"),
    # Child app
    path("device/languages/", DeviceLanguagesView.as_view(), name="device-languages"),
    path("device/languages/results/", DeviceResultView.as_view(), name="device-language-results"),
]
