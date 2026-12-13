from django.urls import path

from .views import DeviceReviewView, DeviceWordsView, WordListsView, WordListView, WordsView

urlpatterns = [
    # Parent app
    path("children/<uuid:child_id>/words/", WordsView.as_view(), name="words"),
    path("children/<uuid:child_id>/words/lists/", WordListsView.as_view(), name="word-lists"),
    path("children/<uuid:child_id>/words/lists/<uuid:list_id>/", WordListView.as_view(), name="word-list"),
    # Child app
    path("device/words/", DeviceWordsView.as_view(), name="device-words"),
    path("device/words/reviews/", DeviceReviewView.as_view(), name="device-word-reviews"),
]
