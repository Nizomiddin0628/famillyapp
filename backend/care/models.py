"""A child's medicines, doctor's visits and vaccines, with the reminders that go with them.

A medicine is taken at fixed times of the day ("08:00", "20:00") from a first day to a last one.
Each time it is taken, on the child's phone or given by a parent, a DoseLog row records it; a time
with no row was not (yet) taken. A visit or a vaccine is an Appointment at one moment; once it has
happened the parent marks it done, and done vaccines are the child's vaccine record.
"""
from django.db import models

from common.models import BaseModel


class Medicine(BaseModel):
    child = models.ForeignKey("families.Child", on_delete=models.CASCADE, related_name="medicines")
    name = models.CharField(max_length=80)
    dose = models.CharField(max_length=60, blank=True, help_text="How much at a time: 1 tabletka, 5 ml.")
    times = models.JSONField(default=list, help_text='Times of the day, family time: ["08:00", "20:00"].')
    start_date = models.DateField()
    end_date = models.DateField(null=True, blank=True, help_text="The last day. Empty = until stopped.")
    note = models.CharField(max_length=200, blank=True, help_text="After a meal, with water...")
    stopped_at = models.DateTimeField(null=True, blank=True, help_text="Stopped by a parent: no more reminders.")

    class Meta:
        ordering = ["name", "created_at"]

    def __str__(self):
        return self.name

    def on(self, day) -> bool:
        """Is it taken on this day (whatever happened later)?"""
        return self.start_date <= day and (self.end_date is None or day <= self.end_date)


class DoseLog(BaseModel):
    class By(models.TextChoices):
        CHILD = "child", "The child, on the phone"
        PARENT = "parent", "Given by an adult"

    medicine = models.ForeignKey(Medicine, on_delete=models.CASCADE, related_name="doses")
    child = models.ForeignKey("families.Child", on_delete=models.CASCADE, related_name="doses")
    date = models.DateField()
    time = models.CharField(max_length=5)
    taken_at = models.DateTimeField(null=True, blank=True)
    by = models.CharField(max_length=8, choices=By.choices, blank=True)
    late_notified_at = models.DateTimeField(null=True, blank=True, help_text="The parents were told it was not taken.")

    class Meta:
        ordering = ["date", "time"]
        constraints = [models.UniqueConstraint(fields=["medicine", "date", "time"], name="one_dose_log")]
        indexes = [models.Index(fields=["child", "date"], name="care_dose_child_date")]


class Appointment(BaseModel):
    class Kind(models.TextChoices):
        DOCTOR = "doctor", "Doctor's visit"
        VACCINE = "vaccine", "Vaccine"

    child = models.ForeignKey("families.Child", on_delete=models.CASCADE, related_name="appointments")
    kind = models.CharField(max_length=8, choices=Kind.choices, default=Kind.DOCTOR)
    title = models.CharField(max_length=100, help_text="Pediatr, Qizamiqqa qarshi emlash...")
    place = models.CharField(max_length=120, blank=True)
    at = models.DateTimeField()
    note = models.CharField(max_length=300, blank=True)
    done_at = models.DateTimeField(null=True, blank=True, help_text="It happened: a vaccine is now on the record.")
    day_notice_at = models.DateTimeField(null=True, blank=True)
    hour_notice_at = models.DateTimeField(null=True, blank=True)

    class Meta:
        ordering = ["at"]
        indexes = [models.Index(fields=["child", "at"], name="care_appt_child_at")]

    def __str__(self):
        return self.title
