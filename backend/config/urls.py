from django.contrib import admin
from django.urls import include, path
from drf_spectacular.views import SpectacularAPIView, SpectacularSwaggerView

from .views import health

urlpatterns = [
    path("admin/", admin.site.urls),
    path("health/", health, name="health"),
    path("api/schema/", SpectacularAPIView.as_view(), name="schema"),
    path("api/docs/", SpectacularSwaggerView.as_view(url_name="schema"), name="docs"),
    path("api/v1/", include("accounts.urls")),
    path("api/v1/", include("families.urls")),
    path("api/v1/", include("billing.urls")),
    path("api/v1/", include("tasks.urls")),
    path("api/v1/", include("rewards.urls")),
    path("api/v1/", include("rules.urls")),
    path("api/v1/", include("activity.urls")),
    path("api/v1/", include("tgbot.urls")),
    path("api/v1/", include("support.urls")),
]
