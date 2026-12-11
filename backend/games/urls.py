from django.urls import path

from .views import DeviceGamesView, DeviceRoundView, GamesView

urlpatterns = [
    # Parent app
    path("children/<uuid:child_id>/games/", GamesView.as_view(), name="games"),
    # Child app
    path("device/games/", DeviceGamesView.as_view(), name="device-games"),
    path("device/games/rounds/", DeviceRoundView.as_view(), name="device-game-rounds"),
]
