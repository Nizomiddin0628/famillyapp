from django.urls import path

from .views import (
    AppointmentListView,
    AppointmentView,
    CareView,
    DeviceCareView,
    DeviceDoseView,
    DoseView,
    MedicineListView,
    MedicineView,
)

urlpatterns = [
    # Parent app
    path("children/<uuid:child_id>/care/", CareView.as_view(), name="care"),
    path("children/<uuid:child_id>/medicines/", MedicineListView.as_view(), name="medicines"),
    path("children/<uuid:child_id>/medicines/<uuid:medicine_id>/", MedicineView.as_view(), name="medicine"),
    path("children/<uuid:child_id>/doses/", DoseView.as_view(), name="doses"),
    path("children/<uuid:child_id>/appointments/", AppointmentListView.as_view(), name="appointments"),
    path("children/<uuid:child_id>/appointments/<uuid:appointment_id>/", AppointmentView.as_view(), name="appointment"),
    # Child app
    path("device/care/", DeviceCareView.as_view(), name="device-care"),
    path("device/doses/", DeviceDoseView.as_view(), name="device-doses"),
]
