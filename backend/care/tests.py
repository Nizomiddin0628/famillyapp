"""Dori, shifokor va emlash: the schedule, marking doses, the phone's copy and the parents' reminders."""
from datetime import timedelta
from unittest import mock

from django.test import override_settings

from push.tests import PushTestCase

from . import services, views
from .models import Appointment, DoseLog


@override_settings(PUSH_BACKEND="push.backends.MemoryBackend")
class CareTestCase(PushTestCase):
    def at(self, clock, days=0):
        return services.moment(self.family, self.today + timedelta(days=days), clock)

    def clock(self, now):
        """Freeze the care code's clock at this moment."""
        patches = [mock.patch.object(services, "timezone"), mock.patch.object(views, "timezone")]
        for patch in patches:
            fake = patch.start()
            fake.now.return_value = now
            self.addCleanup(patch.stop)

    def add_medicine(self, client=None, **fields):
        body = {"name": "Paratsetamol", "dose": "1 tabletka", "times": ["08:00", "20:00"],
                "start_date": (self.today - timedelta(days=1)).isoformat(), **fields}
        return (client or self.client).post(f"/api/v1/children/{self.child_id}/medicines/", body, format="json")

    def care(self, client=None):
        answer = (client or self.client).get(f"/api/v1/children/{self.child_id}/care/")
        self.assertEqual(answer.status_code, 200, answer.data)
        return answer.data

    def take(self, medicine, clock, days=0, client=None):
        body = {"medicine": medicine, "date": (self.today + timedelta(days=days)).isoformat(), "time": clock}
        return (client or self.phone).post("/api/v1/device/doses/", body, format="json")


class ScheduleTests(CareTestCase):
    def test_a_parent_adds_a_medicine_and_sees_the_day_and_the_history(self):
        answer = self.add_medicine(name="  Paratsetamol ", times=["20:00", "08:00", "08:00"])
        self.assertEqual(answer.status_code, 201, answer.data)
        self.assertEqual((answer.data["name"], answer.data["times"], answer.data["active"]),
                         ("Paratsetamol", ["08:00", "20:00"], True))
        medicine = answer.data["id"]
        self.clock(self.at("09:00"))
        data = self.care()
        self.assertEqual([(d["time"], d["state"]) for d in data["doses"]], [("08:00", "late"), ("20:00", "waiting")])
        self.assertEqual(self.take(medicine, "08:00").status_code, 204)
        self.assertEqual(self.take(medicine, "08:00").status_code, 204)  # pressed twice: still one
        self.assertEqual(DoseLog.objects.count(), 1)
        data = self.care()
        self.assertEqual([(d["time"], d["state"], d["by"]) for d in data["doses"]],
                         [("08:00", "taken", "child"), ("20:00", "waiting", "")])
        # Yesterday's doses were never marked: missed, newest first.
        self.assertEqual([(d["time"], d["state"]) for d in data["history"]], [("20:00", "missed"), ("08:00", "missed")])

    def test_an_adult_marks_a_dose_given_and_a_guardian_may_too_but_may_not_change(self):
        medicine = self.add_medicine(times=["08:00"]).data["id"]
        grandma = self.guardian()
        self.assertEqual(self.add_medicine(client=grandma).status_code, 403)
        self.clock(self.at("10:00"))
        body = {"medicine": medicine, "date": self.today.isoformat(), "time": "08:00"}
        answer = grandma.post(f"/api/v1/children/{self.child_id}/doses/", body, format="json")
        self.assertEqual(answer.status_code, 200, answer.data)
        self.assertEqual((answer.data["state"], answer.data["by"]), ("taken", "parent"))
        self.assertEqual(self.care(grandma)["doses"][0]["state"], "taken")

    def test_wrong_input_is_refused(self):
        self.assertEqual(self.add_medicine(times=["8:00"]).status_code, 400)
        self.assertEqual(self.add_medicine(times=[]).status_code, 400)
        self.assertEqual(self.add_medicine(name="   ").status_code, 400)
        later = (self.today - timedelta(days=3)).isoformat()
        self.assertEqual(self.add_medicine(end_date=later).status_code, 400)
        medicine = self.add_medicine(times=["08:00"]).data["id"]
        self.assertEqual(self.take(medicine, "09:00").data["code"], "no_such_dose")
        self.assertEqual(self.take(medicine, "08:00", days=1).data["code"], "too_late")

    def test_a_stopped_medicine_leaves_the_day_and_the_phone_but_keeps_its_history(self):
        medicine = self.add_medicine(times=["08:00"]).data["id"]
        self.phone_token()
        with self.captureOnCommitCallbacks(execute=True):
            answer = self.client.patch(f"/api/v1/children/{self.child_id}/medicines/{medicine}/", {"stopped": True}, format="json")
        self.assertEqual((answer.status_code, answer.data["active"]), (200, False))
        self.assertTrue(any(m.data.get("what") == "care" for m in self.pushes("sync")))
        self.assertEqual(self.care()["doses"], [])
        self.assertEqual(self.phone.get("/api/v1/device/care/").data["medicines"], [])
        # A medicine stopped today still shows yesterday in the history.
        self.assertEqual([d["state"] for d in self.care()["history"]], ["missed"])


class PhoneTests(CareTestCase):
    def test_the_phone_gets_its_copy(self):
        medicine = self.add_medicine(times=["08:00"]).data["id"]
        self.add_medicine(name="Eski dori", end_date=(self.today - timedelta(days=1)).isoformat())
        self.client.post(f"/api/v1/children/{self.child_id}/appointments/",
                         {"kind": "vaccine", "title": "Qizamiq emlash", "at": self.at("10:00", days=5).isoformat()}, format="json")
        self.take(medicine, "08:00", days=-1)
        data = self.phone.get("/api/v1/device/care/").data
        self.assertEqual([m["name"] for m in data["medicines"]], ["Paratsetamol"])
        self.assertEqual([(t["date"], t["time"]) for t in data["taken"]], [((self.today - timedelta(days=1)).isoformat(), "08:00")])
        self.assertEqual([(a["kind"], a["title"]) for a in data["appointments"]], [("vaccine", "Qizamiq emlash")])


class ReminderTests(CareTestCase):
    def remind(self, now):
        with self.captureOnCommitCallbacks(execute=True):
            return services.remind(now)

    def test_parents_hear_once_about_a_dose_not_taken(self):
        self.register_token()
        late = self.add_medicine(times=["08:00"]).data["id"]
        taken = self.add_medicine(name="Vitamin D", times=["08:10"]).data["id"]
        self.clock(self.at("08:15"))
        self.take(taken, "08:10")
        self.assertEqual(self.remind(self.at("08:20")), 0)  # not half an hour yet
        self.assertEqual(self.remind(self.at("08:45")), 1)
        [told] = self.pushes("dose_late")
        self.assertEqual((told.title, told.body, told.channel), ("Amir dorini ichmadi", "Paratsetamol, soat 08:00. Bola telefonida hali belgilanmagan.", "health"))
        self.assertEqual(self.remind(self.at("08:50")), 0)
        # Taken after all: the history says so.
        self.assertEqual(self.take(late, "08:00").status_code, 204)
        self.assertEqual(self.care()["doses"][0]["state"], "taken")

    def test_a_switched_off_health_push_does_not_come(self):
        self.register_token()
        self.assertEqual(self.client.patch("/api/v1/me/", {"notifications": {"health": False}}, format="json").status_code, 200)
        self.add_medicine(times=["08:00"])
        self.remind(self.at("09:00"))
        self.assertEqual(self.pushes("dose_late"), [])

    def test_a_visit_reminds_a_day_and_an_hour_before(self):
        self.register_token()
        at = self.at("09:00") + timedelta(hours=20)
        answer = self.client.post(f"/api/v1/children/{self.child_id}/appointments/",
                                  {"kind": "doctor", "title": "Tish shifokori", "place": "3-poliklinika", "at": at.isoformat()}, format="json")
        self.assertEqual(answer.status_code, 201, answer.data)
        self.assertEqual(self.remind(at - timedelta(hours=25)), 0)  # more than a day away
        self.assertEqual(self.remind(at - timedelta(hours=20)), 1)
        [day] = self.pushes("visit_day")
        self.assertEqual(day.title, "Eslatma: Tish shifokori")
        self.assertEqual(self.remind(at - timedelta(hours=18)), 0)
        self.assertEqual(self.remind(at - timedelta(minutes=50)), 1)
        [hour] = self.pushes("visit_hour")
        self.assertEqual(hour.title, "Bir soatdan keyin: Tish shifokori")
        self.assertEqual(self.remind(at - timedelta(minutes=40)), 0)
        # A new time reminds again; a done visit does not.
        url = f"/api/v1/children/{self.child_id}/appointments/{answer.data['id']}/"
        self.client.patch(url, {"at": (at + timedelta(days=2)).isoformat()}, format="json")
        visit = Appointment.objects.get()
        self.assertIsNone(visit.hour_notice_at)
        self.client.patch(url, {"done": True}, format="json")
        self.assertEqual(self.remind(at + timedelta(days=2) - timedelta(minutes=30)), 0)
        self.assertEqual([a["title"] for a in self.care()["done"]], ["Tish shifokori"])
