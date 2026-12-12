from rest_framework import serializers

from accounts.serializers import PhoneField

from .models import Attendance, Group, Note, Reply, StandingNote


class GroupInputSerializer(serializers.Serializer):
    name = serializers.CharField(max_length=80)
    place = serializers.CharField(max_length=120, required=False, allow_blank=True, default="")
    kind = serializers.ChoiceField(choices=Group.Kind.choices, default=Group.Kind.KINDERGARTEN)


class GroupSerializer(serializers.Serializer):
    id = serializers.UUIDField()
    name = serializers.CharField()
    place = serializers.CharField()
    kind = serializers.CharField()
    code = serializers.CharField(help_text="Teachers only: parents join with it.")
    staff_code = serializers.CharField(help_text="Teachers only: a second teacher joins with it.")
    children = serializers.IntegerField()
    pending = serializers.IntegerField()
    teachers = serializers.ListField(child=serializers.CharField())


class CodeSerializer(serializers.Serializer):
    code = serializers.CharField(max_length=8)


class NewCodeSerializer(serializers.Serializer):
    staff = serializers.BooleanField(default=False, help_text="true: a new teachers' code instead of a new parents' code.")


class ContactInputSerializer(serializers.Serializer):
    name = serializers.CharField(max_length=80)
    phone = PhoneField()


class StandingSerializer(serializers.Serializer):
    id = serializers.UUIDField()
    kind = serializers.ChoiceField(choices=StandingNote.Kind.choices)
    text = serializers.CharField()


class StandingInputSerializer(serializers.Serializer):
    kind = serializers.ChoiceField(choices=StandingNote.Kind.choices, default=StandingNote.Kind.OTHER)
    text = serializers.CharField(max_length=300)


class NoteInputSerializer(serializers.Serializer):
    kind = serializers.ChoiceField(choices=Note.Kind.choices)
    text = serializers.CharField(max_length=500, required=False, allow_blank=True, default="")
    items = serializers.ListField(child=serializers.CharField(max_length=80), max_length=12, required=False, default=list,
                                  help_text="Food: dishes of today's menu not to give.")
    medicine = serializers.CharField(max_length=120, required=False, allow_blank=True, default="")
    dose = serializers.CharField(max_length=60, required=False, allow_blank=True, default="")
    at_time = serializers.TimeField(required=False, allow_null=True, default=None, help_text="Medicine or pick-up time, HH:MM.")
    person = serializers.CharField(max_length=80, required=False, allow_blank=True, default="")
    span = serializers.ChoiceField(choices=Note.Span.choices, default=Note.Span.TODAY)
    until = serializers.DateField(required=False, allow_null=True, default=None)
    sms_wanted = serializers.BooleanField(required=False, default=False, help_text="SMS the teacher if not seen in 15 minutes.")


class NoteSerializer(serializers.Serializer):
    id = serializers.UUIDField()
    kind = serializers.CharField()
    text = serializers.CharField()
    items = serializers.ListField(child=serializers.CharField())
    medicine = serializers.CharField()
    dose = serializers.CharField()
    at_time = serializers.TimeField(allow_null=True)
    person = serializers.CharField()
    span = serializers.CharField()
    date = serializers.DateField()
    until = serializers.DateField(allow_null=True)
    sms_wanted = serializers.BooleanField()
    sms_sent_at = serializers.DateTimeField(allow_null=True)
    seen_at = serializers.DateTimeField(allow_null=True)
    done_at = serializers.DateTimeField(allow_null=True)
    created_at = serializers.DateTimeField()
    author = serializers.CharField(source="author_name")
    child = serializers.CharField(source="enrollment.child.name")
    enrollment = serializers.UUIDField(source="enrollment_id")


class ReplyInputSerializer(serializers.Serializer):
    text = serializers.CharField(max_length=500)
    kind = serializers.ChoiceField(choices=Reply.Kind.choices, default=Reply.Kind.TEXT, help_text="Teachers: meal, sleep, mood.")
    note = serializers.UUIDField(required=False, allow_null=True, default=None)


class ReplySerializer(serializers.Serializer):
    id = serializers.UUIDField()
    kind = serializers.CharField()
    text = serializers.CharField()
    by_teacher = serializers.BooleanField()
    author = serializers.CharField(source="author_name")
    note = serializers.UUIDField(source="note_id", allow_null=True)
    seen_at = serializers.DateTimeField(allow_null=True)
    created_at = serializers.DateTimeField()


class ThreadItemSerializer(serializers.Serializer):
    type = serializers.ChoiceField(choices=["note", "reply"])
    note = NoteSerializer(allow_null=True)
    reply = ReplySerializer(allow_null=True)


class AttendanceSerializer(serializers.Serializer):
    status = serializers.ChoiceField(choices=Attendance.Status.choices)
    arrived_at = serializers.DateTimeField(allow_null=True)
    left_at = serializers.DateTimeField(allow_null=True)
    picked_by = serializers.CharField()


class AnswerCountsSerializer(serializers.Serializer):
    total = serializers.IntegerField(help_text="Children in the group now.")
    seen = serializers.IntegerField()
    yes = serializers.IntegerField()
    no = serializers.IntegerField()


class AnnouncementSerializer(serializers.Serializer):
    id = serializers.UUIDField()
    text = serializers.CharField()
    author = serializers.CharField()
    created_at = serializers.DateTimeField()
    ask = serializers.BooleanField(help_text="The teacher asks the parents to answer yes or no.")
    seen = serializers.BooleanField(help_text="For a family: they have seen it.")
    answer = serializers.CharField(help_text="For a family: yes, no or empty.")
    counts = AnswerCountsSerializer(allow_null=True, help_text="For the teacher: how the class answered.")
    waiting = serializers.ListField(
        child=serializers.CharField(), allow_null=True,
        help_text="For the teacher: the children whose family has not answered (or not seen it, with no question).",
    )


class EnrollmentSerializer(serializers.Serializer):
    """A child's group (or teacher by SMS), as the family sees it."""

    id = serializers.UUIDField()
    status = serializers.CharField()
    by_sms = serializers.BooleanField(help_text="The teacher has no app: notes go by SMS.")
    group = serializers.DictField(allow_null=True, help_text="id, name, place, kind")
    teacher = serializers.CharField(help_text="The teacher's name.")
    contact_phone = serializers.CharField(help_text="By SMS: the teacher's number.")
    standing = StandingSerializer(many=True)
    today = ThreadItemSerializer(many=True, help_text="Today's notes and replies, oldest first.")
    unread = serializers.IntegerField(help_text="The teacher's replies not seen yet.")
    attendance = AttendanceSerializer(allow_null=True)
    menu = serializers.ListField(child=serializers.CharField(), help_text="Today's menu, as the teacher put it.")
    announcements = AnnouncementSerializer(many=True, help_text="The group's last three.")


class AttendanceInputSerializer(serializers.Serializer):
    child = serializers.UUIDField()
    status = serializers.ChoiceField(choices=Attendance.Status.choices)
    picked_by = serializers.CharField(max_length=80, required=False, allow_blank=True, default="")


class MenuSerializer(serializers.Serializer):
    items = serializers.ListField(child=serializers.CharField(max_length=80), max_length=20)


class AnnouncementInputSerializer(serializers.Serializer):
    text = serializers.CharField(max_length=1000)
    ask = serializers.BooleanField(required=False, default=False)


class AnnouncementAnswerInputSerializer(serializers.Serializer):
    enrollment = serializers.UUIDField()
    answer = serializers.ChoiceField(choices=["seen", "yes", "no"])


class GroupHomeworkSerializer(serializers.Serializer):
    id = serializers.UUIDField()
    subject = serializers.CharField()
    text = serializers.CharField()
    due_date = serializers.DateField()
    author = serializers.CharField()
    created_at = serializers.DateTimeField()
    total = serializers.IntegerField(help_text="Children who got it.")
    done = serializers.IntegerField(help_text="Of them, how many marked it done.")


class GroupHomeworkInputSerializer(serializers.Serializer):
    subject = serializers.CharField(max_length=60)
    text = serializers.CharField(max_length=500)
    due_date = serializers.DateField()


class ParentSerializer(serializers.Serializer):
    name = serializers.CharField()
    phone = serializers.CharField()
    role = serializers.CharField()


class GroupChildSerializer(serializers.Serializer):
    enrollment = serializers.UUIDField()
    child = serializers.UUIDField()
    name = serializers.CharField()
    birth_year = serializers.IntegerField(allow_null=True)
    status = serializers.CharField()
    parents = ParentSerializer(many=True)
    standing = StandingSerializer(many=True)
    attendance = AttendanceSerializer(allow_null=True)


class TeacherDaySerializer(serializers.Serializer):
    date = serializers.DateField()
    group = GroupSerializer()
    counts = serializers.DictField(child=serializers.IntegerField(), help_text="present, absent, unmarked, total")
    children = GroupChildSerializer(many=True)
    notes = NoteSerializer(many=True, help_text="Today's (and lasting) notes of the group's children.")
    standing = serializers.ListField(child=serializers.DictField(), help_text="child, enrollment, kind, text")
    menu = serializers.ListField(child=serializers.CharField())
    unread = serializers.IntegerField()
    pending = serializers.IntegerField(help_text="Join requests waiting.")


class InboxItemSerializer(serializers.Serializer):
    enrollment = serializers.UUIDField()
    child = serializers.CharField()
    last = serializers.CharField()
    last_at = serializers.DateTimeField(allow_null=True)
    unread = serializers.IntegerField()
