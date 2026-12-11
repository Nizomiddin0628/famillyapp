from django.urls import path

from .views import AllowedItemListView, AppRuleListView, ChildAppsView, DeviceAppsView, DeviceRulesView, ScreenRuleView

urlpatterns = [
    # Parent app
    path("children/<uuid:child_id>/screen-rule/", ScreenRuleView.as_view(), name="screen-rule"),
    path("children/<uuid:child_id>/app-rules/", AppRuleListView.as_view(), name="app-rules"),
    path("children/<uuid:child_id>/apps/", ChildAppsView.as_view(), name="child-apps"),
    path("children/<uuid:child_id>/allowed/", AllowedItemListView.as_view(), name="allowed-items"),
    # Child app
    path("device/rules/", DeviceRulesView.as_view(), name="device-rules"),
    path("device/apps/", DeviceAppsView.as_view(), name="device-apps"),
]
