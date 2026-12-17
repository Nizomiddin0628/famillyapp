"""Aql oʻyinlari: rounds from the phone, levels, points with the daily limit, the parents' view."""
import uuid
from datetime import date, timedelta
from unittest import mock

from django.test import override_settings
from django.utils import timezone

from families.models import Child
from push.tests import PushTestCase
from rewards.models import PointEntry

from . import services
from .models import GameRound

PICK = services.challenge_game  # the real one; GamesTestCase fixes it to one game


@override_settings(PUSH_BACKEND="push.backends.MemoryBackend")
class GamesTestCase(PushTestCase):
    def setUp(self):
        super().setUp()
        # The family game of the day changes with the date; the tests play it only when they mean to.
        patcher = mock.patch("games.services.challenge_game", return_value="compare")
        patcher.start()
        self.addCleanup(patcher.stop)

    def play(self, game="count", level=3, correct=8, total=10, seconds=60, played_at=None, id=None, client=None):
        body = {
            "id": str(id or uuid.uuid4()), "game": game, "level": level, "correct": correct, "total": total,
            "seconds": seconds, "played_at": (played_at or timezone.now()).isoformat(),
        }
        return (client or self.phone).post("/api/v1/device/games/rounds/", body, format="json")

    def games(self, client=None):
        answer = (client or self.client).get(f"/api/v1/children/{self.child_id}/games/")
        self.assertEqual(answer.status_code, 200, answer.data)
        return answer.data

    def level(self, data, game):
        return next(p["level"] for p in data["progress"] if p["game"] == game)

    def balance(self):
        return Child.objects.get(pk=self.child_id).points_balance


class RuleTests(GamesTestCase):
    def test_the_rules_match_the_phone(self):
        self.assertEqual([services.start_level(a) for a in (None, 4, 6, 7, 9, 11, 15)], [3, 1, 2, 3, 5, 7, 8])
        self.assertEqual(services.next_level(3, 8, 10), 4)
        self.assertEqual(services.next_level(3, 7, 10), 3)
        self.assertEqual(services.next_level(3, 4, 10), 2)
        self.assertEqual(services.next_level(10, 10, 10), 10)
        self.assertEqual(services.next_level(1, 0, 10), 1)
        self.assertEqual([services.round_points(lv, c, 10) for lv, c in ((1, 6), (1, 7), (1, 10), (5, 8), (10, 10))], [0, 2, 3, 3, 5])


class RoundTests(GamesTestCase):
    def test_a_good_round_earns_points_and_a_level(self):
        answer = self.play(level=3, correct=9)
        self.assertEqual(answer.status_code, 200, answer.data)
        self.assertEqual((answer.data["points"], answer.data["level"], answer.data["balance"]), (2, 4, 2))
        entry = PointEntry.objects.get(child_id=self.child_id)
        self.assertEqual((entry.reason, entry.note, entry.amount), ("game", "count", 2))
        data = self.games()
        self.assertEqual(self.level(data, "count"), 4)
        self.assertEqual(self.level(data, "memory"), 3)  # never played: the level for the age
        self.assertEqual((data["points_today"], data["days"][0]["rounds"], data["days"][0]["correct"]), (2, 1, 9))
        self.assertEqual(len(data["days"]), 7)

    def test_a_round_sent_twice_counts_once(self):
        same = uuid.uuid4()
        self.assertEqual(self.play(id=same).status_code, 200)
        self.assertEqual(self.play(id=same).status_code, 200)
        self.assertEqual((GameRound.objects.count(), self.balance()), (1, 2))

    def test_a_weak_round_earns_nothing_and_goes_down(self):
        answer = self.play(correct=4)
        self.assertEqual((answer.data["points"], answer.data["level"]), (0, 2))

    def test_the_phone_cannot_claim_a_higher_level(self):
        self.play(level=10, correct=10)
        played = GameRound.objects.get()
        self.assertEqual((played.level, played.points), (3, 3))

    def test_a_lower_level_picked_for_practice_keeps_the_level(self):
        self.play(level=1, correct=10)
        played = GameRound.objects.get()
        self.assertEqual(played.level, 1)
        self.assertEqual(self.level(self.games(), "count"), 3)
        answer = self.play(level=1, correct=2)
        self.assertEqual(answer.data["level"], 3)

    def test_too_fast_earns_nothing_and_moves_nothing(self):
        answer = self.play(correct=10, seconds=4)
        self.assertEqual((answer.data["points"], answer.data["level"]), (0, 3))
        self.assertTrue(GameRound.objects.get().too_fast)
        self.assertEqual(self.games()["days"][0]["rounds"], 0)

    def test_the_moving_games_count_like_the_others(self):
        for game in ("hands", "simon", "voice"):
            answer = self.play(game=game, level=3, correct=8, seconds=25)
            self.assertEqual(answer.status_code, 200, answer.data)
            self.assertEqual((answer.data["points"], answer.data["level"]), (2, 4))
        data = self.games()
        self.assertEqual([self.level(data, g) for g in ("hands", "simon", "voice")], [4, 4, 4])
        self.assertEqual(data["days"][0]["rounds"], 3)

    def test_a_move_takes_two_seconds_at_the_least(self):
        self.assertEqual([services.shortest(g, 10) for g in ("count", "memory", "hands", "simon", "voice")], [10, 20, 20, 20, 20])
        answer = self.play(game="simon", correct=10, seconds=15)
        self.assertEqual((answer.data["points"], answer.data["level"]), (0, 3))
        self.assertTrue(GameRound.objects.get().too_fast)

    def test_the_new_games_count_like_the_others(self):
        games = ("clock", "money", "arrows", "sudoku", "binary", "path", "pairs", "freeze")
        for game in games:
            answer = self.play(game=game, level=3, correct=8, seconds=40)
            self.assertEqual(answer.status_code, 200, answer.data)
            self.assertEqual((answer.data["points"], answer.data["level"]), (2, 4))
        answer = self.play(game="runner", level=3, correct=16, total=20, seconds=60)
        self.assertEqual((answer.status_code, answer.data["level"]), (200, 4))
        data = self.games()
        self.assertEqual({self.level(data, g) for g in games + ("runner",)}, {4})

    def test_the_tap_games_and_the_bubbles_count_like_the_others(self):
        answer = self.play(game="order", level=3, correct=8, seconds=40)
        self.assertEqual((answer.status_code, answer.data["points"], answer.data["level"]), (200, 2, 4))
        # Yulduz ushla and Pufaklarni yor are 20 items a round.
        answer = self.play(game="catch", level=3, correct=17, total=20, seconds=30)
        self.assertEqual((answer.status_code, answer.data["points"], answer.data["level"]), (200, 2, 4))
        answer = self.play(game="bubbles", level=3, correct=17, total=20, seconds=50)
        self.assertEqual((answer.status_code, answer.data["points"], answer.data["level"]), (200, 2, 4))
        # A camera game takes two seconds a bubble at the least, a tap game one a star.
        self.assertEqual([services.shortest(g, 20) for g in ("catch", "bubbles")], [20, 40])
        self.assertEqual(services.shortest("order", 10), 10)

    def test_boards_and_runs_take_two_seconds_a_step(self):
        self.assertEqual([services.shortest(g, 10) for g in ("clock", "sudoku", "pairs", "freeze")], [10, 20, 20, 20])
        self.assertEqual(services.shortest("runner", 20), 40)
        answer = self.play(game="sudoku", correct=10, seconds=12)
        self.assertEqual((answer.data["points"], answer.data["level"]), (0, 3))

    def test_the_daily_limit_stops_the_points(self):
        answer = self.client.patch(f"/api/v1/children/{self.child_id}/games/", {"daily_points": 5}, format="json")
        self.assertEqual(answer.status_code, 200, answer.data)
        self.assertEqual([self.play(correct=10).data["points"] for _ in range(3)], [3, 2, 0])
        self.assertEqual(self.balance(), 5)

    def test_games_turned_off_give_no_points(self):
        self.client.patch(f"/api/v1/children/{self.child_id}/games/", {"enabled": False}, format="json")
        self.assertFalse(self.phone.get("/api/v1/device/games/").data["enabled"])
        self.assertEqual(self.play(correct=10).data["points"], 0)

    def test_old_and_future_rounds_are_refused(self):
        self.assertEqual(self.play(played_at=timezone.now() - timedelta(days=8)).data["code"], "too_old")
        self.assertEqual(self.play(played_at=timezone.now() + timedelta(hours=1)).data["code"], "bad_time")
        self.assertEqual(self.play(correct=11).status_code, 400)
        self.assertEqual(self.play(game="chess").status_code, 400)


class SettingsTests(GamesTestCase):
    def test_the_age_sets_the_first_level(self):
        Child.objects.filter(pk=self.child_id).update(birth_year=self.today.year - 11)
        data = self.phone.get("/api/v1/device/games/").data
        self.assertEqual((data["age"], self.level(data, "odd")), (11, 7))
        self.assertEqual(self.play(game="odd", level=7, correct=8).data["level"], 8)

    def test_parents_close_single_games(self):
        self.assertEqual(self.phone.get("/api/v1/device/games/").data["hidden"], [])
        answer = self.client.patch(f"/api/v1/children/{self.child_id}/games/", {"hidden": ["sudoku", "binary", "sudoku"]}, format="json")
        self.assertEqual((answer.status_code, answer.data["hidden"]), (200, ["binary", "sudoku"]))
        self.assertEqual(self.phone.get("/api/v1/device/games/").data["hidden"], ["binary", "sudoku"])
        answer = self.client.patch(f"/api/v1/children/{self.child_id}/games/", {"hidden": ["chess"]}, format="json")
        self.assertEqual(answer.status_code, 400)
        self.client.patch(f"/api/v1/children/{self.child_id}/games/", {"hidden": []}, format="json")
        self.assertEqual(self.phone.get("/api/v1/device/games/").data["hidden"], [])

    def test_only_parents_change_the_settings_and_the_phone_hears(self):
        grandma = self.guardian()
        self.assertEqual(self.games(grandma)["daily_points"], 20)
        answer = grandma.patch(f"/api/v1/children/{self.child_id}/games/", {"enabled": False}, format="json")
        self.assertEqual(answer.status_code, 403)
        self.phone_token()
        answer = self.client.patch(f"/api/v1/children/{self.child_id}/games/", {"daily_points": 101}, format="json")
        self.assertEqual(answer.status_code, 400)
        with self.captureOnCommitCallbacks(execute=True):
            self.client.patch(f"/api/v1/children/{self.child_id}/games/", {"daily_points": 30}, format="json")
        self.assertTrue(any(m.data.get("what") == "games" for m in self.pushes("sync")))


class ChallengeTests(GamesTestCase):
    def test_the_family_game_is_one_anyone_can_play_and_changes_each_day(self):
        family = Child.objects.get(pk=self.child_id).family
        first = date(2026, 12, 1)
        picks = [PICK(family, first + timedelta(days=d)) for d in range(30)]
        self.assertTrue(set(picks) <= {g.value for g in services.CHALLENGES})
        self.assertTrue(all(a != b for a, b in zip(picks, picks[1:])))
        self.assertEqual(len(set(picks)), len(services.CHALLENGES))

    def test_the_first_good_round_of_the_family_game_earns_the_bonus(self):
        answer = self.play(game="compare", correct=8)
        self.assertEqual((answer.data["points"], answer.data["bonus"]), (2 + services.CHALLENGE_BONUS, services.CHALLENGE_BONUS))
        answer = self.play(game="compare", correct=8)
        self.assertEqual((answer.data["points"], answer.data["bonus"]), (2, 0))
        data = self.phone.get("/api/v1/device/games/").data
        self.assertEqual((data["challenge"]["game"], data["challenge"]["done"]), ("compare", True))

    def test_a_weak_round_leaves_the_bonus_for_later(self):
        self.assertEqual(self.play(game="compare", correct=5).data["bonus"], 0)
        self.assertFalse(self.phone.get("/api/v1/device/games/").data["challenge"]["done"])
        self.assertEqual(self.play(game="compare", correct=7).data["bonus"], services.CHALLENGE_BONUS)

    def test_the_bonus_stays_within_the_daily_limit(self):
        self.client.patch(f"/api/v1/children/{self.child_id}/games/", {"daily_points": 4}, format="json")
        answer = self.play(game="compare", correct=8)
        self.assertEqual((answer.data["points"], answer.data["bonus"]), (4, 2))
        self.assertEqual(self.balance(), 4)


class FamilyBoardTests(GamesTestCase):
    def round(self, child, game="count", correct=8, seconds=60, day=None):
        played_at = timezone.now() - timedelta(days=day or 0)
        data = {"id": uuid.uuid4(), "game": game, "level": 3, "correct": correct, "total": 10, "seconds": seconds, "played_at": played_at}
        return services.record(child, data)[0]

    def test_the_children_are_side_by_side_best_first(self):
        me = Child.objects.get(pk=self.child_id)
        bobur = Child.objects.create(family=me.family, name="Bobur")
        off = Child.objects.create(family=me.family, name="Zarina")
        self.client.patch(f"/api/v1/children/{off.pk}/games/", {"enabled": False}, format="json")
        self.play(correct=8)
        self.round(bobur)
        self.round(bobur, game="compare", correct=9, seconds=50)
        board = self.phone.get("/api/v1/device/games/").data["family"]
        self.assertEqual([p["name"] for p in board], ["Bobur", me.name])
        first, second = board
        self.assertEqual((first["rank"], first["week_points"], first["week_rounds"], first["me"]), (1, 2 + 2 + services.CHALLENGE_BONUS, 2, False))
        self.assertEqual((first["challenge_percent"], first["challenge_seconds"]), (90, 50))
        self.assertEqual((second["rank"], second["week_points"], second["me"], second["challenge_percent"]), (2, 2, True, None))
        parents = self.games()["family"]
        self.assertTrue(next(p for p in parents if p["name"] == me.name)["me"])

    def test_equal_results_share_a_place(self):
        me = Child.objects.get(pk=self.child_id)
        bobur = Child.objects.create(family=me.family, name="Bobur")
        self.play(correct=8)
        self.round(bobur)
        self.assertEqual([p["rank"] for p in self.games()["family"]], [1, 1])

    def test_days_in_a_row(self):
        today = date(2026, 12, 12)
        days = {today, today - timedelta(days=1), today - timedelta(days=3)}
        self.assertEqual(services.streak(days, today), 2)
        self.assertEqual(services.streak({today - timedelta(days=1), today - timedelta(days=2)}, today), 2)
        self.assertEqual(services.streak({today - timedelta(days=2)}, today), 0)
        me = Child.objects.get(pk=self.child_id)
        for back in (2, 1, 0):
            self.round(me, day=back)
        self.round(me, correct=3, day=3)  # a weak round does not count toward the run
        self.assertEqual(self.games()["family"][0]["streak"], 3)


class AdultTests(GamesTestCase):
    def adult_play(self, game="compare", level=8, correct=8, seconds=60, client=None, family=None):
        body = {
            "id": str(uuid.uuid4()), "game": game, "level": level, "correct": correct, "total": 10,
            "seconds": seconds, "played_at": timezone.now().isoformat(),
        }
        family = family or Child.objects.get(pk=self.child_id).family_id
        return (client or self.client).post(f"/api/v1/families/{family}/games/rounds/", body, format="json")

    def test_a_parent_plays_the_family_game_and_is_on_the_board(self):
        family = Child.objects.get(pk=self.child_id).family_id
        answer = self.adult_play()
        self.assertEqual(answer.status_code, 200, answer.data)
        self.assertEqual((answer.data["points"], answer.data["bonus"], answer.data["level"]), (3 + services.CHALLENGE_BONUS, services.CHALLENGE_BONUS, 9))
        self.assertEqual(self.adult_play(level=9).data["bonus"], 0)
        data = self.client.get(f"/api/v1/families/{family}/games/").data
        self.assertEqual((data["challenge"]["game"], data["challenge"]["done"]), ("compare", True))
        self.assertEqual(next(item["level"] for item in data["levels"] if item["game"] == "compare"), 10)
        adult = next(p for p in data["family"] if p["adult"])
        self.assertTrue(adult["me"])
        self.assertIsNone(adult["child_id"])
        self.assertEqual((adult["week_rounds"], adult["challenge_percent"]), (2, 80))
        board = self.phone.get("/api/v1/device/games/").data["family"]
        self.assertEqual([(p["adult"], p["me"]) for p in board], [(True, False), (False, True)])
        self.assertEqual(Child.objects.get(pk=self.child_id).points_balance, 0)

    def test_grandparents_play_too_and_only_the_family_games(self):
        grandma = self.guardian()
        self.assertEqual(self.adult_play(client=grandma).status_code, 200)
        self.assertEqual(self.adult_play(game="hands").data["code"], "not_for_adults")
        self.assertEqual(self.adult_play(family=uuid.uuid4()).status_code, 404)

    def test_an_adult_has_a_daily_limit_on_the_board(self):
        played = [self.adult_play(level=10, correct=10).data["points"] for _ in range(5)]
        self.assertEqual(sum(played), services.ADULT_DAILY)
