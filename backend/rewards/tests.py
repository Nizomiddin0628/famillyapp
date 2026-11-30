from families.models import Child
from tasks.tests import TaskTestCase

from .models import PointEntry, Reward


class RewardTests(TaskTestCase):
    def promise(self, title="Bicycle", cost=30):
        response = self.client.post(
            f"/api/v1/children/{self.child_id}/rewards/", {"title": title, "cost_points": cost}, format="json"
        )
        self.assertEqual(response.status_code, 201, response.data)
        return response.data

    def earn(self, amount):
        task = self.give_task(title=f"Earn {amount}", points=amount)
        self.approve(self.hand_in(task["id"]))

    def balance(self) -> int:
        return Child.objects.get(pk=self.child_id).points_balance

    def test_reward_is_reached_by_approved_tasks(self):
        reward = self.promise(cost=30)
        self.assertEqual((reward["status"], reward["points_needed"]), ("active", 30))
        self.earn(20)
        listing = self.client.get(f"/api/v1/children/{self.child_id}/rewards/").data
        self.assertEqual(listing["points_balance"], 20)
        self.assertEqual((listing["rewards"][0]["status"], listing["rewards"][0]["points_needed"]), ("active", 10))
        self.earn(10)
        child_view = self.phone.get("/api/v1/device/rewards/").data
        self.assertEqual(child_view["points_balance"], 30)
        self.assertEqual((child_view["rewards"][0]["status"], child_view["rewards"][0]["points_needed"]), ("reached", 0))

    def test_giving_spends_the_points(self):
        bike = self.promise("Bicycle", 30)
        ball = self.promise("Ball", 20)
        self.earn(40)
        self.assertEqual(Reward.objects.get(pk=ball["id"]).status, "reached")
        given = self.client.post(f"/api/v1/rewards/{bike['id']}/give/")
        self.assertEqual(given.status_code, 200, given.data)
        self.assertEqual(given.data["status"], "given")
        self.assertEqual(self.balance(), 10)
        # 10 points left: the ball is no longer covered.
        self.assertEqual(Reward.objects.get(pk=ball["id"]).status, "active")
        self.assertEqual(sorted(PointEntry.objects.values_list("amount", flat=True)), [-30, 40])
        # Giving twice spends nothing more.
        self.client.post(f"/api/v1/rewards/{bike['id']}/give/")
        self.assertEqual(self.balance(), 10)

    def test_cannot_give_without_enough_points(self):
        reward = self.promise(cost=30)
        self.earn(10)
        response = self.client.post(f"/api/v1/rewards/{reward['id']}/give/")
        self.assertEqual((response.status_code, response.data["code"]), (409, "not_enough_points"))
        self.assertEqual((response.data["balance"], response.data["needed"]), (10, 30))

    def test_given_reward_stays_as_it_was(self):
        reward = self.promise(cost=5)
        self.earn(5)
        self.client.post(f"/api/v1/rewards/{reward['id']}/give/")
        url = f"/api/v1/rewards/{reward['id']}/"
        self.assertEqual(self.client.patch(url, {"cost_points": 1}, format="json").data["code"], "reward_given")
        self.assertEqual(self.client.delete(url).data["code"], "reward_given")

    def test_edit_price_updates_status(self):
        reward = self.promise(cost=50)
        self.earn(20)
        response = self.client.patch(f"/api/v1/rewards/{reward['id']}/", {"cost_points": 20}, format="json")
        self.assertEqual(response.data["status"], "reached")
        self.assertEqual(self.client.delete(f"/api/v1/rewards/{reward['id']}/").status_code, 204)

    def test_guardian_and_stranger(self):
        reward = self.promise()
        guardian = self.guardian()
        self.assertEqual(guardian.get(f"/api/v1/children/{self.child_id}/rewards/").status_code, 200)
        self.assertEqual(guardian.post(f"/api/v1/rewards/{reward['id']}/give/").status_code, 403)
        self.assertEqual(self.other_adult().get(f"/api/v1/children/{self.child_id}/rewards/").status_code, 404)

    def test_invalid_price(self):
        url = f"/api/v1/children/{self.child_id}/rewards/"
        self.assertEqual(self.client.post(url, {"title": "X", "cost_points": 0}, format="json").status_code, 400)


class PointsTests(TaskTestCase):
    def test_parent_adjusts_points_but_not_below_zero(self):
        url = f"/api/v1/children/{self.child_id}/points/"
        added = self.client.post(url, {"amount": 25, "note": "Helped grandma"}, format="json")
        self.assertEqual(added.status_code, 201, added.data)
        self.assertEqual((added.data["amount"], added.data["reason"]), (25, "adjustment"))
        too_much = self.client.post(url, {"amount": -30}, format="json")
        self.assertEqual(too_much.data["code"], "not_enough_points")
        self.assertEqual(self.client.post(url, {"amount": 0}, format="json").status_code, 400)
        self.client.post(url, {"amount": -5}, format="json")
        self.assertEqual(Child.objects.get(pk=self.child_id).points_balance, 20)

    def test_history_pages_newest_first(self):
        url = f"/api/v1/children/{self.child_id}/points/"
        for amount in range(1, 56):
            self.client.post(url, {"amount": amount}, format="json")
        first = self.client.get(url).data
        self.assertEqual(first["points_balance"], sum(range(1, 56)))
        self.assertEqual(len(first["entries"]), 50)
        second = self.client.get(url, {"before": first["next_before"]}).data
        self.assertIsNone(second["next_before"])
        # Every entry exactly once across the two pages (ids are time-ordered).
        amounts = [e["amount"] for e in first["entries"] + second["entries"]]
        self.assertEqual(sorted(amounts), list(range(1, 56)))
        self.assertGreater(sum(amounts[:5]), sum(amounts[-5:]))  # newest first

    def test_history_names_the_task(self):
        task = self.give_task(title="Homework", points=7)
        self.approve(self.hand_in(task["id"]))
        entry = self.client.get(f"/api/v1/children/{self.child_id}/points/").data["entries"][0]
        self.assertEqual((entry["amount"], entry["reason"], entry["task_title"]), (7, "task", "Homework"))

    def test_balance_always_equals_the_ledger(self):
        url = f"/api/v1/children/{self.child_id}/points/"
        self.client.post(url, {"amount": 40}, format="json")
        reward = self.client.post(
            f"/api/v1/children/{self.child_id}/rewards/", {"title": "Book", "cost_points": 15}, format="json"
        ).data
        self.client.post(f"/api/v1/rewards/{reward['id']}/give/")
        task = self.give_task(points=3)
        self.approve(self.hand_in(task["id"]))
        ledger = sum(PointEntry.objects.filter(child_id=self.child_id).values_list("amount", flat=True))
        self.assertEqual(Child.objects.get(pk=self.child_id).points_balance, ledger)
        self.assertEqual(ledger, 28)
