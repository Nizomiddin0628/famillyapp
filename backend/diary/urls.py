from django.urls import path

from .views import (
    DeviceDiaryView,
    DeviceDoneView,
    DeviceGradeView,
    DeviceHomeworkView,
    DeviceVideosView,
    DiaryView,
    GradeView,
    GradesView,
    HiddenVideosView,
    HomeworkListView,
    HomeworkView,
    SubjectView,
    SubjectsView,
    TimetableView,
    VideosView,
)

urlpatterns = [
    # Parent app
    path("children/<uuid:child_id>/diary/", DiaryView.as_view(), name="diary"),
    path("children/<uuid:child_id>/diary/subjects/", SubjectsView.as_view(), name="diary-subjects"),
    path("children/<uuid:child_id>/diary/subjects/<uuid:subject_id>/", SubjectView.as_view(), name="diary-subject"),
    path("children/<uuid:child_id>/diary/timetable/", TimetableView.as_view(), name="diary-timetable"),
    path("children/<uuid:child_id>/diary/homework/", HomeworkListView.as_view(), name="diary-homework-list"),
    path("children/<uuid:child_id>/diary/homework/<uuid:homework_id>/", HomeworkView.as_view(), name="diary-homework"),
    path("children/<uuid:child_id>/diary/grades/", GradesView.as_view(), name="diary-grades"),
    path("children/<uuid:child_id>/diary/grades/<uuid:grade_id>/", GradeView.as_view(), name="diary-grade"),
    path("children/<uuid:child_id>/videos/", VideosView.as_view(), name="videos"),
    path("children/<uuid:child_id>/videos/hidden/", HiddenVideosView.as_view(), name="videos-hidden"),
    # Child app
    path("device/diary/", DeviceDiaryView.as_view(), name="device-diary"),
    path("device/diary/homework/", DeviceHomeworkView.as_view(), name="device-diary-homework"),
    path("device/diary/homework/done/", DeviceDoneView.as_view(), name="device-diary-done"),
    path("device/diary/grades/", DeviceGradeView.as_view(), name="device-diary-grades"),
    path("device/videos/", DeviceVideosView.as_view(), name="device-videos"),
]
