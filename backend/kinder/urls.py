from django.urls import path

from . import views

urlpatterns = [
    # The family's side
    path("children/<uuid:child_id>/kinder/", views.ChildKinderView.as_view(), name="child-kinder"),
    path("children/<uuid:child_id>/kinder/join/", views.ChildJoinView.as_view(), name="child-kinder-join"),
    path("children/<uuid:child_id>/kinder/contact/", views.ChildContactView.as_view(), name="child-kinder-contact"),
    path("kinder/enrollments/<uuid:enrollment_id>/", views.EnrollmentView.as_view(), name="kinder-enrollment"),
    path("kinder/enrollments/<uuid:enrollment_id>/notes/", views.NotesView.as_view(), name="kinder-notes"),
    path("kinder/enrollments/<uuid:enrollment_id>/thread/", views.ThreadView.as_view(), name="kinder-thread"),
    path("kinder/enrollments/<uuid:enrollment_id>/replies/", views.RepliesView.as_view(), name="kinder-replies"),
    path("kinder/enrollments/<uuid:enrollment_id>/standing/", views.StandingView.as_view(), name="kinder-standing"),
    path("kinder/enrollments/<uuid:enrollment_id>/standing/<uuid:standing_id>/", views.StandingItemView.as_view(), name="kinder-standing-item"),
    # The teacher's side
    path("kinder/groups/", views.GroupsView.as_view(), name="kinder-groups"),
    path("kinder/groups/join/", views.GroupJoinView.as_view(), name="kinder-group-join"),
    path("kinder/groups/<uuid:group_id>/", views.GroupView.as_view(), name="kinder-group"),
    path("kinder/groups/<uuid:group_id>/code/", views.GroupCodeView.as_view(), name="kinder-group-code"),
    path("kinder/groups/<uuid:group_id>/children/", views.GroupChildrenView.as_view(), name="kinder-group-children"),
    path("kinder/groups/<uuid:group_id>/today/", views.TodayView.as_view(), name="kinder-today"),
    path("kinder/groups/<uuid:group_id>/attendance/", views.AttendanceView.as_view(), name="kinder-attendance"),
    path("kinder/groups/<uuid:group_id>/inbox/", views.InboxView.as_view(), name="kinder-inbox"),
    path("kinder/groups/<uuid:group_id>/menu/", views.MenuView.as_view(), name="kinder-menu"),
    path("kinder/groups/<uuid:group_id>/announcements/", views.AnnouncementsView.as_view(), name="kinder-announcements"),
    path("kinder/announcements/<uuid:announcement_id>/answer/", views.AnnouncementAnswerView.as_view(), name="kinder-announcement-answer"),
    path("kinder/groups/<uuid:group_id>/homework/", views.GroupHomeworkView.as_view(), name="kinder-homework"),
    path("kinder/groups/<uuid:group_id>/homework/<uuid:homework_id>/", views.GroupHomeworkItemView.as_view(), name="kinder-homework-item"),
    path("kinder/enrollments/<uuid:enrollment_id>/approve/", views.ApproveView.as_view(), name="kinder-approve"),
    path("kinder/enrollments/<uuid:enrollment_id>/decline/", views.DeclineView.as_view(), name="kinder-decline"),
    path("kinder/notes/<uuid:note_id>/seen/", views.NoteSeenView.as_view(), name="kinder-note-seen"),
    path("kinder/notes/<uuid:note_id>/done/", views.NoteDoneView.as_view(), name="kinder-note-done"),
]
