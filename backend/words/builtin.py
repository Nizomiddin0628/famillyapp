"""Birga's own word lists: English and Russian first words for children.

Each list: key, title (Uzbek; the apps translate it), language, ages, words. Each word: the word,
its Uzbek meaning, and its meaning in other languages. A migration calls sync() to put these in the
database; when the lists change, add a migration that calls sync() again. Words a list no longer
has are removed (with the children's progress on them); a word's progress stays when only its
meaning changes.
"""

# English: (word, Uzbek, Russian)
EN = [
    ("en-animals", "Ingliz tili: hayvonlar", 4, 10, [
        ("cat", "mushuk", "кошка"), ("dog", "it", "собака"), ("cow", "sigir", "корова"),
        ("horse", "ot", "лошадь"), ("sheep", "qoʻy", "овца"), ("goat", "echki", "коза"),
        ("chicken", "tovuq", "курица"), ("duck", "oʻrdak", "утка"), ("fish", "baliq", "рыба"),
        ("bird", "qush", "птица"), ("rabbit", "quyon", "кролик"), ("mouse", "sichqon", "мышь"),
        ("lion", "sher", "лев"), ("tiger", "yoʻlbars", "тигр"), ("bear", "ayiq", "медведь"),
        ("wolf", "boʻri", "волк"), ("fox", "tulki", "лиса"), ("elephant", "fil", "слон"),
        ("monkey", "maymun", "обезьяна"), ("camel", "tuya", "верблюд"),
    ]),
    ("en-colors", "Ingliz tili: ranglar va shakllar", 4, 10, [
        ("red", "qizil", "красный"), ("blue", "koʻk", "синий"), ("green", "yashil", "зелёный"),
        ("yellow", "sariq", "жёлтый"), ("black", "qora", "чёрный"), ("white", "oq", "белый"),
        ("orange", "toʻq sariq", "оранжевый"), ("purple", "binafsha", "фиолетовый"),
        ("pink", "pushti", "розовый"), ("brown", "jigarrang", "коричневый"), ("grey", "kulrang", "серый"),
        ("circle", "doira", "круг"), ("square", "kvadrat", "квадрат"), ("triangle", "uchburchak", "треугольник"),
        ("star", "yulduz", "звезда"), ("heart", "yurak", "сердце"),
    ]),
    ("en-family", "Ingliz tili: oila", 4, 10, [
        ("mother", "ona", "мама"), ("father", "ota", "папа"), ("sister", "opa, singil", "сестра"),
        ("brother", "aka, uka", "брат"), ("grandmother", "buvi", "бабушка"), ("grandfather", "bobo", "дедушка"),
        ("baby", "chaqaloq", "малыш"), ("son", "oʻgʻil", "сын"), ("daughter", "qiz", "дочь"),
        ("aunt", "xola, amma", "тётя"), ("uncle", "amaki, togʻa", "дядя"), ("family", "oila", "семья"),
        ("friend", "doʻst", "друг"), ("parents", "ota-ona", "родители"), ("child", "bola", "ребёнок"),
    ]),
    ("en-numbers", "Ingliz tili: sonlar", 4, 10, [
        ("one", "bir", "один"), ("two", "ikki", "два"), ("three", "uch", "три"), ("four", "toʻrt", "четыре"),
        ("five", "besh", "пять"), ("six", "olti", "шесть"), ("seven", "yetti", "семь"), ("eight", "sakkiz", "восемь"),
        ("nine", "toʻqqiz", "девять"), ("ten", "oʻn", "десять"), ("eleven", "oʻn bir", "одиннадцать"),
        ("twelve", "oʻn ikki", "двенадцать"), ("twenty", "yigirma", "двадцать"), ("hundred", "yuz", "сто"),
        ("first", "birinchi", "первый"), ("last", "oxirgi", "последний"),
    ]),
    ("en-food", "Ingliz tili: ovqat va mevalar", 4, 12, [
        ("apple", "olma", "яблоко"), ("banana", "banan", "банан"), ("grapes", "uzum", "виноград"),
        ("melon", "qovun", "дыня"), ("watermelon", "tarvuz", "арбуз"), ("bread", "non", "хлеб"),
        ("milk", "sut", "молоко"), ("water", "suv", "вода"), ("tea", "choy", "чай"), ("egg", "tuxum", "яйцо"),
        ("meat", "goʻsht", "мясо"), ("rice", "guruch", "рис"), ("soup", "shoʻrva", "суп"),
        ("cheese", "pishloq", "сыр"), ("sugar", "shakar", "сахар"), ("salt", "tuz", "соль"),
        ("carrot", "sabzi", "морковь"), ("potato", "kartoshka", "картофель"), ("tomato", "pomidor", "помидор"),
        ("onion", "piyoz", "лук"),
    ]),
    ("en-body", "Ingliz tili: tana", 4, 12, [
        ("head", "bosh", "голова"), ("eye", "koʻz", "глаз"), ("ear", "quloq", "ухо"), ("nose", "burun", "нос"),
        ("mouth", "ogʻiz", "рот"), ("tooth", "tish", "зуб"), ("hair", "soch", "волосы"), ("face", "yuz", "лицо"),
        ("hand", "qoʻl", "рука"), ("finger", "barmoq", "палец"), ("leg", "oyoq", "нога"), ("knee", "tizza", "колено"),
        ("back", "orqa", "спина"), ("shoulder", "yelka", "плечо"),
    ]),
    ("en-school", "Ingliz tili: uy va maktab", 6, 12, [
        ("house", "uy", "дом"), ("door", "eshik", "дверь"), ("window", "deraza", "окно"), ("table", "stol", "стол"),
        ("chair", "stul", "стул"), ("bed", "karavot", "кровать"), ("kitchen", "oshxona", "кухня"),
        ("school", "maktab", "школа"), ("teacher", "oʻqituvchi", "учитель"), ("book", "kitob", "книга"),
        ("pen", "ruchka", "ручка"), ("pencil", "qalam", "карандаш"), ("bag", "sumka", "сумка"),
        ("desk", "parta", "парта"), ("lesson", "dars", "урок"), ("homework", "uy vazifasi", "домашнее задание"),
    ]),
    ("en-nature", "Ingliz tili: tabiat va ob-havo", 6, 14, [
        ("sun", "quyosh", "солнце"), ("moon", "oy", "луна"), ("sky", "osmon", "небо"), ("cloud", "bulut", "облако"),
        ("rain", "yomgʻir", "дождь"), ("snow", "qor", "снег"), ("wind", "shamol", "ветер"), ("tree", "daraxt", "дерево"),
        ("flower", "gul", "цветок"), ("river", "daryo", "река"), ("mountain", "togʻ", "гора"), ("sea", "dengiz", "море"),
        ("spring", "bahor", "весна"), ("summer", "yoz", "лето"), ("autumn", "kuz", "осень"), ("winter", "qish", "зима"),
    ]),
    ("en-verbs", "Ingliz tili: harakatlar", 7, 16, [
        ("run", "yugurmoq", "бегать"), ("walk", "yurmoq", "ходить"), ("jump", "sakramoq", "прыгать"),
        ("swim", "suzmoq", "плавать"), ("read", "oʻqimoq", "читать"), ("write", "yozmoq", "писать"),
        ("draw", "rasm chizmoq", "рисовать"), ("sing", "qoʻshiq aytmoq", "петь"), ("eat", "yemoq", "есть"),
        ("drink", "ichmoq", "пить"), ("sleep", "uxlamoq", "спать"), ("play", "oʻynamoq", "играть"),
        ("listen", "tinglamoq", "слушать"), ("speak", "gapirmoq", "говорить"), ("open", "ochmoq", "открывать"),
        ("close", "yopmoq", "закрывать"), ("help", "yordam bermoq", "помогать"), ("learn", "oʻrganmoq", "учиться"),
        ("buy", "sotib olmoq", "покупать"), ("give", "bermoq", "давать"),
    ]),
    ("en-adjectives", "Ingliz tili: sifatlar", 8, 16, [
        ("big", "katta", "большой"), ("small", "kichik", "маленький"), ("hot", "issiq", "горячий"),
        ("cold", "sovuq", "холодный"), ("fast", "tez", "быстрый"), ("slow", "sekin", "медленный"),
        ("happy", "xursand", "счастливый"), ("sad", "xafa", "грустный"), ("new", "yangi", "новый"),
        ("old", "eski", "старый"), ("long", "uzun", "длинный"), ("short", "qisqa", "короткий"),
        ("clean", "toza", "чистый"), ("dirty", "iflos", "грязный"), ("easy", "oson", "лёгкий"),
        ("difficult", "qiyin", "трудный"), ("good", "yaxshi", "хороший"), ("bad", "yomon", "плохой"),
    ]),
]

# Russian: (word, Uzbek, English)
RU = [
    ("ru-first", "Rus tili: birinchi soʻzlar", 6, 16, [
        ("дом", "uy", "house"), ("мама", "ona", "mother"), ("папа", "ota", "father"), ("вода", "suv", "water"),
        ("хлеб", "non", "bread"), ("кошка", "mushuk", "cat"), ("собака", "it", "dog"), ("книга", "kitob", "book"),
        ("школа", "maktab", "school"), ("друг", "doʻst", "friend"), ("солнце", "quyosh", "sun"),
        ("стол", "stol", "table"), ("окно", "deraza", "window"), ("рука", "qoʻl", "hand"), ("яблоко", "olma", "apple"),
    ]),
    ("ru-everyday", "Rus tili: har kungi soʻzlar", 6, 16, [
        ("привет", "salom", "hi"), ("спасибо", "rahmat", "thank you"), ("пожалуйста", "iltimos", "please"),
        ("да", "ha", "yes"), ("нет", "yoʻq", "no"), ("хорошо", "yaxshi", "good, fine"), ("плохо", "yomon", "bad"),
        ("сегодня", "bugun", "today"), ("завтра", "ertaga", "tomorrow"), ("вчера", "kecha", "yesterday"),
        ("утро", "ertalab", "morning"), ("вечер", "kechqurun", "evening"), ("большой", "katta", "big"),
        ("маленький", "kichik", "small"), ("красивый", "chiroyli", "beautiful"),
    ]),
    ("ru-verbs", "Rus tili: harakatlar", 7, 16, [
        ("читать", "oʻqimoq", "to read"), ("писать", "yozmoq", "to write"), ("играть", "oʻynamoq", "to play"),
        ("бегать", "yugurmoq", "to run"), ("есть", "yemoq", "to eat"), ("пить", "ichmoq", "to drink"),
        ("спать", "uxlamoq", "to sleep"), ("говорить", "gapirmoq", "to speak"), ("слушать", "tinglamoq", "to listen"),
        ("смотреть", "qaramoq", "to look"), ("идти", "bormoq", "to go"), ("учить", "oʻrganmoq", "to learn"),
        ("помогать", "yordam bermoq", "to help"), ("знать", "bilmoq", "to know"), ("любить", "sevmoq", "to love"),
    ]),
]


def lists():
    """Every list as (key, title, lang, min_age, max_age, [(text, meaning, {lang: meaning})])."""
    result = []
    for key, title, low, high, words in EN:
        result.append((key, title, "en", low, high, [(t, uz, {"ru": ru}) for t, uz, ru in words]))
    for key, title, low, high, words in RU:
        result.append((key, title, "ru", low, high, [(t, uz, {"en": en}) for t, uz, en in words]))
    return result


def sync(apps, schema_editor=None):
    """Put the lists above into the database: add, update and remove by key and by word."""
    WordList = apps.get_model("words", "WordList")
    Word = apps.get_model("words", "Word")
    keys = []
    for position, (key, title, lang, low, high, words) in enumerate(lists()):
        keys.append(key)
        row, _ = WordList.objects.update_or_create(
            child=None, key=key,
            defaults={"title": title, "lang": lang, "min_age": low, "max_age": high, "position": position},
        )
        existing = {w.text: w for w in Word.objects.filter(word_list=row)}
        for index, (text, meaning, meanings) in enumerate(words):
            word = existing.pop(text, None)
            if word is None:
                Word.objects.create(word_list=row, text=text, meaning=meaning, meanings=meanings, position=index)
            elif (word.meaning, word.meanings, word.position) != (meaning, meanings, index):
                word.meaning, word.meanings, word.position = meaning, meanings, index
                word.save(update_fields=["meaning", "meanings", "position", "updated_at"])
        Word.objects.filter(pk__in=[w.pk for w in existing.values()]).delete()
    WordList.objects.filter(child=None).exclude(key__in=keys).delete()
