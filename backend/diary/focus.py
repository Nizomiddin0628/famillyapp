"""Where the child needs help: each subject's level and its share of the video lessons.

A subject's level is the parents' own mark for it (2 to 5) or, without one, the average of the
child's marks. "Not interested" counts as one mark lower. The weaker a subject, the bigger its
share: the need is (5.5 - level)², so marks 2, 3 and 4 share the videos about 59%, 30% and 11%.
A subject with no mark at all counts as 4.5, so it still gets a little.

The same rules are in the app (android/birga/.../child/Focus.kt) for the games; keep them alike.
"""
import re

DEFAULT_LEVEL = 4.5
LOWEST, HIGHEST = 2.0, 5.0

# key: (words that name the subject, in Uzbek, Russian and English; the search words per language)
TOPICS: dict[str, tuple[tuple[str, ...], dict[str, str]]] = {
    # Looked at in this order: "computer science" is informatics, not science.
    "informatics": (("informatika", "информатика", "computer", "coding"), {"uz": "informatika", "ru": "информатика", "en": "computer science"}),
    "math": (("matematika", "algebra", "geometriya", "hisob", "математика", "алгебра", "геометрия", "math"),
             {"uz": "matematika", "ru": "математика", "en": "math"}),
    "physics": (("fizika", "физика", "physics"), {"uz": "fizika", "ru": "физика", "en": "physics"}),
    "chemistry": (("kimyo", "химия", "chemistry"), {"uz": "kimyo", "ru": "химия", "en": "chemistry"}),
    "biology": (("biologiya", "botanika", "zoologiya", "anatomiya", "биология", "ботаника", "зоология", "анатомия", "biology"),
                {"uz": "biologiya", "ru": "биология", "en": "biology"}),
    "nature": (("tabiatshunoslik", "tabiat", "atrof", "природоведение", "окружающий", "природа", "science"),
               {"uz": "tabiatshunoslik", "ru": "окружающий мир", "en": "science for kids"}),
    "geography": (("geografiya", "география", "geography"), {"uz": "geografiya", "ru": "география", "en": "geography"}),
    "history": (("tarix", "история", "history"), {"uz": "tarix", "ru": "история", "en": "history"}),
    "english": (("ingliz", "английский", "english"), {"uz": "ingliz tili", "ru": "английский язык", "en": "English"}),
    "russian": (("rus tili", "русский", "russian"), {"uz": "rus tili", "ru": "русский язык", "en": "Russian language"}),
    "native": (("ona tili", "o'zbek tili", "uzbek", "родной", "узбекский"), {"uz": "ona tili", "ru": "узбекский язык", "en": "Uzbek language"}),
    "literature": (("adabiyot", "o'qish", "литература", "чтение", "literature", "reading"),
                   {"uz": "adabiyot", "ru": "литература", "en": "reading for kids"}),
}
TOPIC_KEYS = list(TOPICS) + ["other"]


def plain(text: str) -> str:
    """Lower case, one kind of apostrophe (oʻ, o‘, o' and o` are the same letter), single spaces."""
    text = re.sub(r"[ʻʼ‘’`´]", "'", text.lower())
    return " ".join(text.split())


def guess_topic(name: str) -> str:
    """The topic a subject's name points to; "other" when none does."""
    words = plain(name)
    for key, (names, _) in TOPICS.items():
        if any(word in words for word in names):
            return key
    return "other"


def topic_of(subject) -> str:
    return subject.topic or guess_topic(subject.name)


def level(mark, average, low_interest: bool) -> float:
    """The subject's level from 2 to 5: the parents' mark, else the average, else 4.5; lower when not interested."""
    base = float(mark) if mark else (float(average) if average is not None else DEFAULT_LEVEL)
    if low_interest:
        base -= 1.0
    return max(LOWEST, min(HIGHEST, base))


def need(value: float) -> float:
    return (5.5 - value) ** 2


def split(weights: list[float], total: int) -> list[int]:
    """[total] split in proportion to [weights], whole numbers that add up to [total] (largest remainder)."""
    whole = sum(weights)
    if not weights or whole <= 0 or total <= 0:
        return [0] * len(weights)
    exact = [w * total / whole for w in weights]
    parts = [int(x) for x in exact]
    rest = total - sum(parts)
    for i in sorted(range(len(weights)), key=lambda i: (-(exact[i] - parts[i]), -weights[i], i))[:rest]:
        parts[i] += 1
    return parts


def shares(levels: list[float]) -> list[int]:
    """Each subject's share of the videos in percent, adding up to 100."""
    return split([need(v) for v in levels], 100)


def interleave(counts: list[int]) -> list[int]:
    """The order to show [counts] items of each subject in: mixed evenly, the biggest share first."""
    current = [0] * len(counts)
    left = list(counts)
    total = sum(counts)
    order = []
    for _ in range(total):
        for i, c in enumerate(counts):
            if left[i] > 0:
                current[i] += c
        best = max((i for i in range(len(counts)) if left[i] > 0), key=lambda i: (current[i], counts[i], -i))
        current[best] -= total
        left[best] -= 1
        order.append(best)
    return order
