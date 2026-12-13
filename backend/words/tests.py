"""Soʻz yodlash: today's words, the boxes, points with the daily limit, the parents' lists and view."""
import uuid
from datetime import timedelta

from django.test import override_settings
from django.utils import timezone

from families.models import Child
from push.tests import PushTestCase
from rewards.models import PointEntry

from . import services
from .models import Word, WordList, WordReview, WordState


@override_settings(PUSH_BACKEND="push.backends.MemoryBackend")
class WordsTestCase(PushTestCase):
    def today_words(self):
        answer = self.phone.get("/api/v1/device/words/")
        self.assertEqual(answer.status_code, 200, answer.data)
        return answer.data

    def answer(self, word, right=True, way="choose", at=None, id=None):
        body = {"id": str(id or uuid.uuid4()), "word": str(word), "right": right, "way": way,
                "at": (at or timezone.now()).isoformat()}
        return self.phone.post("/api/v1/device/words/reviews/", body, format="json")

    def report(self, client=None):
        answer = (client or self.client).get(f"/api/v1/children/{self.child_id}/words/")
        self.assertEqual(answer.status_code, 200, answer.data)
        return answer.data

    def balance(self):
        return Child.objects.get(pk=self.child_id).points_balance

    def child(self):
        return Child.objects.select_related("family").get(pk=self.child_id)


class RuleTests(WordsTestCase):
    def test_the_boxes_match_the_phone(self):
        self.assertEqual(services.after(1, True), (2, 2, False))
        self.assertEqual(services.after(2, True), (3, 4, False))
        self.assertEqual(services.after(3, True), (4, 7, False))
        self.assertEqual(services.after(4, True), (5, 14, False))
        self.assertEqual(services.after(5, True), (5, 30, True))
        self.assertEqual(services.after(4, False), (1, 1, False))

    def test_birga_has_its_own_lists(self):
        lists = WordList.objects.filter(child=None)
        self.assertEqual(lists.count(), 13)
        animals = lists.get(key="en-animals")
        self.assertEqual((animals.lang, animals.words.count()), ("en", 20))
        cat = animals.words.get(text="cat")
        self.assertEqual((cat.meaning, cat.meanings), ("mushuk", {"ru": "кошка"}))
        self.assertEqual(lists.get(key="ru-everyday").words.get(text="спасибо").meanings, {"en": "thank you"})


class TodayTests(WordsTestCase):
    def test_a_new_child_gets_five_new_words_from_two_lists_for_the_age(self):
        Child.objects.filter(pk=self.child_id).update(birth_year=self.today.year - 9)
        data = self.today_words()
        self.assertEqual((data["enabled"], data["new_per_day"], len(data["words"])), (True, 5, 5))
        self.assertTrue(all(w["new"] and w["box"] == 0 for w in data["words"]))
        self.assertEqual(data["words"][0]["text"], "cat")
        self.assertEqual(len(data["extra"]), 31)  # the other words of those two lists
        lists = [lst["title"] for lst in self.report()["builtin"] if lst["on"]]
        self.assertEqual(lists, ["Ingliz tili: hayvonlar", "Ingliz tili: ranglar va shakllar"])

    def test_a_right_answer_moves_the_word_and_earns_a_point(self):
        word = self.today_words()["words"][0]
        answer = self.answer(word["id"])
        self.assertEqual(answer.status_code, 200, answer.data)
        self.assertEqual((answer.data["points"], answer.data["box"], answer.data["counted"], answer.data["balance"]), (1, 2, True, 1))
        entry = PointEntry.objects.get(child_id=self.child_id)
        self.assertEqual((entry.reason, entry.note, entry.amount), ("words", word["text"], 1))
        state = WordState.objects.get()
        self.assertEqual(state.due_on, self.today + timedelta(days=2))
        data = self.today_words()
        self.assertNotIn(word["id"], [w["id"] for w in data["words"]])
        self.assertEqual(len(data["words"]), 4)  # five new words a day, one met already

    def test_the_same_word_again_today_changes_nothing(self):
        word = self.today_words()["words"][0]["id"]
        same = uuid.uuid4()
        self.answer(word, id=same)
        self.assertEqual(self.answer(word, id=same).data["points"], 1)
        again = self.answer(word, right=False)
        self.assertEqual((again.data["counted"], again.data["box"], again.data["points"]), (False, 2, 0))
        self.assertEqual((WordReview.objects.count(), self.balance()), (2, 1))

    def test_a_wrong_answer_sends_it_back_to_the_first_box(self):
        word = self.today_words()["words"][0]["id"]
        answer = self.answer(word, right=False)
        self.assertEqual((answer.data["box"], answer.data["points"]), (1, 0))
        self.assertEqual(WordState.objects.get().due_on, self.today + timedelta(days=1))
        self.assertEqual(self.report()["hard"][0]["wrong"], 1)

    def test_five_right_days_make_a_word_learned(self):
        child = self.child()
        word = Word.objects.get(word_list__key="en-animals", text="cat")
        at = timezone.now() - timedelta(days=200)
        for wait in (0, 2, 4, 7, 14):
            at += timedelta(days=wait)
            _, state = services.record(child, {"id": uuid.uuid4(), "word": word.id, "right": True, "way": "say", "at": at}, now=at)
        self.assertEqual((state.box, state.learned_at), (5, at))
        self.assertEqual(Child.objects.get(pk=self.child_id).points_balance, 5)
        self.assertEqual(services.counts(child, None, None), {"learned": 1, "learning": 0})

    def test_the_daily_limit_stops_the_points(self):
        self.client.patch(f"/api/v1/children/{self.child_id}/words/", {"daily_points": 2}, format="json")
        words = self.today_words()["words"]
        self.assertEqual([self.answer(w["id"]).data["points"] for w in words[:3]], [1, 1, 0])

    def test_words_turned_off(self):
        self.client.patch(f"/api/v1/children/{self.child_id}/words/", {"enabled": False}, format="json")
        data = self.today_words()
        self.assertEqual((data["enabled"], data["words"]), (False, []))
        cat = Word.objects.get(word_list__key="en-animals", text="cat")
        self.assertEqual(self.answer(cat.id).data["points"], 0)

    def test_bad_answers_are_refused(self):
        cat = Word.objects.get(word_list__key="en-animals", text="cat")
        self.assertEqual(self.answer(cat.id, at=timezone.now() - timedelta(days=8)).data["code"], "too_old")
        self.assertEqual(self.answer(cat.id, at=timezone.now() + timedelta(hours=1)).data["code"], "bad_time")
        self.assertEqual(self.answer(cat.id, way="guess").status_code, 400)
        sister = Child.objects.create(family=self.family, name="Malika")  # the free plan allows one child
        theirs = services.save_list(sister, {"title": "Mine", "lang": "en", "words": [{"text": "kite", "meaning": "varrak"}]})
        self.assertEqual(self.answer(theirs.words.get().id).data["code"], "unknown_word")


class ParentListTests(WordsTestCase):
    def make(self, words=None, client=None):
        body = {"title": "Week 1", "lang": "en", "words": words or [
            {"text": "kite", "meaning": "varrak"}, {"text": " ball ", "meaning": "toʻp"}, {"text": "kite", "meaning": "uchar varrak"},
        ]}
        return (client or self.client).post(f"/api/v1/children/{self.child_id}/words/lists/", body, format="json")

    def test_the_parents_list_comes_first(self):
        answer = self.make()
        self.assertEqual(answer.status_code, 201, answer.data)
        own = answer.data["own"][0]
        self.assertEqual([(w["text"], w["meaning"]) for w in own["words"]], [("ball", "toʻp"), ("kite", "uchar varrak")])
        self.assertEqual([w["text"] for w in self.today_words()["words"][:2]], ["ball", "kite"])

    def test_changing_the_words_keeps_the_progress_of_the_same_words(self):
        list_id = self.make().data["own"][0]["id"]
        ball = Word.objects.get(text="ball")
        self.answer(ball.id)
        words = [{"text": "ball", "meaning": "koptok"}, {"text": "doll", "meaning": "qoʻgʻirchoq"}]
        answer = self.client.patch(f"/api/v1/children/{self.child_id}/words/lists/{list_id}/", {"words": words}, format="json")
        self.assertEqual(answer.status_code, 200, answer.data)
        self.assertEqual(WordState.objects.get().word_id, ball.id)
        self.assertEqual(Word.objects.get(pk=ball.id).meaning, "koptok")
        self.assertFalse(Word.objects.filter(text="kite").exists())
        self.assertEqual(answer.data["own"][0]["started"], 1)
        empty = self.client.patch(f"/api/v1/children/{self.child_id}/words/lists/{list_id}/", {"words": []}, format="json")
        self.assertEqual(empty.data["code"], "no_words")
        answer = self.client.delete(f"/api/v1/children/{self.child_id}/words/lists/{list_id}/")
        self.assertEqual((answer.status_code, answer.data["own"]), (200, []))
        self.assertEqual(WordState.objects.count(), 0)

    def test_only_parents_change_words_and_the_phone_hears(self):
        grandma = self.guardian()
        self.assertEqual(self.report(grandma)["daily_points"], 10)
        self.assertEqual(self.make(client=grandma).status_code, 403)
        self.assertEqual(grandma.patch(f"/api/v1/children/{self.child_id}/words/", {"enabled": False}, format="json").status_code, 403)
        self.assertEqual(self.client.patch(f"/api/v1/children/{self.child_id}/words/", {"new_per_day": 0}, format="json").status_code, 400)
        self.phone_token()
        russian = WordList.objects.get(key="ru-first")
        with self.captureOnCommitCallbacks(execute=True):
            answer = self.client.patch(f"/api/v1/children/{self.child_id}/words/", {"lists": [str(russian.id)], "new_per_day": 3}, format="json")
        self.assertEqual(answer.status_code, 200, answer.data)
        self.assertEqual([lst["title"] for lst in answer.data["builtin"] if lst["on"]], ["Rus tili: birinchi soʻzlar"])
        self.assertTrue(any(m.data.get("what") == "words" for m in self.pushes("sync")))
        self.assertEqual([w["text"] for w in self.today_words()["words"]], ["дом", "мама", "папа"])
        own = services.save_list(self.child(), {"title": "Mine", "lang": "en", "words": [{"text": "kite", "meaning": "varrak"}]})
        answer = self.client.patch(f"/api/v1/children/{self.child_id}/words/", {"lists": [str(own.id)]}, format="json")
        self.assertEqual(answer.status_code, 400)  # only Birga's lists are picked this way

    def test_the_week_in_the_report(self):
        words = self.today_words()["words"]
        self.answer(words[0]["id"])
        self.answer(words[1]["id"], right=False)
        data = self.report()
        self.assertEqual(len(data["days"]), 7)
        today = data["days"][0]
        self.assertEqual((today["answers"], today["right"], today["points"], today["new_words"]), (2, 1, 1, 2))
        self.assertEqual((data["learning"], data["learned"], data["points_today"]), (2, 0, 1))
