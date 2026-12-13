from datetime import timedelta

from django.shortcuts import get_object_or_404
from django.utils import timezone
from drf_spectacular.utils import extend_schema
from rest_framework import status
from rest_framework.response import Response
from rest_framework.views import APIView

from activity import locate
from common.dates import family_today
from config.errors import ApiError
from families.access import get_child
from families.authentication import DeviceAuthentication, IsApprovedDevice

from . import services
from .models import Appointment, DoseLog, Medicine
from .serializers import (
    AppointmentSerializer,
    CareSerializer,
    DeviceCareSerializer,
    DoseSerializer,
    MarkDoseSerializer,
    MedicineSerializer,
)

MAX_MEDICINES = 30  # still taken; finished and stopped ones do not count
MAX_OPEN_APPOINTMENTS = 100


def care_of(child, now=None) -> dict:
    now = now or timezone.now()
    today = family_today(child.family, now)
    medicines = sorted(
        Medicine.objects.filter(child=child),
        key=lambda m: (m.stopped_at is not None or (m.end_date is not None and m.end_date < today), m.name.lower()),
    )
    return {
        "today": today,
        "doses": services.doses(child, today, now),
        "medicines": medicines,
        "appointments": list(Appointment.objects.filter(child=child, done_at__isnull=True)),
        "history": services.history(child, now),
        "done": list(Appointment.objects.filter(child=child, done_at__isnull=False).order_by("-at")[:50]),
    }


class CareView(APIView):
    @extend_schema(responses=CareSerializer, tags=["care"])
    def get(self, request, child_id):
        """The child's medicines with today's doses, visits and vaccines, and the last two weeks."""
        child = get_child(request.user, child_id)
        data = care_of(child)
        return Response(CareSerializer(data, context={"today": data["today"]}).data)


class MedicineListView(APIView):
    @extend_schema(request=MedicineSerializer, responses={201: MedicineSerializer}, tags=["care"])
    def post(self, request, child_id):
        """A new medicine. start_date defaults to today. Parents only."""
        child = get_child(request.user, child_id, write=True)
        serializer = MedicineSerializer(data=request.data)
        serializer.is_valid(raise_exception=True)
        today = family_today(child.family)
        current = Medicine.objects.filter(child=child, stopped_at__isnull=True).exclude(end_date__lt=today).count()
        if current >= MAX_MEDICINES:
            raise ApiError("too_many_medicines", "Too many medicines.", status.HTTP_400_BAD_REQUEST)
        data = serializer.validated_data
        data.pop("stopped", None)
        data.setdefault("start_date", today)
        medicine = Medicine.objects.create(child=child, **data)
        services.changed(child.id)
        return Response(MedicineSerializer(medicine, context={"today": today}).data, status=status.HTTP_201_CREATED)


class MedicineView(APIView):
    def medicine(self, request, child_id, medicine_id, write=True):
        child = get_child(request.user, child_id, write=write)
        return child, get_object_or_404(Medicine, pk=medicine_id, child=child)

    @extend_schema(request=MedicineSerializer, responses=MedicineSerializer, tags=["care"])
    def patch(self, request, child_id, medicine_id):
        """Change a medicine, or stop it ("stopped": true). Parents only."""
        child, medicine = self.medicine(request, child_id, medicine_id)
        serializer = MedicineSerializer(medicine, data=request.data, partial=True)
        serializer.is_valid(raise_exception=True)
        data = dict(serializer.validated_data)
        stopped = data.pop("stopped", None)
        for field, value in data.items():
            setattr(medicine, field, value)
        if stopped is True and medicine.stopped_at is None:
            medicine.stopped_at = timezone.now()
        elif stopped is False:
            medicine.stopped_at = None
        medicine.save()
        services.changed(child.id)
        return Response(MedicineSerializer(medicine, context={"today": family_today(child.family)}).data)

    @extend_schema(responses={204: None}, tags=["care"])
    def delete(self, request, child_id, medicine_id):
        """Delete a medicine and its history (to keep the history, stop it instead). Parents only."""
        child, medicine = self.medicine(request, child_id, medicine_id)
        medicine.delete()
        services.changed(child.id)
        return Response(status=status.HTTP_204_NO_CONTENT)


class DoseView(APIView):
    @extend_schema(request=MarkDoseSerializer, responses=DoseSerializer, tags=["care"])
    def post(self, request, child_id):
        """An adult gave this dose (or saw it taken). Any adult of the family."""
        child = get_child(request.user, child_id)
        serializer = MarkDoseSerializer(data=request.data)
        serializer.is_valid(raise_exception=True)
        data = serializer.validated_data
        medicine = get_object_or_404(Medicine, pk=data["medicine"], child=child)
        services.mark(child, medicine, data["date"], data["time"], DoseLog.By.PARENT, data.get("taken_at"))
        dose = next(d for d in services.doses(child, data["date"], medicines=[medicine]) if d["time"] == data["time"])
        return Response(DoseSerializer(dose).data)


class AppointmentListView(APIView):
    @extend_schema(request=AppointmentSerializer, responses={201: AppointmentSerializer}, tags=["care"])
    def post(self, request, child_id):
        """A new doctor's visit or vaccine. Parents only."""
        child = get_child(request.user, child_id, write=True)
        serializer = AppointmentSerializer(data=request.data)
        serializer.is_valid(raise_exception=True)
        if Appointment.objects.filter(child=child, done_at__isnull=True).count() >= MAX_OPEN_APPOINTMENTS:
            raise ApiError("too_many_appointments", "Too many visits.", status.HTTP_400_BAD_REQUEST)
        data = dict(serializer.validated_data)
        done = data.pop("done", False)
        visit = Appointment.objects.create(child=child, done_at=timezone.now() if done else None, **data)
        services.changed(child.id)
        return Response(AppointmentSerializer(visit).data, status=status.HTTP_201_CREATED)


class AppointmentView(APIView):
    def visit(self, request, child_id, appointment_id):
        child = get_child(request.user, child_id, write=True)
        return child, get_object_or_404(Appointment, pk=appointment_id, child=child)

    @extend_schema(request=AppointmentSerializer, responses=AppointmentSerializer, tags=["care"])
    def patch(self, request, child_id, appointment_id):
        """Change a visit, or mark it done ("done": true). A new time sends its reminders again. Parents only."""
        child, visit = self.visit(request, child_id, appointment_id)
        serializer = AppointmentSerializer(visit, data=request.data, partial=True)
        serializer.is_valid(raise_exception=True)
        data = dict(serializer.validated_data)
        done = data.pop("done", None)
        if "at" in data and data["at"] != visit.at:
            visit.day_notice_at = visit.hour_notice_at = None
        for field, value in data.items():
            setattr(visit, field, value)
        if done is True and visit.done_at is None:
            visit.done_at = timezone.now()
        elif done is False:
            visit.done_at = None
        visit.save()
        services.changed(child.id)
        return Response(AppointmentSerializer(visit).data)

    @extend_schema(responses={204: None}, tags=["care"])
    def delete(self, request, child_id, appointment_id):
        """Delete a visit or a vaccine. Parents only."""
        child, visit = self.visit(request, child_id, appointment_id)
        visit.delete()
        services.changed(child.id)
        return Response(status=status.HTTP_204_NO_CONTENT)


# --- Child app ------------------------------------------------------------------------------


class DeviceView(APIView):
    authentication_classes = [DeviceAuthentication]
    permission_classes = [IsApprovedDevice]


class DeviceCareView(DeviceView):
    @extend_schema(responses=DeviceCareSerializer, tags=["device"])
    def get(self, request):
        """Medicines, taken doses and visits for the phone's own reminders. Fetch after a "care" push and on start."""
        response = Response(DeviceCareSerializer(services.snapshot(request.auth.child)).data)
        return locate.mark(response, request.auth.child_id)


class DeviceDoseView(DeviceView):
    @extend_schema(request=MarkDoseSerializer, responses={204: None}, tags=["device"])
    def post(self, request):
        """The child pressed "Ichdim" (I took it). Sent again later if the phone was offline."""
        child = request.auth.child
        serializer = MarkDoseSerializer(data=request.data)
        serializer.is_valid(raise_exception=True)
        data = serializer.validated_data
        medicine = get_object_or_404(Medicine, pk=data["medicine"], child=child)
        services.mark(child, medicine, data["date"], data["time"], DoseLog.By.CHILD, data.get("taken_at"))
        return Response(status=status.HTTP_204_NO_CONTENT)
