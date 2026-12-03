"""Sog'lom hayot: steps, runs, exercises, the family's table and exercise tasks the phone hands in."""

import uuid
from datetime import timedelta

from django.utils import timezone

from families.models import Child
from rewards.models import PointEntry
from tasks.tests import TaskTestCase

from .models import Workout


class HealthTestCase(TaskTestCase):
    def workout(self, client=None, path="/api/v1/device/workouts/", **fields):
        body = {
            "client_id": str(uuid.uuid4()),
            "kind": "pushup",
            "date": self.today.isoformat(),
            "started_at": timezone.now().isoformat(),
            **fields,
        }
        return (client or self.phone).post(path, body, format="json")

    def family_health(self, client=None):
        answer = (client or self.client).get(f"/api/v1/families/{self.family_id}/health/")
        self.assertEqual(answer.status_code, 200, answer.data)
        return answer.data

    def exercise_task(self, exercise="pushup", target=10, **fields):
        return self.give_task(title="Adjimaniya", exercise=exercise, exercise_target=target, **fields)


class StepsTests(HealthTestCase):
    def test_steps_only_grow_and_fill_the_family_table(self):
        day = self.today.isoformat()
        self.assertEqual(self.phone.put("/api/v1/device/steps/", {"date": day, "steps": 1200}, format="json").status_code, 204)
        # An older count (a second phone, a reset counter) does not take steps away.
        self.phone.put("/api/v1/device/steps/", {"date": day, "steps": 900}, format="json")
        self.assertEqual(self.client.put("/api/v1/me/steps/", {"date": day, "steps": 3000}, format="json").status_code, 204)

        page = self.family_health()
        self.assertEqual(page["date"], day)
        (adult, child) = page["people"]  # most steps first
        self.assertEqual((adult["kind"], adult["steps_today"], adult["steps_goal"]), ("adult", 3000, 8000))
        self.assertEqual((child["kind"], child["name"], child["steps_today"]), ("child", "Amir", 1200))
        self.assertEqual((child["steps_goal"], child["run_goal_m"]), (6000, 2000))
        self.assertEqual(len(child["week"]), 7)
        self.assertEqual(child["week"][-1], {"date": day, "steps": 1200})

    def test_only_the_last_week(self):
        old = (self.today - timedelta(days=8)).isoformat()
        answer = self.phone.put("/api/v1/device/steps/", {"date": old, "steps": 10}, format="json")
        self.assertEqual(answer.data["code"], "invalid_date")
        answer = self.phone.put("/api/v1/device/steps/", {"date": self.today.isoformat(), "steps": -1}, format="json")
        self.assertEqual(answer.data["code"], "validation_error")

    def test_goals(self):
        child = f"/api/v1/children/{self.child_id}/"
        self.assertEqual(self.client.patch(child, {"steps_goal": 7000, "run_goal_m": 1500}, format="json").status_code, 200)
        self.assertEqual(self.client.patch(child, {"steps_goal": 10}, format="json").data["code"], "validation_error")
        self.assertEqual(self.guardian().patch(child, {"steps_goal": 9000}, format="json").status_code, 403)
        self.assertEqual(self.client.patch("/api/v1/me/", {"steps_goal": 10000}, format="json").status_code, 200)
        people = {p["name"]: p for p in self.family_health()["people"]}  # the grandparent is in it too
        self.assertEqual((people["Amir"]["steps_goal"], people["Amir"]["run_goal_m"]), (7000, 1500))
        self.assertEqual(people["Dilnoza"]["steps_goal"], 10000)

    def test_who_may_look(self):
        self.assertEqual(len(self.family_health(self.guardian())["people"]), 3)  # a grandparent sees it, and is in it
        self.assertEqual(self.other_adult().get(f"/api/v1/families/{self.family_id}/health/").status_code, 404)

    def test_queries_do_not_grow(self):
        from django.db import connection
        from django.test.utils import CaptureQueriesContext

        from .services import family_health

        family = self.family
        with CaptureQueriesContext(connection) as before:
            family_health(family)
        self.assertEqual(len(before), 4)
        for i in range(5):
            self.workout(kind="squat", count=i)
            self.workout(client=self.client, path="/api/v1/me/workouts/", kind="run", distance_m=100 * i, seconds=60)
            Child.objects.create(family=family, name=f"Bola {i}")  # past the free plan's limit, straight in the table
        with self.assertNumQueries(4):
            family_health(family)


class WorkoutTests(HealthTestCase):
    def test_a_run_shows_on_both_phones(self):
        answer = self.workout(kind="run", method="gps", distance_m=1240, seconds=511, steps=1540)
        self.assertEqual(answer.status_code, 201, answer.data)
        self.assertEqual(answer.data["task_problem"], "")
        mine = self.phone.get("/api/v1/device/health/").data
        self.assertEqual((mine["me"]["name"], mine["me"]["run_m_today"]), ("Amir", 1240))
        run = mine["me"]["workouts_today"][0]
        self.assertEqual((run["kind"], run["seconds"], run["steps"], run["method"]), ("run", 511, 1540, "gps"))
        self.assertEqual(len(mine["people"]), 2)  # the child sees the family's table too
        child = next(p for p in self.family_health()["people"] if p["kind"] == "child")
        self.assertEqual((child["run_m_today"], child["run_m_week"]), (1240, 1240))

    def test_a_retry_saves_nothing_twice(self):
        client_id = str(uuid.uuid4())
        self.assertEqual(self.workout(client_id=client_id, count=12).status_code, 201)
        again = self.workout(client_id=client_id, count=12)
        self.assertEqual(again.status_code, 200)
        self.assertEqual(Workout.objects.filter(client_id=client_id).count(), 1)

    def test_an_adults_own_workout(self):
        answer = self.workout(client=self.client, path="/api/v1/me/workouts/", kind="squat", count=20, task=str(uuid.uuid4()))
        self.assertEqual(answer.status_code, 201, answer.data)
        self.assertIsNone(answer.data["workout"]["task"])  # adults hand in nothing
        adult = next(p for p in self.family_health()["people"] if p["kind"] == "adult")
        self.assertEqual(adult["workouts_today"][0]["count"], 20)

    def test_bad_values_are_refused(self):
        self.assertEqual(self.workout(kind="swim").data["code"], "validation_error")
        self.assertEqual(self.workout(count=100_000).data["code"], "validation_error")
        old = (self.today - timedelta(days=9)).isoformat()
        self.assertEqual(self.workout(date=old).data["code"], "invalid_date")


class ExerciseTaskTests(HealthTestCase):
    def test_counting_to_the_target_hands_the_task_in(self):
        task = self.exercise_task(points=5, requires_photo=True)
        self.assertEqual((task["exercise"], task["exercise_target"], task["category"]), ("pushup", 10, "sport"))
        self.assertFalse(task["requires_photo"])  # the count is the proof

        short = self.workout(count=7, task=task["id"])
        self.assertEqual(short.data["task_problem"], "target_not_reached")
        self.assertIsNone(short.data["workout"]["submission"])
        self.assertEqual(self.client.get(f"/api/v1/families/{self.family_id}/submissions/").data, [])

        done = self.workout(count=10, task=task["id"])
        self.assertEqual(done.status_code, 201, done.data)
        self.assertEqual(done.data["task_problem"], "")
        self.assertIsNotNone(done.data["workout"]["submission"])

        (waiting,) = self.client.get(f"/api/v1/families/{self.family_id}/submissions/").data
        self.assertEqual(waiting["workout"]["kind"], "pushup")
        self.assertEqual((waiting["workout"]["count"], waiting["workout"]["method"]), (10, "sensor"))
        self.assertIsNone(waiting["photo_url"])
        self.assertEqual(self.approve(waiting["id"]).status_code, 200)
        self.assertEqual(PointEntry.objects.filter(child_id=self.child_id).count(), 1)

        # Done once more on the same day: nothing new to review, nothing refused.
        again = self.workout(count=15, task=task["id"])
        self.assertEqual(again.data["task_problem"], "")
        self.assertEqual(again.data["workout"]["submission"], waiting["id"])

    def test_the_phone_lists_it_as_an_exercise(self):
        self.exercise_task(exercise="plank", target=30)
        (item,) = self.phone.get("/api/v1/device/tasks/").data["tasks"]
        self.assertEqual((item["exercise"], item["exercise_target"], item["requires_photo"]), ("plank", 30, False))

    def test_the_plank_counts_seconds(self):
        task = self.exercise_task(exercise="plank", target=30)
        self.assertEqual(self.workout(kind="plank", seconds=25, task=task["id"]).data["task_problem"], "target_not_reached")
        self.assertEqual(self.workout(kind="plank", seconds=35, task=task["id"]).data["task_problem"], "")

    def test_only_by_counting_and_only_the_same_exercise(self):
        task = self.exercise_task()
        refused = self.submit(task["id"])
        self.assertEqual(refused.data["code"], "workout_required")
        self.assertEqual(self.workout(kind="squat", count=30, task=task["id"]).data["task_problem"], "wrong_exercise")
        self.assertEqual(self.workout(count=30, task=str(uuid.uuid4())).data["task_problem"], "not_found")
        ordinary = self.give_task(title="Kitob", requires_photo=False)
        self.assertEqual(self.workout(count=30, task=ordinary["id"]).data["task_problem"], "not_found")

    def test_a_target_is_needed_and_goes_with_the_exercise(self):
        answer = self.client.post(
            f"/api/v1/families/{self.family_id}/tasks/",
            {"child": self.child_id, "title": "Adjimaniya", "exercise": "pushup"},
            format="json",
        )
        self.assertEqual(answer.data["code"], "target_required")
        task = self.exercise_task()
        plain = self.client.patch(f"/api/v1/tasks/{task['id']}/", {"exercise": ""}, format="json")
        self.assertEqual((plain.data["exercise"], plain.data["exercise_target"]), ("", 0))
        self.assertEqual(self.client.patch(f"/api/v1/tasks/{task['id']}/", {"exercise": "squat"}, format="json").data["code"], "target_required")

    def test_an_adults_own_task_is_never_an_exercise(self):
        me = self.client.get("/api/v1/me/").data["id"]
        own = {"title": "Yugurish", "assignee": me, "exercise": "pushup", "exercise_target": 10}
        made = self.client.post(f"/api/v1/families/{self.family_id}/tasks/", own, format="json")
        self.assertEqual(made.status_code, 201, made.data)
        self.assertEqual(made.data["exercise"], "")


class AdultUserTests(HealthTestCase):
    def test_the_highest_count_of_the_day_stays(self):
        self.client.put("/api/v1/me/steps/", {"date": self.today.isoformat(), "steps": 500}, format="json")
        self.client.put("/api/v1/me/steps/", {"date": self.today.isoformat(), "steps": 800}, format="json")
        adult = next(p for p in self.family_health()["people"] if p["kind"] == "adult")
        self.assertEqual(adult["steps_today"], 800)
