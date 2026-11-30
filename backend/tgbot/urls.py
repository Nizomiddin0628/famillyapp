from django.urls import path

from .views import TelegramView, TelegramWebhookView

urlpatterns = [
    path("me/telegram/", TelegramView.as_view(), name="me-telegram"),
    path("telegram/webhook/<str:secret>/", TelegramWebhookView.as_view(), name="telegram-webhook"),
]
