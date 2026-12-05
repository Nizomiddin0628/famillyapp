from django.urls import path

from .views import (
    ChildDaysView,
    ChildDayView,
    DeviceDaysView,
    DeviceDayView,
    DeviceHealthView,
    DeviceStepsView,
    DeviceWorkoutView,
    FamilyHealthView,
    MyDaysView,
    MyDayView,
    MyStepsView,
    MyWorkoutView,
)

urlpatterns = [
    path("families/<uuid:family_id>/health/", FamilyHealthView.as_view(), name="family-health"),
    path("children/<uuid:child_id>/health/days/", ChildDaysView.as_view(), name="child-health-days"),
    path("children/<uuid:child_id>/health/day/", ChildDayView.as_view(), name="child-health-day"),
    path("me/steps/", MyStepsView.as_view(), name="my-steps"),
    path("me/workouts/", MyWorkoutView.as_view(), name="my-workouts"),
    path("me/health/days/", MyDaysView.as_view(), name="my-health-days"),
    path("me/health/day/", MyDayView.as_view(), name="my-health-day"),
    # The child's phone
    path("device/health/", DeviceHealthView.as_view(), name="device-health"),
    path("device/health/days/", DeviceDaysView.as_view(), name="device-health-days"),
    path("device/health/day/", DeviceDayView.as_view(), name="device-health-day"),
    path("device/steps/", DeviceStepsView.as_view(), name="device-steps"),
    path("device/workouts/", DeviceWorkoutView.as_view(), name="device-workouts"),
]
