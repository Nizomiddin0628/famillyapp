from unittest import mock

from families.models import Family
from push.tests import PushTestCase

from .models import SupportRequest


class SupportTests(PushTestCase):
    def test_parent_writes_to_the_team(self):
        body = {"kind": "problem", "message": "Bola telefoni ulanmayapti", "family": self.family_id, "app_version": "0.1"}
        with mock.patch("support.views.notify_staff") as staff, self.captureOnCommitCallbacks(execute=True):
            response = self.client.post("/api/v1/support/", body, format="json")
        self.assertEqual((response.status_code, response.data["status"]), (201, "new"))
        self.assertIn("Bola telefoni ulanmayapti", staff.call_args.args[0])
        request = SupportRequest.objects.get()
        self.assertEqual((request.user.full_name, request.family_id), ("Dilnoza", self.family.pk))

    def test_not_for_a_strangers_family(self):
        other = Family.objects.create(name="B", created_by=self.family.created_by)
        response = self.client.post("/api/v1/support/", {"message": "x", "family": str(other.pk)}, format="json")
        self.assertEqual(response.data["code"], "invalid_family")

    def test_child_phone_can_write_too(self):
        response = self.phone.post("/api/v1/device/support/", {"message": "Ilova ochilmayapti"}, format="json")
        self.assertEqual(response.status_code, 201, response.data)
        self.assertEqual(SupportRequest.objects.get().family_id, self.family.pk)

    def test_empty_message_is_refused(self):
        self.assertEqual(self.client.post("/api/v1/support/", {"message": ""}, format="json").status_code, 400)
