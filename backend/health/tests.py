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
        self.assertEqual((child["week"][-1]["date"], child["week"][-1]["steps"]), (day, 1200))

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


# A loop of about 1.3 km near Tashkent's centre: [lat, lng, seconds], a point every 10 m or so.
def loop(seconds_per_point=4, points=130):
    import math

    out = []
    for i in range(points):
        angle = 2 * math.pi * i / (points - 1)
        out.append([41.3111 + 0.00135 * math.sin(angle), 69.2797 + 0.003 * math.cos(angle), i * seconds_per_point])
    return out


class RouteAndCaloriesTests(HealthTestCase):
    """0.9: runs keep their route; calories from the weight; walking from the steps and the height."""

    def run_body(self, **fields):
        return {"kind": "run", "method": "gps", "seconds": 600, "distance_m": 2000, "steps": 2400, "route": loop(), **fields}

    def test_a_run_keeps_its_route_and_calories(self):
        self.client.patch(f"/api/v1/children/{self.child_id}/", {"weight_kg": 30, "height_cm": 140}, format="json")
        saved = self.workout(**self.run_body())
        self.assertEqual(saved.status_code, 201, saved.data)
        self.assertEqual(saved.data["workout"]["kcal"], 60)  # 1 kcal x 30 kg x 2 km
        self.assertNotIn("route", saved.data["workout"])  # lists stay light
        workout = Workout.objects.get()
        self.assertEqual(len(workout.route), 130)
        self.assertEqual(workout.route[1], [round(41.3111 + 0.00135 * __import__("math").sin(2 * __import__("math").pi / 129), 5), workout.route[1][1], 4])

        day = self.phone.get("/api/v1/device/health/day/").data
        self.assertEqual((day["run_m"], day["runs"], day["exercises"]), (2000, 1, 0))
        self.assertEqual(len(day["workouts"][0]["route"]), 130)
        self.assertEqual((day["weight_kg"], day["height_cm"], day["body_known"]), (30, 140, True))

    def test_only_runs_have_a_route_and_points_stay_on_the_map(self):
        answer = self.workout(kind="pushup", count=10, route=loop(points=3))
        self.assertEqual(answer.data["code"], "invalid_route")
        answer = self.workout(**self.run_body(route=[[95.0, 69.0, 0], [41.0, 69.0, 2], [41.0, 69.0, 4]]))
        self.assertEqual(answer.data["code"], "invalid_route")
        answer = self.workout(**self.run_body(route=[[41.0, 69.0]]))
        self.assertEqual(answer.data["code"], "validation_error")
        self.assertFalse(Workout.objects.exists())
        # Seconds never go back (a phone's clock fix): kept in order.
        self.workout(**self.run_body(route=[[41.0, 69.0, 10], [41.0001, 69.0, 8], [41.0002, 69.0, 12.7]]))
        self.assertEqual([p[2] for p in Workout.objects.get().route], [10, 10, 12])

    def test_the_usual_weight_for_the_age_until_typed_in(self):
        Child.objects.filter(pk=self.child_id).update(birth_year=self.today.year - 10)
        self.workout(**self.run_body(route=[]))
        self.assertEqual(Workout.objects.get().kcal, 64)  # 32 kg, a 10-year-old's usual
        page = self.phone.get("/api/v1/device/health/").data["me"]
        self.assertEqual((page["weight_kg"], page["height_cm"], page["body_known"]), (32, 138, False))
        # Exercises: MET x kg x hours.
        self.workout(kind="squat", count=20, seconds=60)
        self.assertEqual(Workout.objects.get(kind="squat").kcal, round(5.0 * 32 * 60 / 3600))

    def test_walking_is_the_steps_less_the_run(self):
        self.client.patch(f"/api/v1/children/{self.child_id}/", {"weight_kg": 40, "height_cm": 150}, format="json")
        self.phone.put("/api/v1/device/steps/", {"date": self.today.isoformat(), "steps": 8000}, format="json")
        self.workout(**self.run_body(route=[]))
        me = self.phone.get("/api/v1/device/health/").data["me"]
        stride = 0.414 * 1.5
        walked = round((8000 - 2400) * stride)
        self.assertEqual(me["walk_m_today"], walked)
        self.assertEqual(me["kcal_today"], round(0.5 * 40 * walked / 1000) + 80)
        self.assertEqual(me["week"][-1]["kcal"], me["kcal_today"])
        self.assertEqual(me["kcal_week"], me["kcal_today"])

    def test_days_oldest_first_and_the_parents_see_them(self):
        yesterday = self.today - timedelta(days=1)
        self.phone.put("/api/v1/device/steps/", {"date": yesterday.isoformat(), "steps": 5000}, format="json")
        self.workout(**self.run_body(date=yesterday.isoformat()))
        for client, path in (
            (self.phone, "/api/v1/device/health/days/"),
            (self.client, f"/api/v1/children/{self.child_id}/health/days/"),
            (self.guardian(), f"/api/v1/children/{self.child_id}/health/days/"),
        ):
            answer = client.get(path, {"days": 7})
            self.assertEqual(answer.status_code, 200, answer.data)
            days = answer.data["days"]
            self.assertEqual([d["date"] for d in days][-2:], [yesterday.isoformat(), self.today.isoformat()])
            self.assertEqual((len(days), days[-2]["steps"], days[-2]["run_m"], days[-2]["runs"]), (7, 5000, 2000, 1))
        self.assertEqual(self.client.get(f"/api/v1/children/{self.child_id}/health/day/", {"date": yesterday.isoformat()}).data["run_m"], 2000)
        self.assertEqual(len(self.client.get(f"/api/v1/children/{self.child_id}/health/days/", {"days": 366}).data["days"]), 366)

    def test_wrong_questions_and_strangers(self):
        self.assertEqual(self.phone.get("/api/v1/device/health/days/", {"days": 0}).data["code"], "invalid_days")
        self.assertEqual(self.phone.get("/api/v1/device/health/days/", {"days": 400}).data["code"], "invalid_days")
        self.assertEqual(self.phone.get("/api/v1/device/health/day/", {"date": "05.12.2026"}).data["code"], "invalid_date")
        later = (self.today + timedelta(days=3)).isoformat()
        self.assertEqual(self.phone.get("/api/v1/device/health/day/", {"date": later}).data["code"], "invalid_date")
        stranger = self.other_adult()
        self.assertEqual(stranger.get(f"/api/v1/children/{self.child_id}/health/days/").status_code, 404)
        self.assertEqual(stranger.get(f"/api/v1/children/{self.child_id}/health/day/").status_code, 404)

    def test_an_adults_own_days_and_body(self):
        me = self.client.patch("/api/v1/me/", {"weight_kg": 80, "height_cm": 180}, format="json")
        self.assertEqual((me.data["weight_kg"], me.data["height_cm"]), (80, 180))
        self.assertEqual(self.client.patch("/api/v1/me/", {"weight_kg": 5}, format="json").status_code, 400)
        self.workout(client=self.client, path="/api/v1/me/workouts/", **self.run_body())
        day = self.client.get("/api/v1/me/health/day/").data
        self.assertEqual((day["run_m"], day["kcal"], day["body_known"]), (2000, 160, True))
        self.assertEqual(len(day["workouts"][0]["route"]), 130)
        self.assertEqual(self.client.get("/api/v1/me/health/days/").data["days"][-1]["kcal"], 160)
        # Typed in wrong: back to the usual.
        self.assertIsNone(self.client.patch("/api/v1/me/", {"weight_kg": None}, format="json").data["weight_kg"])

    def test_a_childs_body_only_parents_change(self):
        child = f"/api/v1/children/{self.child_id}/"
        self.assertEqual(self.client.patch(child, {"weight_kg": 2}, format="json").status_code, 400)
        self.assertEqual(self.guardian().patch(child, {"weight_kg": 30}, format="json").status_code, 403)
        saved = self.client.patch(child, {"weight_kg": 31, "height_cm": 135}, format="json").data
        self.assertEqual((saved["weight_kg"], saved["height_cm"]), (31, 135))


class WalksAndMoreExercisesTests(HealthTestCase):
    """0.9.1: walks with GPS and a route, as runs; eight more exercises, three of them held."""

    def walk_body(self, **fields):
        return {"kind": "walk", "method": "gps", "seconds": 1200, "distance_m": 1500, "steps": 2000, "route": loop(), **fields}

    def test_a_walk_keeps_its_route_and_half_a_runs_calories(self):
        self.client.patch(f"/api/v1/children/{self.child_id}/", {"weight_kg": 30, "height_cm": 140}, format="json")
        saved = self.workout(**self.walk_body())
        self.assertEqual(saved.status_code, 201, saved.data)
        self.assertEqual(saved.data["workout"]["kcal"], round(0.5 * 30 * 1.5))
        day = self.phone.get("/api/v1/device/health/day/").data
        self.assertEqual((day["walk_gps_m"], day["walks"], day["runs"], day["exercises"]), (1500, 1, 0, 0))
        self.assertEqual(len(day["workouts"][0]["route"]), 130)
        me = self.phone.get("/api/v1/device/health/").data["me"]
        self.assertEqual((me["walk_gps_m_today"], me["walk_m_today"]), (1500, 1500))

    def test_steps_and_a_gps_walk_are_never_added_up(self):
        self.client.patch(f"/api/v1/children/{self.child_id}/", {"weight_kg": 40, "height_cm": 150}, format="json")
        stride = 0.414 * 1.5
        # The step counter already has the walk's steps: the larger of the two is the day's walking.
        self.phone.put("/api/v1/device/steps/", {"date": self.today.isoformat(), "steps": 6000}, format="json")
        self.workout(**self.walk_body())
        me = self.phone.get("/api/v1/device/health/").data["me"]
        walked = round(6000 * stride)
        self.assertEqual(me["walk_m_today"], walked)
        self.assertEqual(me["kcal_today"], round(0.5 * 40 * walked / 1000))
        # Yesterday the step counter missed it (the phone had none, or no permission): the GPS walk is the walking.
        yesterday = (self.today - timedelta(days=1)).isoformat()
        self.phone.put("/api/v1/device/steps/", {"date": yesterday, "steps": 100}, format="json")
        self.workout(**self.walk_body(distance_m=3000, date=yesterday))
        day = self.phone.get("/api/v1/device/health/day/", {"date": yesterday}).data
        self.assertEqual((day["walk_m"], day["walk_gps_m"], day["kcal"]), (3000, 3000, 60))

    def test_the_new_exercises_count_and_hand_in(self):
        Child.objects.filter(pk=self.child_id).update(birth_year=self.today.year - 10)
        for kind in ("lunge", "high_knees", "situp", "glute_bridge", "toe_touch", "jump_rope"):
            answer = self.workout(kind=kind, count=20, seconds=60, method="camera")
            self.assertEqual(answer.status_code, 201, (kind, answer.data))
            self.assertGreater(answer.data["workout"]["kcal"], 0, kind)
        self.assertEqual(Workout.objects.get(kind="jump_rope").kcal, round(8.8 * 32 * 60 / 3600))
        # The held ones count seconds against a task's target.
        for held in ("wall_sit", "one_leg"):
            task = self.exercise_task(exercise=held, target=30)
            self.assertEqual(self.workout(kind=held, seconds=20, task=task["id"]).data["task_problem"], "target_not_reached")
            self.assertEqual(self.workout(kind=held, seconds=31, task=task["id"]).data["task_problem"], "", held)
        task = self.exercise_task(exercise="jump_rope", target=50)
        self.assertEqual(self.workout(kind="jump_rope", count=50, task=task["id"]).data["task_problem"], "")

    def test_a_walk_is_not_a_task_exercise(self):
        body = {"child": self.child_id, "title": "Yurish", "requires_photo": False, "exercise": "walk", "exercise_target": 1000}
        answer = self.client.post(f"/api/v1/families/{self.family_id}/tasks/", body, format="json")
        self.assertEqual(answer.status_code, 400)
