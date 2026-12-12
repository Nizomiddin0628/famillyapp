"""The test family's kindergarten (families/demo.py calls it): Laylo's group «Quyoshcha» with its
teacher, who signs in with the third test number, and 17 classmates from a family nobody signs
in to, so the teacher's «Bugun» looks like a real morning."""
from datetime import datetime, time, timedelta

from django.utils import timezone

TEACHER_PHONE = "+998000000003"
CODE = "QUYOSH"
CLASSMATES_FAMILY = "Sinov guruhdoshlari"
CLASSMATES = [
    "Madina R.", "Sardor T.", "Ali M.", "Jasur K.", "Nilufar S.", "Bekzod A.", "Dilshoda N.", "Ozoda Q.", "Temur Y.",
    "Sevara B.", "Umid H.", "Zarina E.", "Asadbek O.", "Mohira D.", "Farrux I.", "Gulnoza P.", "Javohir U.",
]
MENU = ["Sutli guruch boʻtqa", "Mastava", "Non va choy", "Olma", "Pechenye"]


def build(parent, laylo, user_factory):
    from families.models import Family

    from . import services
    from .models import Announcement, Attendance, Enrollment, Group, Menu, Note, Reply, StandingNote, Teacher

    teacher = user_factory(TEACHER_PHONE, "Sinov Tarbiyachi", 2)
    Group.objects.filter(teachers__user=teacher).delete()
    Family.objects.filter(name=CLASSMATES_FAMILY, memberships__isnull=True).delete()

    code = CODE if not Group.objects.filter(code=CODE).exists() else services.new_code()
    group = Group.objects.create(
        name="Quyoshcha", place="12-son bogʻcha", code=code, staff_code=services.new_staff_code(), created_by=teacher,
    )
    Teacher.objects.create(group=group, user=teacher, is_lead=True)
    day = services.today()
    Menu.objects.create(group=group, date=day, items=MENU)

    def at(hour, minute):
        return timezone.make_aware(datetime.combine(day, time(hour, minute)), services.ZONE)

    classmates = Family.objects.create(name=CLASSMATES_FAMILY, created_by=teacher)  # nobody is a member
    children = {"Laylo": laylo}
    for name in CLASSMATES:
        children[name] = classmates.children.create(name=name, birth_year=laylo.birth_year)
    enrollments = {}
    for name, child in children.items():
        enrollments[name] = Enrollment.objects.create(
            child=child, group=group, status=Enrollment.Status.ACTIVE, requested_by=parent if name == "Laylo" else None,
            approved_at=at(7, 0) - timedelta(days=30),
        )

    def note(name, kind, created, **fields):
        item = Note.objects.create(enrollment=enrollments[name], author=parent if name == "Laylo" else None, kind=kind, date=day, **fields)
        Note.objects.filter(pk=item.pk).update(created_at=created)
        return item

    food = note("Laylo", Note.Kind.FOOD, at(8, 12), items=["Sutli guruch boʻtqa"], text="Kecha qorni ogʻridi. Oʻrniga boshqa ovqat boʻlsa beravering.",
                seen_at=at(8, 19), seen_by=teacher)
    note("Laylo", Note.Kind.PICKUP, at(8, 14), person="bobosi Abdulla aka", at_time=time(17, 0), seen_at=at(8, 20), seen_by=teacher)
    answer = Reply.objects.create(enrollment=enrollments["Laylo"], note=food, author=teacher, by_teacher=True, text="Tushundim, bugun unga mastava beraman.")
    meal = Reply.objects.create(enrollment=enrollments["Laylo"], author=teacher, by_teacher=True, kind=Reply.Kind.MEAL, text="Tushlikda mastava yedi")
    Reply.objects.filter(pk=answer.pk).update(created_at=at(8, 21))
    Reply.objects.filter(pk=meal.pk).update(created_at=at(12, 35))

    StandingNote.objects.create(enrollment=enrollments["Madina R."], kind=StandingNote.Kind.ALLERGY, text="Allergiya: yongʻoq, asal")
    StandingNote.objects.create(enrollment=enrollments["Sardor T."], kind=StandingNote.Kind.FOOD, text="Sut ichmaydi")
    note("Sardor T.", Note.Kind.MEDICINE, at(7, 50), medicine="Yoʻtal siropi", dose="5 ml", at_time=time(12, 0), text="Ovqatdan keyin.")
    note("Ali M.", Note.Kind.PICKUP, at(7, 55), person="onasi", at_time=time(16, 30))
    note("Jasur K.", Note.Kind.ABSENT, at(7, 30), text="Shamollagan.", span=Note.Span.DAYS, until=day + timedelta(days=(7 - day.weekday()) % 7 or 7))
    note("Nilufar S.", Note.Kind.ABSENT, at(7, 40), text="Oilaviy sabab.")

    for index, name in enumerate(children):
        if name in ("Jasur K.", "Nilufar S."):
            Attendance.objects.create(group=group, child=children[name], date=day, status=Attendance.Status.ABSENT, marked_by=teacher)
        elif name != "Javohir U.":  # one not marked yet
            Attendance.objects.create(group=group, child=children[name], date=day, status=Attendance.Status.PRESENT,
                                      arrived_at=at(8, 0) + timedelta(minutes=index % 25), marked_by=teacher)
    Announcement.objects.create(group=group, author=teacher, text="Dushanba kuni tibbiy koʻrik: bolalarni soat 8:30 gacha olib keling.")
    return group
