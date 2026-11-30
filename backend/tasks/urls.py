from django.urls import path

from .views import (
    ChildDayView,
    DeviceDayView,
    DevicePhotoView,
    DeviceSubmitView,
    FamilyMyDayView,
    FamilyTaskListView,
    FamilyWeekView,
    SubmissionApproveView,
    SubmissionListView,
    SubmissionPhotoView,
    SubmissionRejectView,
    TaskDetailView,
    TaskDoneView,
    TaskTemplateListView,
)

urlpatterns = [
    # Parent app
    path("task-templates/", TaskTemplateListView.as_view(), name="task-templates"),
    path("families/<uuid:family_id>/tasks/", FamilyTaskListView.as_view(), name="family-tasks"),
    path("tasks/<uuid:task_id>/", TaskDetailView.as_view(), name="task-detail"),
    path("children/<uuid:child_id>/day/", ChildDayView.as_view(), name="child-day"),
    path("families/<uuid:family_id>/my-day/", FamilyMyDayView.as_view(), name="family-my-day"),
    path("families/<uuid:family_id>/week/", FamilyWeekView.as_view(), name="family-week"),
    path("tasks/<uuid:task_id>/done/", TaskDoneView.as_view(), name="task-done"),
    path("families/<uuid:family_id>/submissions/", SubmissionListView.as_view(), name="family-submissions"),
    path("submissions/<uuid:submission_id>/approve/", SubmissionApproveView.as_view(), name="submission-approve"),
    path("submissions/<uuid:submission_id>/reject/", SubmissionRejectView.as_view(), name="submission-reject"),
    path("submissions/<uuid:submission_id>/photo/", SubmissionPhotoView.as_view(), name="submission-photo"),
    # Child app
    path("device/tasks/", DeviceDayView.as_view(), name="device-tasks"),
    path("device/photos/", DevicePhotoView.as_view(), name="device-photos"),
    path("device/tasks/<uuid:task_id>/submit/", DeviceSubmitView.as_view(), name="device-submit"),
]
