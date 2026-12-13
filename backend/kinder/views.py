"""Bog'cha va maktab API: the family's side (children/<id>/kinder/, kinder/enrollments/...) and the
teacher's (kinder/groups/...). The same thread and reply endpoints serve both: the server knows
who is asking."""
from django.db.models import Count, Q
from drf_spectacular.utils import OpenApiParameter, extend_schema
from rest_framework import status
from rest_framework.exceptions import NotFound, PermissionDenied
from rest_framework.response import Response
from rest_framework.views import APIView

from config.errors import ApiError
from families.access import get_child
from families.models import Membership

from . import services
from .models import Attendance, Enrollment, Group, Note, StandingNote, Teacher
from .serializers import (
    AnnouncementAnswerInputSerializer,
    AnnouncementInputSerializer,
    AnnouncementSerializer,
    AttendanceInputSerializer,
    CodeSerializer,
    ContactInputSerializer,
    EnrollmentSerializer,
    GroupChildSerializer,
    GroupHomeworkInputSerializer,
    GroupHomeworkSerializer,
    GroupInputSerializer,
    GroupSerializer,
    InboxItemSerializer,
    MenuSerializer,
    NewCodeSerializer,
    NoteInputSerializer,
    NoteSerializer,
    ReplyInputSerializer,
    ReplySerializer,
    StandingInputSerializer,
    StandingSerializer,
    TeacherDaySerializer,
    ThreadItemSerializer,
)


def group_data(group: Group) -> dict:
    counts = group.enrollments.aggregate(
        children=Count("id", filter=Q(status=Enrollment.Status.ACTIVE)),
        pending=Count("id", filter=Q(status=Enrollment.Status.PENDING)),
    )
    names = [t.user.full_name or t.user.phone for t in group.teachers.select_related("user").order_by("-is_lead", "created_at")]
    return {"id": group.pk, "name": group.name, "place": group.place, "kind": group.kind, "code": group.code, "staff_code": group.staff_code, "teachers": names, **counts}


def attendance_data(row) -> dict | None:
    if row is None:
        return None
    return {"status": row.status, "arrived_at": row.arrived_at, "left_at": row.left_at, "picked_by": row.picked_by}


def thread_data(items) -> list:
    return [
        {"type": kind, "note": obj if kind == "note" else None, "reply": obj if kind == "reply" else None}
        for kind, _, obj in items
    ]


def enrollment_data(enrollment: Enrollment) -> dict:
    day = services.today()
    group = enrollment.group
    items = [item for item in services.thread(enrollment, "parent", days=1, mark_seen=False) if item[1].astimezone(services.ZONE).date() == day]
    attendance = Attendance.objects.filter(group=group, child=enrollment.child, date=day).first() if group else None
    menu = group.menus.filter(date=day).first() if group else None
    news = [
        services.announcement_for_family(item, enrollment)
        for item in (group.announcements.select_related("author").order_by("-created_at")[:3] if group else [])
    ]
    return {
        "id": enrollment.pk,
        "status": enrollment.status,
        "by_sms": enrollment.by_sms,
        "group": {"id": str(group.pk), "name": group.name, "place": group.place, "kind": group.kind} if group else None,
        "teacher": services.teacher_name(enrollment),
        "contact_phone": enrollment.contact_phone,
        "standing": list(enrollment.standing.order_by("created_at")),
        "today": thread_data(items),
        "unread": enrollment.replies.filter(by_teacher=True, seen_at__isnull=True).count(),
        "attendance": attendance_data(attendance),
        "menu": menu.items if menu else [],
        "announcements": news,
    }


# --- The family's side -------------------------------------------------------------------------------


class ChildKinderView(APIView):
    @extend_schema(responses=EnrollmentSerializer(many=True), tags=["kinder"])
    def get(self, request, child_id):
        """The child's kindergarten groups or school classes (and teachers by SMS), with today's notes."""
        child = get_child(request.user, child_id)
        enrollments = child.enrollments.exclude(status=Enrollment.Status.ENDED).select_related("group", "child").order_by("created_at")
        return Response(EnrollmentSerializer([enrollment_data(e) for e in enrollments], many=True).data)


class ChildJoinView(APIView):
    # A code is tried here: the same cap on tries as pairing a phone.
    throttle_scope = "pair"

    @extend_schema(request=CodeSerializer, responses={201: EnrollmentSerializer}, tags=["kinder"])
    def post(self, request, child_id):
        """Join a group with the teacher's 6-letter code; the teacher approves (status pending until then)."""
        serializer = CodeSerializer(data=request.data)
        serializer.is_valid(raise_exception=True)
        enrollment = services.join(request.user, child_id, serializer.validated_data["code"])
        return Response(EnrollmentSerializer(enrollment_data(enrollment)).data, status=status.HTTP_201_CREATED)


class ChildContactView(APIView):
    @extend_schema(request=ContactInputSerializer, responses={201: EnrollmentSerializer}, tags=["kinder"])
    def post(self, request, child_id):
        """A teacher without the app: notes go to this number by SMS."""
        serializer = ContactInputSerializer(data=request.data)
        serializer.is_valid(raise_exception=True)
        data = serializer.validated_data
        enrollment = services.add_contact(request.user, child_id, data["name"], data["phone"])
        return Response(EnrollmentSerializer(enrollment_data(enrollment)).data, status=status.HTTP_201_CREATED)


class EnrollmentView(APIView):
    @extend_schema(responses={204: None}, tags=["kinder"])
    def delete(self, request, enrollment_id):
        """A parent leaves the group (or removes the teacher by SMS); the group's teacher removes the child."""
        enrollment, _role = services.access(request.user, enrollment_id, write=True)
        services.end(enrollment)
        return Response(status=status.HTTP_204_NO_CONTENT)


class NotesView(APIView):
    @extend_schema(request=NoteInputSerializer, responses={201: NoteSerializer}, tags=["kinder"])
    def post(self, request, enrollment_id):
        """A parent's note: food (dishes not to give), medicine (name, dose, time), pick-up (who, when),
        absent, or other. span "always" also makes a standing note."""
        enrollment, role = services.access(request.user, enrollment_id, write=True)
        if role != "parent":
            raise PermissionDenied("Teachers answer with a reply.")
        if enrollment.status != Enrollment.Status.ACTIVE:
            raise ApiError("not_approved", "The teacher has not approved the child yet.")
        serializer = NoteInputSerializer(data=request.data)
        serializer.is_valid(raise_exception=True)
        note = services.add_note(request.user, enrollment, serializer.validated_data)
        return Response(NoteSerializer(note).data, status=status.HTTP_201_CREATED)


class ThreadView(APIView):
    @extend_schema(
        parameters=[OpenApiParameter("days", int, description="1–30, default 7.")],
        responses=ThreadItemSerializer(many=True), tags=["kinder"],
    )
    def get(self, request, enrollment_id):
        """Notes and replies of the last days, oldest first. What the other side wrote is marked seen."""
        enrollment, role = services.access(request.user, enrollment_id)
        try:
            days = min(max(int(request.query_params.get("days", services.THREAD_DAYS)), 1), 30)
        except ValueError:
            days = services.THREAD_DAYS
        return Response(ThreadItemSerializer(thread_data(services.thread(enrollment, role, days)), many=True).data)


class RepliesView(APIView):
    @extend_schema(request=ReplyInputSerializer, responses={201: ReplySerializer}, tags=["kinder"])
    def post(self, request, enrollment_id):
        """A message in the thread. A teacher may also mark the day: kind meal, sleep or mood."""
        enrollment, role = services.access(request.user, enrollment_id, write=True)
        serializer = ReplyInputSerializer(data=request.data)
        serializer.is_valid(raise_exception=True)
        data = serializer.validated_data
        note = None
        if data["note"]:
            note = enrollment.notes.filter(pk=data["note"]).first()
            if note is None:
                raise NotFound()
        item = services.reply(request.user, enrollment, role, data["text"], data["kind"], note)
        return Response(ReplySerializer(item).data, status=status.HTTP_201_CREATED)


class StandingView(APIView):
    @extend_schema(request=StandingInputSerializer, responses={201: StandingSerializer}, tags=["kinder"])
    def post(self, request, enrollment_id):
        """A standing note (allergy and the like): on the teacher's screen every day."""
        enrollment, role = services.access(request.user, enrollment_id, write=True)
        if role != "parent":
            raise PermissionDenied()
        serializer = StandingInputSerializer(data=request.data)
        serializer.is_valid(raise_exception=True)
        item = StandingNote.objects.create(enrollment=enrollment, author=request.user, **serializer.validated_data)
        return Response(StandingSerializer(item).data, status=status.HTTP_201_CREATED)


class StandingItemView(APIView):
    def item(self, request, enrollment_id, standing_id):
        enrollment, role = services.access(request.user, enrollment_id, write=True)
        if role != "parent":
            raise PermissionDenied()
        item = enrollment.standing.filter(pk=standing_id).first()
        if item is None:
            raise NotFound()
        return item

    @extend_schema(request=StandingInputSerializer, responses=StandingSerializer, tags=["kinder"])
    def patch(self, request, enrollment_id, standing_id):
        item = self.item(request, enrollment_id, standing_id)
        serializer = StandingInputSerializer(data=request.data, partial=True)
        serializer.is_valid(raise_exception=True)
        for key, value in serializer.validated_data.items():
            setattr(item, key, value)
        item.save()
        return Response(StandingSerializer(item).data)

    @extend_schema(responses={204: None}, tags=["kinder"])
    def delete(self, request, enrollment_id, standing_id):
        self.item(request, enrollment_id, standing_id).delete()
        return Response(status=status.HTTP_204_NO_CONTENT)


# --- The teacher's side --------------------------------------------------------------------------------


class GroupsView(APIView):
    @extend_schema(responses=GroupSerializer(many=True), tags=["kinder"])
    def get(self, request):
        """The groups this adult teaches."""
        groups = Group.objects.filter(teachers__user=request.user, is_active=True).order_by("created_at")
        return Response(GroupSerializer([group_data(g) for g in groups], many=True).data)

    @extend_schema(request=GroupInputSerializer, responses={201: GroupSerializer}, tags=["kinder"])
    def post(self, request):
        """A new group or class; its code is for the parents."""
        serializer = GroupInputSerializer(data=request.data)
        serializer.is_valid(raise_exception=True)
        data = serializer.validated_data
        group = services.create_group(request.user, data["name"], data["place"], data["kind"])
        return Response(GroupSerializer(group_data(group)).data, status=status.HTTP_201_CREATED)


class GroupJoinView(APIView):
    # A code is tried here: the same cap on tries as pairing a phone.
    throttle_scope = "pair"

    @extend_schema(request=CodeSerializer, responses={201: GroupSerializer}, tags=["kinder"])
    def post(self, request):
        """A second teacher (an assistant) joins a group with its teachers' code (not the parents' one)."""
        serializer = CodeSerializer(data=request.data)
        serializer.is_valid(raise_exception=True)
        group = services.join_as_teacher(request.user, serializer.validated_data["code"])
        return Response(GroupSerializer(group_data(group)).data, status=status.HTTP_201_CREATED)


class GroupView(APIView):
    @extend_schema(request=GroupInputSerializer, responses=GroupSerializer, tags=["kinder"])
    def patch(self, request, group_id):
        group = services.teacher_group(request.user, group_id)
        serializer = GroupInputSerializer(data=request.data, partial=True)
        serializer.is_valid(raise_exception=True)
        for key, value in serializer.validated_data.items():
            setattr(group, key, value)
        group.save()
        return Response(GroupSerializer(group_data(group)).data)

    @extend_schema(responses={204: None}, tags=["kinder"])
    def delete(self, request, group_id):
        """The group is closed: the parents can no longer write to it."""
        group = services.teacher_group(request.user, group_id)
        group.is_active = False
        group.save(update_fields=["is_active", "updated_at"])
        group.enrollments.exclude(status=Enrollment.Status.ENDED).update(status=Enrollment.Status.ENDED)
        return Response(status=status.HTTP_204_NO_CONTENT)


class GroupCodeView(APIView):
    @extend_schema(request=NewCodeSerializer, responses={201: GroupSerializer}, tags=["kinder"])
    def post(self, request, group_id):
        """A new code: the old one stops working (someone who should not have it got it).
        With staff = true it is the teachers' code that changes, else the parents'."""
        group = services.teacher_group(request.user, group_id)
        serializer = NewCodeSerializer(data=request.data)
        serializer.is_valid(raise_exception=True)
        if serializer.validated_data["staff"]:
            group.staff_code = services.new_staff_code()
            group.save(update_fields=["staff_code", "updated_at"])
        else:
            group.code = services.new_code()
            group.save(update_fields=["code", "updated_at"])
        return Response(GroupSerializer(group_data(group)).data, status=status.HTTP_201_CREATED)


def child_rows(group: Group, enrollments) -> list:
    day = services.today()
    marks = {a.child_id: a for a in Attendance.objects.filter(group=group, date=day)}
    family_ids = {e.child.family_id for e in enrollments}
    members = {}
    for m in Membership.objects.filter(family_id__in=family_ids).select_related("user").order_by("created_at"):
        members.setdefault(m.family_id, []).append({"name": m.user.full_name or "", "phone": m.user.phone, "role": m.role})
    standing = {}
    for s in StandingNote.objects.filter(enrollment__in=enrollments).order_by("created_at"):
        standing.setdefault(s.enrollment_id, []).append(s)
    return [
        {
            "enrollment": e.pk, "child": e.child_id, "name": e.child.name, "birth_year": e.child.birth_year, "status": e.status,
            "parents": members.get(e.child.family_id, []), "standing": standing.get(e.pk, []),
            "attendance": attendance_data(marks.get(e.child_id)),
        }
        for e in enrollments
    ]


class GroupChildrenView(APIView):
    @extend_schema(responses=GroupChildSerializer(many=True), tags=["kinder"])
    def get(self, request, group_id):
        """The children (joined and waiting), their parents' names and numbers, and standing notes."""
        group = services.teacher_group(request.user, group_id)
        enrollments = services.children_of(group, (Enrollment.Status.PENDING, Enrollment.Status.ACTIVE))
        return Response(GroupChildSerializer(child_rows(group, enrollments), many=True).data)


class ApproveView(APIView):
    @extend_schema(request=None, responses={200: None}, tags=["kinder"])
    def post(self, request, enrollment_id):
        enrollment = Enrollment.objects.select_related("group", "child").filter(pk=enrollment_id, status=Enrollment.Status.PENDING).first()
        if enrollment is None or not Teacher.objects.filter(group_id=enrollment.group_id, user=request.user).exists():
            raise NotFound()
        services.approve(request.user, enrollment)
        return Response({"status": enrollment.status})


class DeclineView(APIView):
    @extend_schema(request=None, responses={204: None}, tags=["kinder"])
    def post(self, request, enrollment_id):
        enrollment = Enrollment.objects.filter(pk=enrollment_id, status=Enrollment.Status.PENDING).first()
        if enrollment is None or not Teacher.objects.filter(group_id=enrollment.group_id, user=request.user).exists():
            raise NotFound()
        services.end(enrollment)
        return Response(status=status.HTTP_204_NO_CONTENT)


class TodayView(APIView):
    @extend_schema(responses=TeacherDaySerializer, tags=["kinder"])
    def get(self, request, group_id):
        """The teacher's «Bugun»: attendance, and today's food, medicine, pick-ups and absences."""
        group = services.teacher_group(request.user, group_id)
        day = services.day_of(group)
        enrollments = [row["enrollment"] for row in day["children"]]
        data = {
            **day,
            "group": group_data(group),
            "children": child_rows(group, enrollments),
            "standing": [{"child": s.enrollment.child.name, "enrollment": str(s.enrollment_id), "kind": s.kind, "text": s.text} for s in day["standing"]],
        }
        return Response(TeacherDaySerializer(data).data)


class AttendanceView(APIView):
    @extend_schema(request=AttendanceInputSerializer, responses=None, tags=["kinder"])
    def post(self, request, group_id):
        """Came, absent or picked up (with who): the family gets a push for came and picked up."""
        group = services.teacher_group(request.user, group_id)
        serializer = AttendanceInputSerializer(data=request.data)
        serializer.is_valid(raise_exception=True)
        data = serializer.validated_data
        row = services.mark(request.user, group, data["child"], data["status"], data["picked_by"])
        return Response(attendance_data(row))


class NoteSeenView(APIView):
    def note(self, request, note_id):
        note = Note.objects.select_related("enrollment__child", "enrollment__group").filter(pk=note_id).first()
        if note is None or not Teacher.objects.filter(group_id=note.enrollment.group_id, user=request.user).exists():
            raise NotFound()
        return note

    @extend_schema(request=None, responses=NoteSerializer, tags=["kinder"])
    def post(self, request, note_id):
        """The teacher's «Koʻrdim»."""
        return Response(NoteSerializer(services.seen(request.user, self.note(request, note_id))).data)


class NoteDoneView(NoteSeenView):
    @extend_schema(request=None, responses=NoteSerializer, tags=["kinder"])
    def post(self, request, note_id):
        """The teacher's «Berdim» (medicine given): the family gets a push."""
        return Response(NoteSerializer(services.done(request.user, self.note(request, note_id))).data)


class InboxView(APIView):
    @extend_schema(responses=InboxItemSerializer(many=True), tags=["kinder"])
    def get(self, request, group_id):
        """Per child: the last note or message and how many the teacher has not seen."""
        group = services.teacher_group(request.user, group_id)
        rows = []
        for e in services.children_of(group):
            last_note = e.notes.order_by("-created_at").first()
            last_reply = e.replies.order_by("-created_at").first()
            last = max([x for x in (last_note, last_reply) if x], key=lambda x: x.created_at, default=None)
            unread = e.notes.filter(seen_at__isnull=True).count() + e.replies.filter(by_teacher=False, seen_at__isnull=True).count()
            text = ""
            if isinstance(last, Note):
                text = services.note_text(last, request.user.language)
            elif last is not None:
                text = last.text
            rows.append({"enrollment": e.pk, "child": e.child.name, "last": text, "last_at": last.created_at if last else None, "unread": unread})
        rows.sort(key=lambda r: (r["unread"] == 0, -(r["last_at"].timestamp() if r["last_at"] else 0)))
        return Response(InboxItemSerializer(rows, many=True).data)


class MenuView(APIView):
    @extend_schema(request=MenuSerializer, responses=MenuSerializer, tags=["kinder"])
    def put(self, request, group_id):
        """Today's menu: the parents pick from it what the child must not get."""
        group = services.teacher_group(request.user, group_id)
        serializer = MenuSerializer(data=request.data)
        serializer.is_valid(raise_exception=True)
        menu = services.set_menu(group, [i.strip() for i in serializer.validated_data["items"] if i.strip()])
        return Response({"items": menu.items})


class AnnouncementsView(APIView):
    @extend_schema(responses=AnnouncementSerializer(many=True), tags=["kinder"])
    def get(self, request, group_id):
        """The group's announcements, with who has seen each and how the families answered."""
        group = services.teacher_group(request.user, group_id)
        children = services.active_children(group)
        items = group.announcements.select_related("author").prefetch_related("answers").order_by("-created_at")[:30]
        return Response(AnnouncementSerializer([services.announcement_for_teacher(i, children) for i in items], many=True).data)

    @extend_schema(request=AnnouncementInputSerializer, responses={201: AnnouncementSerializer}, tags=["kinder"])
    def post(self, request, group_id):
        """To every family of the group: a push and the parents' Bog'cha card. With ask, the parents answer yes or no."""
        group = services.teacher_group(request.user, group_id)
        serializer = AnnouncementInputSerializer(data=request.data)
        serializer.is_valid(raise_exception=True)
        data = serializer.validated_data
        item = services.announce(request.user, group, data["text"], ask=data["ask"])
        children = services.active_children(group)
        return Response(AnnouncementSerializer(services.announcement_for_teacher(item, children)).data, status=status.HTTP_201_CREATED)


class AnnouncementAnswerView(APIView):
    @extend_schema(request=AnnouncementAnswerInputSerializer, responses=AnnouncementSerializer, tags=["kinder"])
    def post(self, request, announcement_id):
        """A parent saw the announcement ("seen") or answered its question ("yes" / "no") for one child."""
        serializer = AnnouncementAnswerInputSerializer(data=request.data)
        serializer.is_valid(raise_exception=True)
        data = serializer.validated_data
        row = services.answer_announcement(request.user, announcement_id, data["enrollment"], data["answer"])
        return Response(AnnouncementSerializer(services.announcement_for_family(row.announcement, row.enrollment)).data)


class GroupHomeworkView(APIView):
    @extend_schema(responses=GroupHomeworkSerializer(many=True), tags=["kinder"])
    def get(self, request, group_id):
        """The class homework the group's teachers gave, newest first, with how many children have done it."""
        group = services.teacher_group(request.user, group_id)
        items = group.homework.select_related("author")[:40]
        return Response(GroupHomeworkSerializer([services.homework_data(i) for i in items], many=True).data)

    @extend_schema(request=GroupHomeworkInputSerializer, responses={201: GroupHomeworkSerializer}, tags=["kinder"])
    def post(self, request, group_id):
        """Homework for the whole class: it lands in every child's Kundalik and the families hear of it."""
        group = services.teacher_group(request.user, group_id)
        serializer = GroupHomeworkInputSerializer(data=request.data)
        serializer.is_valid(raise_exception=True)
        data = serializer.validated_data
        item = services.give_homework(request.user, group, data["subject"], data["text"], data["due_date"])
        return Response(GroupHomeworkSerializer(services.homework_data(item)).data, status=status.HTTP_201_CREATED)


class GroupHomeworkItemView(APIView):
    @extend_schema(responses={204: None}, tags=["kinder"])
    def delete(self, request, group_id, homework_id):
        """Takes the homework back, from every child's Kundalik too."""
        group = services.teacher_group(request.user, group_id)
        services.remove_homework(group, homework_id)
        return Response(status=status.HTTP_204_NO_CONTENT)

