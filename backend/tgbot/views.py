import json
import logging

from django.conf import settings
from django.utils.crypto import constant_time_compare
from drf_spectacular.utils import extend_schema
from rest_framework import status
from rest_framework.permissions import AllowAny
from rest_framework.response import Response
from rest_framework.views import APIView

from . import services
from .models import TelegramLink
from .serializers import TelegramLinkSerializer, TelegramSettingsSerializer, TelegramStatusSerializer

log = logging.getLogger("tgbot")


def _status(user) -> dict:
    link = TelegramLink.objects.filter(user=user).first()
    if link is None:
        return {"linked": False, "username": "", "weekly_report": False}
    return {"linked": True, "username": link.username, "weekly_report": link.weekly_report}


class TelegramView(APIView):
    @extend_schema(responses=TelegramStatusSerializer, tags=["telegram"])
    def get(self, request):
        """Whether this parent's Telegram is linked for the weekly report."""
        return Response(TelegramStatusSerializer(_status(request.user)).data)

    @extend_schema(request=None, responses={201: TelegramLinkSerializer}, tags=["telegram"])
    def post(self, request):
        """A link that opens the bot. Pressing Start there links this account; 503 telegram_not_configured if no bot yet."""
        body = {"link": services.link_url(request.user), "expires_in": services.LINK_SECONDS}
        return Response(TelegramLinkSerializer(body).data, status=status.HTTP_201_CREATED)

    @extend_schema(request=TelegramSettingsSerializer, responses=TelegramStatusSerializer, tags=["telegram"])
    def patch(self, request):
        """Turn the weekly report on or off."""
        serializer = TelegramSettingsSerializer(data=request.data)
        serializer.is_valid(raise_exception=True)
        TelegramLink.objects.filter(user=request.user).update(weekly_report=serializer.validated_data["weekly_report"])
        return Response(TelegramStatusSerializer(_status(request.user)).data)

    @extend_schema(responses={204: None}, tags=["telegram"])
    def delete(self, request):
        """Unlink Telegram."""
        TelegramLink.objects.filter(user=request.user).delete()
        return Response(status=status.HTTP_204_NO_CONTENT)


@extend_schema(exclude=True)
class TelegramWebhookView(APIView):
    """Telegram calls this with every message to the bot. The secret is in the path and in a header."""

    permission_classes = [AllowAny]
    authentication_classes = []

    def post(self, request, secret):
        expected = settings.TELEGRAM_WEBHOOK_SECRET
        header = request.headers.get("X-Telegram-Bot-Api-Secret-Token", "")
        if not expected or not constant_time_compare(secret, expected) or not constant_time_compare(header, expected):
            return Response(status=status.HTTP_404_NOT_FOUND)
        try:
            services.handle_update(request.data if isinstance(request.data, dict) else json.loads(request.body))
        except Exception:  # Telegram retries failed updates; an answer of 200 stops a loop on a bad message
            log.exception("telegram update failed")
        return Response({"ok": True})
