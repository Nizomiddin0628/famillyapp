from django.conf import settings
from drf_spectacular.utils import extend_schema
from rest_framework import generics, status
from rest_framework.permissions import AllowAny
from rest_framework.response import Response
from rest_framework.views import APIView

from config.errors import ApiError

from . import services
from .serializers import (
    AccessSerializer,
    DeleteAccountSerializer,
    PushTokenSerializer,
    RefreshSerializer,
    RequestCodeResponseSerializer,
    RequestCodeSerializer,
    SessionSerializer,
    UserSerializer,
    VerifyCodeSerializer,
)


class RequestCodeView(APIView):
    """Step 1 of sign-in: send an SMS code to the phone number."""

    permission_classes = [AllowAny]
    authentication_classes = []
    throttle_scope = "auth"

    @extend_schema(request=RequestCodeSerializer, responses=RequestCodeResponseSerializer, tags=["auth"])
    def post(self, request):
        serializer = RequestCodeSerializer(data=request.data)
        serializer.is_valid(raise_exception=True)
        code = services.request_code(serializer.validated_data["phone"])
        body = {"expires_in": settings.OTP_TTL_SECONDS, "resend_in": settings.OTP_RESEND_SECONDS}
        if settings.OTP_DEBUG_ECHO:
            body["debug_code"] = code
        return Response(body)


class VerifyCodeView(APIView):
    """Step 2 of sign-in: exchange the SMS code for tokens. Creates the account on first sign-in."""

    permission_classes = [AllowAny]
    authentication_classes = []
    throttle_scope = "auth"

    @extend_schema(request=VerifyCodeSerializer, responses=SessionSerializer, tags=["auth"])
    def post(self, request):
        serializer = VerifyCodeSerializer(data=request.data)
        serializer.is_valid(raise_exception=True)
        data = serializer.validated_data
        services.verify_code(data["phone"], data["code"])
        user, is_new = services.get_or_create_user(data["phone"], data["full_name"], data.get("language", ""))
        if not user.is_active:
            raise ApiError("account_disabled", "This account is disabled.", status.HTTP_403_FORBIDDEN)
        tokens = services.start_session(user, request.headers.get("User-Agent", ""))
        return Response({**tokens, "is_new": is_new, "user": UserSerializer(user).data})


class RefreshView(APIView):
    """New access token. Answers 401 session_ended after logout or when the account is disabled."""

    permission_classes = [AllowAny]
    authentication_classes = []
    throttle_scope = "auth"

    @extend_schema(request=RefreshSerializer, responses=AccessSerializer, tags=["auth"])
    def post(self, request):
        serializer = RefreshSerializer(data=request.data)
        serializer.is_valid(raise_exception=True)
        return Response(services.refresh_access(serializer.validated_data["refresh"]))


class LogoutView(APIView):
    """End this sign-in. Its refresh token stops working at once."""

    @extend_schema(request=None, responses={204: None}, tags=["auth"])
    def post(self, request):
        session_id = request.auth.get("sid") if request.auth is not None else None
        if session_id:
            services.end_session(session_id)
        return Response(status=status.HTTP_204_NO_CONTENT)


@extend_schema(tags=["auth"])
class MeView(generics.RetrieveUpdateAPIView):
    """The signed-in adult's own profile."""

    serializer_class = UserSerializer
    http_method_names = ["get", "patch", "head", "options"]

    def get_object(self):
        return self.request.user


class PushTokenView(APIView):
    @extend_schema(request=PushTokenSerializer, responses={204: None}, tags=["auth"])
    def put(self, request):
        """The parent app's Firebase token for this sign-in. Send after sign-in and whenever Firebase renews it."""
        serializer = PushTokenSerializer(data=request.data)
        serializer.is_valid(raise_exception=True)
        session_id = request.auth.get("sid") if request.auth is not None else None
        if not session_id:
            raise ApiError("no_session", "This token has no sign-in session.")
        services.set_push_token(session_id, serializer.validated_data["fcm_token"])
        return Response(status=status.HTTP_204_NO_CONTENT)


class DeleteAccountView(APIView):
    @extend_schema(request=DeleteAccountSerializer, responses={204: None}, tags=["auth"])
    def post(self, request):
        """Delete the account. Families where this adult is the only parent are deleted with all their data."""
        serializer = DeleteAccountSerializer(data=request.data)
        serializer.is_valid(raise_exception=True)
        services.delete_account(request.user)
        return Response(status=status.HTTP_204_NO_CONTENT)


class CodeResetView(APIView):
    @extend_schema(request=None, responses={204: None}, tags=["auth"])
    def post(self, request):
        """The app's own code (its lock) was reset on a phone after a new sign-in: every adult of the
        user's families hears it, so a reset by someone holding the phone does not go unnoticed."""
        from families.models import Membership
        from push import services as push

        name = request.user.full_name or request.user.phone
        for family_id in Membership.objects.filter(user=request.user).values_list("family_id", flat=True):
            push.notify_parents(family_id, "app_code_reset", {"name": name}, roles=push.ALL_ADULTS)
        return Response(status=status.HTTP_204_NO_CONTENT)
