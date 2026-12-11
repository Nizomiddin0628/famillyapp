import re

from rest_framework import serializers

from .models import Appointment, DoseLog, Medicine

CLOCK = re.compile(r"^([01]\d|2[0-3]):[0-5]\d$")
MAX_TIMES = 8


class MedicineSerializer(serializers.ModelSerializer):
    """A medicine the child takes at the same times every day, from start_date to end_date (null =
    with no end). `stopped` true takes it off the schedule; its history stays."""

    stopped = serializers.BooleanField(required=False, write_only=True, help_text="true = no more doses (kept in the history).")
    active = serializers.SerializerMethodField(help_text="Not stopped and not past its last day.")

    class Meta:
        model = Medicine
        fields = ["id", "name", "dose", "times", "start_date", "end_date", "note", "stopped_at", "stopped", "active"]
        read_only_fields = ["id", "stopped_at"]
        extra_kwargs = {
            "times": {"help_text": 'Times of the day, "HH:MM" in the family\'s time zone, 1 to 8.'},
            "start_date": {"required": False},
        }

    def get_active(self, medicine) -> bool:
        today = self.context.get("today")
        if medicine.stopped_at is not None:
            return False
        return today is None or medicine.end_date is None or medicine.end_date >= today

    def validate_name(self, value):
        value = " ".join(value.split())
        if not value:
            raise serializers.ValidationError("A medicine needs a name.", code="blank")
        return value

    def validate_dose(self, value):
        return " ".join(value.split())

    def validate_times(self, value):
        if not isinstance(value, list) or not value:
            raise serializers.ValidationError("At least one time.", code="required")
        if len(value) > MAX_TIMES:
            raise serializers.ValidationError(f"At most {MAX_TIMES} times a day.", code="max_length")
        times = set()
        for item in value:
            if not isinstance(item, str) or not CLOCK.match(item):
                raise serializers.ValidationError('Times look like "08:30".', code="invalid")
            times.add(item)
        return sorted(times)

    def validate(self, data):
        start = data.get("start_date", getattr(self.instance, "start_date", None))
        end = data.get("end_date", getattr(self.instance, "end_date", None))
        if start and end and end < start:
            raise serializers.ValidationError({"end_date": "The last day is before the first."}, code="invalid")
        return data


class AppointmentSerializer(serializers.ModelSerializer):
    """A doctor's visit or a vaccine. `done` true marks it done (false undoes it)."""

    done = serializers.BooleanField(required=False, write_only=True, help_text="true = it happened, false = not yet.")

    class Meta:
        model = Appointment
        fields = ["id", "kind", "title", "place", "at", "note", "done_at", "done"]
        read_only_fields = ["id", "done_at"]

    def validate_title(self, value):
        value = " ".join(value.split())
        if not value:
            raise serializers.ValidationError("A visit needs a title.", code="blank")
        return value

    def validate_place(self, value):
        return " ".join(value.split())


class DoseSerializer(serializers.Serializer):
    medicine = serializers.UUIDField()
    name = serializers.CharField()
    dose = serializers.CharField()
    date = serializers.DateField()
    time = serializers.CharField()
    state = serializers.ChoiceField(
        choices=["taken", "waiting", "late", "missed"],
        help_text="taken; waiting = its time has not come; late = today, its time passed; missed = an earlier day, not taken.",
    )
    taken_at = serializers.DateTimeField(allow_null=True)
    by = serializers.ChoiceField(choices=["", *DoseLog.By.values], help_text="Who marked it: the child on the phone or an adult.")


class CareSerializer(serializers.Serializer):
    today = serializers.DateField(help_text="Today in the family's time zone.")
    doses = DoseSerializer(many=True, help_text="Today's doses in time order.")
    medicines = MedicineSerializer(many=True, help_text="Every medicine, the stopped and finished ones last.")
    appointments = AppointmentSerializer(many=True, help_text="Visits and vaccines not done yet, the soonest first.")
    history = DoseSerializer(many=True, help_text="Doses of the last 14 days before today, newest first.")
    done = AppointmentSerializer(many=True, help_text="Visits and vaccines already done, newest first (up to 50).")


class MarkDoseSerializer(serializers.Serializer):
    medicine = serializers.UUIDField()
    date = serializers.DateField()
    time = serializers.CharField(max_length=5)
    taken_at = serializers.DateTimeField(required=False, help_text="When it was taken (the phone may send it later). Default: now.")

    def validate_time(self, value):
        if not CLOCK.match(value):
            raise serializers.ValidationError('Times look like "08:30".', code="invalid")
        return value


class DeviceMedicineSerializer(serializers.ModelSerializer):
    class Meta:
        model = Medicine
        fields = ["id", "name", "dose", "times", "start_date", "end_date", "note"]


class TakenSerializer(serializers.Serializer):
    medicine = serializers.UUIDField()
    date = serializers.DateField()
    time = serializers.CharField()


class DeviceAppointmentSerializer(serializers.ModelSerializer):
    class Meta:
        model = Appointment
        fields = ["id", "kind", "title", "place", "at"]


class DeviceCareSerializer(serializers.Serializer):
    """What the child's phone needs to remind the child, even with no internet."""

    server_time = serializers.DateTimeField()
    today = serializers.DateField()
    medicines = DeviceMedicineSerializer(many=True)
    taken = TakenSerializer(many=True, help_text="Doses already taken today and yesterday.")
    appointments = DeviceAppointmentSerializer(many=True, help_text="Visits and vaccines of the next 60 days.")
