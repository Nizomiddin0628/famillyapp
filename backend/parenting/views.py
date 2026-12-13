from drf_spectacular.types import OpenApiTypes
from drf_spectacular.utils import OpenApiParameter, extend_schema
from rest_framework.response import Response
from rest_framework.views import APIView

from families.access import get_membership

from . import services
from .serializers import ParentLessonSerializer, ParentLessonsSerializer

LANG = OpenApiParameter("lang", OpenApiTypes.STR, enum=["uz", "ru", "en"], description="Default: uz.")


class LessonsView(APIView):
    @extend_schema(parameters=[LANG], responses=ParentLessonsSerializer, tags=["parenting"])
    def get(self, request, family_id):
        """Every parent lesson with this adult's progress; the locked ones need Premium."""
        get_membership(request.user, family_id)
        data = services.overview(request.user, family_id, request.query_params.get("lang"))
        return Response(ParentLessonsSerializer(data).data)


class LessonView(APIView):
    @extend_schema(parameters=[LANG], responses=ParentLessonSerializer, tags=["parenting"])
    def get(self, request, family_id, key):
        """One lesson in full; plan_limit when it needs Premium."""
        get_membership(request.user, family_id)
        data = services.detail(request.user, family_id, key, request.query_params.get("lang"))
        return Response(ParentLessonSerializer(data).data)


class LessonReadView(APIView):
    @extend_schema(parameters=[LANG], request=None, responses=ParentLessonSerializer, tags=["parenting"])
    def post(self, request, family_id, key):
        """Mark the lesson read by this adult."""
        get_membership(request.user, family_id)
        data = services.mark_read(request.user, family_id, key, request.query_params.get("lang"))
        return Response(ParentLessonSerializer(data).data)
