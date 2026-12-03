from django.urls import path

from .views import DeviceHealthView, DeviceStepsView, DeviceWorkoutView, FamilyHealthView, MyStepsView, MyWorkoutView

urlpatterns = [
    path("families/<uuid:family_id>/health/", FamilyHealthView.as_view(), name="family-health"),
    path("me/steps/", MyStepsView.as_view(), name="my-steps"),
    path("me/workouts/", MyWorkoutView.as_view(), name="my-workouts"),
    # The child's phone
    path("device/health/", DeviceHealthView.as_view(), name="device-health"),
    path("device/steps/", DeviceStepsView.as_view(), name="device-steps"),
    path("device/workouts/", DeviceWorkoutView.as_view(), name="device-workouts"),
]
