from django.urls import path
from drf_spectacular.utils import extend_schema
from rest_framework_simplejwt.views import TokenRefreshView

from .views import MeView, RequestCodeView, VerifyCodeView

refresh_view = extend_schema(tags=["auth"])(TokenRefreshView).as_view()

urlpatterns = [
    path("auth/code/", RequestCodeView.as_view(), name="auth-code"),
    path("auth/verify/", VerifyCodeView.as_view(), name="auth-verify"),
    path("auth/refresh/", refresh_view, name="auth-refresh"),
    path("me/", MeView.as_view(), name="me"),
]
