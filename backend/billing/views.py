from drf_spectacular.utils import extend_schema
from rest_framework.response import Response
from rest_framework.views import APIView

from .models import Plan
from .serializers import PlanSerializer


class PlanListView(APIView):
    @extend_schema(responses=PlanSerializer(many=True), tags=["plans"])
    def get(self, request):
        """Plans with prices and what each includes, for the upgrade screen."""
        return Response(PlanSerializer(Plan.objects.all(), many=True).data)
