from django.urls import path

from .views import (
    DeleteAccountView,
    LogoutView,
    MeView,
    PushTokenView,
    RefreshView,
    RequestCodeView,
    VerifyCodeView,
)

urlpatterns = [
    path("auth/code/", RequestCodeView.as_view(), name="auth-code"),
    path("auth/verify/", VerifyCodeView.as_view(), name="auth-verify"),
    path("auth/refresh/", RefreshView.as_view(), name="auth-refresh"),
    path("auth/logout/", LogoutView.as_view(), name="auth-logout"),
    path("me/", MeView.as_view(), name="me"),
    path("me/push-token/", PushTokenView.as_view(), name="me-push-token"),
    path("me/delete/", DeleteAccountView.as_view(), name="me-delete"),
]
