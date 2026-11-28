from django.conf import settings
from drf_spectacular.utils import extend_schema
from rest_framework import generics, status
from rest_framework.permissions import AllowAny
from rest_framework.response import Response
from rest_framework.views import APIView
from rest_framework_simplejwt.tokens import RefreshToken

from config.errors import ApiError

from . import services
from .serializers import (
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
        refresh = RefreshToken.for_user(user)
        return Response(
            {
                "access": str(refresh.access_token),
                "refresh": str(refresh),
                "is_new": is_new,
                "user": UserSerializer(user).data,
            }
        )


@extend_schema(tags=["auth"])
class MeView(generics.RetrieveUpdateAPIView):
    """The signed-in adult's own profile."""

    serializer_class = UserSerializer
    http_method_names = ["get", "patch", "head", "options"]

    def get_object(self):
        return self.request.user
