from django.contrib import admin
from django.urls import include, path, re_path
from drf_spectacular.views import SpectacularAPIView, SpectacularSwaggerView

from common.pages import privacy, terms
from families.pair_page import asset_links, pair_page
from kinder.join_page import CODE_PATTERN, join_page
from kinder.web import teacher_page

from .views import health

urlpatterns = [
    path("admin/", admin.site.urls),
    path("health/", health, name="health"),
    # The QR code of the parent app's pairing screen leads here; the child's phone opens it.
    re_path(r"^p/(?P<code>[0-9]{6})/?$", pair_page, name="pair-page"),
    # The QR code of a teacher's group (kinder) leads here; a parent's phone opens it.
    re_path(rf"^k/(?P<code>{CODE_PATTERN})/?$", join_page, name="kinder-join-page"),
    path(".well-known/assetlinks.json", asset_links, name="asset-links"),
    # The app's Profil screen opens these two; Google Play asks for the first one's address.
    path("privacy/", privacy, name="privacy"),
    path("terms/", terms, name="terms"),
    path("api/schema/", SpectacularAPIView.as_view(), name="schema"),
    path("api/docs/", SpectacularSwaggerView.as_view(url_name="schema"), name="docs"),
    path("api/v1/", include("accounts.urls")),
    path("api/v1/", include("families.urls")),
    path("api/v1/", include("billing.urls")),
    path("api/v1/", include("tasks.urls")),
    path("api/v1/", include("rewards.urls")),
    path("api/v1/", include("rules.urls")),
    path("api/v1/", include("activity.urls")),
    path("api/v1/", include("health.urls")),
    path("api/v1/", include("tgbot.urls")),
    path("api/v1/", include("support.urls")),
    path("api/v1/", include("kinder.urls")),
    path("api/v1/", include("care.urls")),
    path("api/v1/", include("games.urls")),
    path("api/v1/", include("words.urls")),
    path("api/v1/", include("languages.urls")),
    path("api/v1/", include("diary.urls")),
    path("api/v1/", include("parenting.urls")),
    path("t/<str:token>/", teacher_page, name="kinder-teacher-page"),
]
