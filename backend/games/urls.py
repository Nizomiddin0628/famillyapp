from django.urls import path

from .views import DeviceGamesView, DeviceRoundView, FamilyGamesView, FamilyRoundView, GamesView

urlpatterns = [
    # Parent app
    path("children/<uuid:child_id>/games/", GamesView.as_view(), name="games"),
    path("families/<uuid:family_id>/games/", FamilyGamesView.as_view(), name="family-games"),
    path("families/<uuid:family_id>/games/rounds/", FamilyRoundView.as_view(), name="family-game-rounds"),
    # Child app
    path("device/games/", DeviceGamesView.as_view(), name="device-games"),
    path("device/games/rounds/", DeviceRoundView.as_view(), name="device-game-rounds"),
]
