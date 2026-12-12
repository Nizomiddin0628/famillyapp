from django.urls import path

from .views import LessonReadView, LessonsView, LessonView

urlpatterns = [
    path("families/<uuid:family_id>/lessons/", LessonsView.as_view(), name="parent-lessons"),
    path("families/<uuid:family_id>/lessons/<slug:key>/", LessonView.as_view(), name="parent-lesson"),
    path("families/<uuid:family_id>/lessons/<slug:key>/read/", LessonReadView.as_view(), name="parent-lesson-read"),
]
