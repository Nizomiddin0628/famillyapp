import os
import uuid
from datetime import timedelta

from django.utils import timezone

from accounts import services as accounts
from accounts.models import AuthSession, User
from billing import services as billing
from push.tests import SECOND_PHONE, PushTestCase
from tasks.models import Task

from .models import Child, Family, FamilyInvite, Membership

THIRD_PHONE = "+998935552222"


class InviteTests(PushTestCase):
    def invite(self, role="parent"):
        response = self.client.post(f"/api/v1/families/{self.family_id}/invites/", {"role": role}, format="json")
        self.assertEqual(response.status_code, 201, response.data)
        return response.data

    def test_second_parent_joins_with_a_code(self):
        self.register_token()
        code = self.invite()["code"]
        self.assertEqual(len(code), 8)
        jasur = self.adult_client()
        with self.captureOnCommitCallbacks(execute=True):
            joined = jasur.post("/api/v1/invites/accept/", {"code": code.lower()}, format="json")
        self.assertEqual((joined.status_code, joined.data["role"]), (201, "parent"))
        self.assertEqual([m.title for m in self.pushes("member_joined")], ["Jasur oilaga qo'shildi"])
        family = jasur.get("/api/v1/families/").data[0]
        self.assertEqual(sorted(m["full_name"] for m in family["members"]), ["Dilnoza", "Jasur"])
        self.assertEqual(jasur.post("/api/v1/invites/accept/", {"code": code}, format="json").data["code"], "invalid_invite")

    def test_free_plan_has_room_for_two_adults(self):
        self.adult_client().post("/api/v1/invites/accept/", {"code": self.invite()["code"]}, format="json")
        code = self.invite("guardian")["code"]
        third = self.adult_client(THIRD_PHONE, "Buvi")
        refused = third.post("/api/v1/invites/accept/", {"code": code}, format="json")
        self.assertEqual((refused.status_code, refused.data["code"], refused.data["limit"]), (403, "plan_limit", "adults"))
        billing.grant(self.family, "premium", 30)
        self.assertEqual(third.post("/api/v1/invites/accept/", {"code": code}, format="json").data["role"], "guardian")

    def test_already_member_and_expired(self):
        code = self.invite()["code"]
        self.assertEqual(self.client.post("/api/v1/invites/accept/", {"code": code}, format="json").data["code"], "already_member")
        FamilyInvite.objects.update(expires_at=timezone.now() - timedelta(minutes=1))
        refused = self.adult_client().post("/api/v1/invites/accept/", {"code": code}, format="json")
        self.assertEqual(refused.data["code"], "invalid_invite")

    def test_cancel_and_list(self):
        invite = self.invite()
        self.assertEqual(len(self.client.get(f"/api/v1/families/{self.family_id}/invites/").data), 1)
        self.assertEqual(self.client.delete(f"/api/v1/invites/{invite['id']}/").status_code, 204)
        self.assertEqual(self.client.get(f"/api/v1/families/{self.family_id}/invites/").data, [])

    def test_joining_is_possible_with_a_family_of_ones_own_but_not_without_end(self):
        other = self.adult_client()
        self.assertEqual(other.post("/api/v1/families/", {"name": "Jasurlar"}, format="json").status_code, 201)
        code = self.invite(role="guardian")["code"]
        self.assertEqual(other.post("/api/v1/invites/accept/", {"code": code}, format="json").status_code, 201)
        with self.settings(MAX_FAMILIES_PER_ADULT=2):
            someone = User.objects.create_user(THIRD_PHONE)
            family = Family.objects.create(name="Uchinchi", created_by=someone)
            Membership.objects.create(family=family, user=someone, role="parent")
            invite = FamilyInvite.objects.create(
                family=family, code="ABCDEFGH", role="guardian", created_by=someone,
                expires_at=timezone.now() + timedelta(days=1),
            )
            refused = other.post("/api/v1/invites/accept/", {"code": invite.code}, format="json")
            self.assertEqual((refused.status_code, refused.data["code"]), (409, "too_many_families"))

    def test_guardian_cannot_invite(self):
        self.assertEqual(self.guardian().post(f"/api/v1/families/{self.family_id}/invites/", {}, format="json").status_code, 403)


class MemberTests(PushTestCase):
    def setUp(self):
        super().setUp()
        self.me = User.objects.get(phone="+998901234567")
        self.jasur_client = self.adult_client()
        self.jasur = User.objects.get(phone=SECOND_PHONE)
        Membership.objects.create(family=self.family, user=self.jasur, role="parent")

    def member_url(self, user):
        return f"/api/v1/families/{self.family_id}/members/{user.pk}/"

    def test_change_role_but_keep_one_parent(self):
        response = self.client.patch(self.member_url(self.jasur), {"role": "guardian"}, format="json")
        self.assertEqual(response.data["role"], "guardian")
        refused = self.client.patch(self.member_url(self.me), {"role": "guardian"}, format="json")
        self.assertEqual(refused.data["code"], "last_parent")

    def test_remove_and_leave(self):
        self.assertEqual(self.jasur_client.delete(self.member_url(self.jasur)).status_code, 204)  # leaves
        self.assertEqual(self.client.delete(self.member_url(self.me)).data["code"], "last_parent")
        self.assertEqual(self.jasur_client.get(f"/api/v1/families/{self.family_id}/children/").status_code, 404)

    def test_guardian_cannot_remove_others(self):
        Membership.objects.filter(user=self.jasur).update(role="guardian")
        self.assertEqual(self.jasur_client.delete(self.member_url(self.me)).status_code, 403)

    def test_family_settings(self):
        response = self.client.patch(f"/api/v1/families/{self.family_id}/", {"timezone": "Europe/Moscow", "name": "Bizning oila"}, format="json")
        self.assertEqual((response.data["timezone"], response.data["name"]), ("Europe/Moscow", "Bizning oila"))
        self.assertEqual(self.client.patch(f"/api/v1/families/{self.family_id}/", {"timezone": "Mars/Base"}, format="json").status_code, 400)


class DeleteAccountTests(PushTestCase):
    def delete_me(self, client=None):
        return (client or self.client).post("/api/v1/me/delete/", {"confirm": True}, format="json")

    def test_only_parent_takes_the_family_along(self):
        task = self.give_task()
        self.hand_in(task["id"])
        self.assertEqual(self.client.post("/api/v1/me/delete/", {"confirm": False}, format="json").status_code, 400)
        self.assertEqual(self.delete_me().status_code, 204)
        self.assertFalse(Family.objects.exists())
        self.assertFalse(Child.objects.exists())
        self.assertFalse(Task.objects.exists())
        user = User.objects.get(full_name="", is_active=False)
        self.assertFalse(user.phone.startswith("+"))
        self.assertFalse(AuthSession.objects.filter(user=user, revoked_at__isnull=True).exists())
        self.assertEqual(self.phone.get("/api/v1/device/tasks/").status_code, 401)  # the child's phone is unpaired too
        # The number is free again: signing in makes a brand-new, empty account.
        self.client.credentials()
        session = self.sign_in()
        self.assertTrue(session["is_new"])
        self.assertEqual(self.client.get("/api/v1/families/").data, [])

    def test_photos_go_and_the_phone_is_told(self):
        self.phone_token()
        task = self.give_task(requires_photo=True)
        handed_in = self.upload().data["photo_key"]
        self.submit(task["id"], photo_key=handed_in)
        only_uploaded = self.upload().data["photo_key"]
        with self.captureOnCommitCallbacks(execute=True):
            self.assertEqual(self.delete_me().status_code, 204)
        for key in [handed_in, only_uploaded]:
            self.assertFalse(os.path.exists(os.path.join(self.media, key)), key)
        self.assertEqual([m.token for m in self.pushes("unpaired")], ["child-token"])

    def test_two_deleted_accounts_never_clash(self):
        """Accounts made in the same millisecond share the start of their ids; both must still be deletable."""
        first = User.objects.create_user("+998900000001")
        second = User.objects.create_user("+998900000002")
        twin = uuid.UUID(first.pk.hex[:15] + second.pk.hex[15:])
        User.objects.filter(pk=second.pk).update(id=twin)
        accounts.delete_account(first)
        accounts.delete_account(User.objects.get(pk=twin))
        self.assertEqual(User.objects.filter(is_active=False, phone__startswith="x").count(), 2)

    def test_family_with_another_parent_stays(self):
        jasur = self.adult_client()
        Membership.objects.create(family=self.family, user=User.objects.get(phone=SECOND_PHONE), role="parent")
        self.give_task()
        self.assertEqual(self.delete_me().status_code, 204)
        self.assertEqual(Family.objects.count(), 1)
        self.assertEqual(Task.objects.count(), 1)  # the task the deleted parent gave stays
        members = jasur.get("/api/v1/families/").data[0]["members"]
        self.assertEqual([m["full_name"] for m in members], ["Jasur"])
        self.assertEqual(self.client.get("/api/v1/me/").status_code, 401)
