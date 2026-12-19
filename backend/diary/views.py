from django.db import transaction
from django.db.models import Q
from django.utils import timezone
from drf_spectacular.utils import extend_schema
from rest_framework.exceptions import NotFound
from rest_framework.response import Response
from rest_framework.views import APIView

from activity import locate
from families.access import get_child
from families.authentication import DeviceAuthentication, IsApprovedDevice

from . import services, videos
from .models import Grade, HiddenVideo, Homework, Subject
from .serializers import (
    DeviceDoneSerializer,
    DeviceGradeSerializer,
    DeviceHomeworkSerializer,
    DiarySerializer,
    GradeSerializer,
    HiddenVideoSerializer,
    HideVideoSerializer,
    HomeworkChangeSerializer,
    HomeworkSerializer,
    NewGradeSerializer,
    NewHomeworkSerializer,
    NewSubjectSerializer,
    SubjectChangeSerializer,
    TimetableSerializer,
    VideosSerializer,
)


def diary(child):
    return Response(DiarySerializer(services.snapshot(child)).data)


def changed(child):
    transaction.on_commit(lambda: services.changed(child.id))
    return diary(child)


class DiaryView(APIView):
    @extend_schema(responses=DiarySerializer, tags=["diary"])
    def get(self, request, child_id):
        """The child's school diary: subjects with averages, the week, homework and the latest marks."""
        return diary(get_child(request.user, child_id))


class SubjectsView(APIView):
    @extend_schema(request=NewSubjectSerializer, responses=DiarySerializer, tags=["diary"])
    def post(self, request, child_id):
        """Add a subject. Parents only."""
        child = get_child(request.user, child_id, write=True)
        serializer = NewSubjectSerializer(data=request.data)
        serializer.is_valid(raise_exception=True)
        services.add_subject(child, serializer.validated_data["name"])
        return changed(child)


class SubjectView(APIView):
    def subject(self, request, child_id, subject_id):
        child = get_child(request.user, child_id, write=True)
        subject = Subject.objects.filter(child=child, pk=subject_id).first()
        if subject is None:
            raise NotFound()
        return child, subject

    @extend_schema(request=SubjectChangeSerializer, responses=DiarySerializer, tags=["diary"])
    def patch(self, request, child_id, subject_id):
        """Rename a subject, or set the parents' own mark, "not interested" and its topic. Parents only."""
        child, subject = self.subject(request, child_id, subject_id)
        serializer = SubjectChangeSerializer(data=request.data)
        serializer.is_valid(raise_exception=True)
        services.change_subject(subject, serializer.validated_data)
        return changed(child)

    @extend_schema(responses=DiarySerializer, tags=["diary"])
    def delete(self, request, child_id, subject_id):
        """Remove a subject with its lessons, homework and marks. Parents only."""
        child, subject = self.subject(request, child_id, subject_id)
        subject.delete()
        return changed(child)


class TimetableView(APIView):
    @extend_schema(request=TimetableSerializer, responses=DiarySerializer, tags=["diary"])
    def put(self, request, child_id):
        """The whole week's timetable at once. Parents only."""
        child = get_child(request.user, child_id, write=True)
        serializer = TimetableSerializer(data=request.data)
        serializer.is_valid(raise_exception=True)
        with transaction.atomic():
            services.set_timetable(child, serializer.validated_data["lessons"])
        return changed(child)


class HomeworkListView(APIView):
    @extend_schema(request=NewHomeworkSerializer, responses=DiarySerializer, tags=["diary"])
    def post(self, request, child_id):
        """Add homework. Parents only."""
        child = get_child(request.user, child_id, write=True)
        serializer = NewHomeworkSerializer(data=request.data)
        serializer.is_valid(raise_exception=True)
        data = serializer.validated_data
        Homework.objects.create(child=child, subject=services.subject_of(child, data["subject"]), due_date=data["due_date"], text=data["text"].strip())
        return changed(child)


class HomeworkView(APIView):
    def homework(self, request, child_id, homework_id):
        child = get_child(request.user, child_id, write=True)
        homework = Homework.objects.filter(child=child, pk=homework_id).first()
        if homework is None:
            raise NotFound()
        return child, homework

    @extend_schema(request=HomeworkChangeSerializer, responses=DiarySerializer, tags=["diary"])
    def patch(self, request, child_id, homework_id):
        """Tick homework off, or change its text or day. Parents only."""
        child, homework = self.homework(request, child_id, homework_id)
        serializer = HomeworkChangeSerializer(data=request.data)
        serializer.is_valid(raise_exception=True)
        data = serializer.validated_data
        if "text" in data:
            homework.text = data["text"].strip()
        if "due_date" in data:
            homework.due_date = data["due_date"]
        homework.save()
        if "done" in data:
            services.mark_done(homework, data["done"], timezone.now())
        return changed(child)

    @extend_schema(responses=DiarySerializer, tags=["diary"])
    def delete(self, request, child_id, homework_id):
        """Remove homework. Parents only."""
        child, homework = self.homework(request, child_id, homework_id)
        homework.delete()
        return changed(child)


class GradesView(APIView):
    @extend_schema(request=NewGradeSerializer, responses=DiarySerializer, tags=["diary"])
    def post(self, request, child_id):
        """Add a mark. Parents only."""
        child = get_child(request.user, child_id, write=True)
        serializer = NewGradeSerializer(data=request.data)
        serializer.is_valid(raise_exception=True)
        data = serializer.validated_data
        subject = services.subject_of(child, data["subject"])
        services.check_grade_date(child, data["date"])
        Grade.objects.create(child=child, subject=subject, date=data["date"], value=data["value"], note=data["note"].strip())
        return changed(child)


class GradeView(APIView):
    @extend_schema(responses=DiarySerializer, tags=["diary"])
    def delete(self, request, child_id, grade_id):
        """Remove a mark. Parents only."""
        child = get_child(request.user, child_id, write=True)
        grade = Grade.objects.filter(child=child, pk=grade_id).first()
        if grade is None:
            raise NotFound()
        grade.delete()
        return changed(child)


def lang_of(request) -> str:
    return request.query_params.get("lang", "uz")


class VideosView(APIView):
    @extend_schema(responses=VideosSerializer, tags=["diary"])
    def get(self, request, child_id):
        """The child's video lessons today: more of them for the weaker subjects. ?lang=uz|ru|en"""
        child = get_child(request.user, child_id)
        return Response(VideosSerializer(videos.feed(child, lang_of(request))).data)


class HiddenVideosView(APIView):
    @extend_schema(responses=HiddenVideoSerializer(many=True), tags=["diary"])
    def get(self, request, child_id):
        """The video lessons the parents took out."""
        child = get_child(request.user, child_id)
        return Response(HiddenVideoSerializer(HiddenVideo.objects.filter(child=child).order_by("-created_at"), many=True).data)

    @extend_schema(request=HideVideoSerializer, responses=HiddenVideoSerializer(many=True), tags=["diary"])
    def post(self, request, child_id):
        """Take a video out of the child's lessons (hidden true), or put it back. Parents only."""
        child = get_child(request.user, child_id, write=True)
        serializer = HideVideoSerializer(data=request.data)
        serializer.is_valid(raise_exception=True)
        data = serializer.validated_data
        if data["hidden"]:
            HiddenVideo.objects.update_or_create(child=child, video=data["video"], defaults={"title": data["title"]})
        else:
            HiddenVideo.objects.filter(child=child, video=data["video"]).delete()
        transaction.on_commit(lambda: services.changed(child.id))
        return Response(HiddenVideoSerializer(HiddenVideo.objects.filter(child=child).order_by("-created_at"), many=True).data)


# --- Child app ------------------------------------------------------------------------------


class DeviceView(APIView):
    authentication_classes = [DeviceAuthentication]
    permission_classes = [IsApprovedDevice]


class DeviceDiaryView(DeviceView):
    @extend_schema(responses=DiarySerializer, tags=["device"])
    def get(self, request):
        """The child's diary on the phone."""
        response = Response(DiarySerializer(services.snapshot(request.auth.child)).data)
        return locate.mark(response, request.auth.child_id)


class DeviceVideosView(DeviceView):
    @extend_schema(responses=VideosSerializer, tags=["device"])
    def get(self, request):
        """The child's video lessons today on the phone. ?lang=uz|ru|en"""
        return Response(VideosSerializer(videos.feed(request.auth.child, lang_of(request))).data)


class DeviceHomeworkView(DeviceView):
    @extend_schema(request=DeviceHomeworkSerializer, responses=HomeworkSerializer, tags=["device"])
    def post(self, request):
        """Homework the child wrote down. Sent again later if the phone was offline; saved once."""
        serializer = DeviceHomeworkSerializer(data=request.data)
        serializer.is_valid(raise_exception=True)
        homework = services.homework_from_phone(request.auth.child, serializer.validated_data)
        return Response(HomeworkSerializer(homework).data)


class DeviceDoneView(DeviceView):
    @extend_schema(request=DeviceDoneSerializer, responses=HomeworkSerializer, tags=["device"])
    def post(self, request):
        """The child ticked homework off, or took the tick back."""
        # [homework] is the server's id, or the phone's own id for homework written down on the
        # phone that it has not heard back about yet.
        serializer = DeviceDoneSerializer(data=request.data)
        serializer.is_valid(raise_exception=True)
        key = serializer.validated_data["homework"]
        homework = Homework.objects.filter(Q(pk=key) | Q(client_id=key), child=request.auth.child).first()
        if homework is None:
            raise NotFound()
        services.mark_done(homework, serializer.validated_data["done"], timezone.now())
        return Response(HomeworkSerializer(homework).data)


class DeviceGradeView(DeviceView):
    @extend_schema(request=DeviceGradeSerializer, responses=GradeSerializer, tags=["device"])
    def post(self, request):
        """A mark the child got at school. The parents are told. Sent again later, it is saved once."""
        serializer = DeviceGradeSerializer(data=request.data)
        serializer.is_valid(raise_exception=True)
        grade, created = services.grade_from_phone(request.auth.child, serializer.validated_data)
        if created:
            transaction.on_commit(lambda: services.tell_parents(grade))
        return Response(GradeSerializer(grade).data)
