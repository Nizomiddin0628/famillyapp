"""Bot replies and the weekly report, in the parent's language."""

T = {
    "linked": {
        "uz": "Ulandi. Har yakshanba kechqurun shu yerga oilangizning haftalik hisoboti keladi.",
        "ru": "Подключено. Каждое воскресенье вечером сюда будет приходить недельный отчёт вашей семьи.",
        "en": "Connected. Every Sunday evening your family's weekly report will arrive here.",
    },
    "bad_code": {
        "uz": "Havola eskirgan. Ilovada «Telegram'ni ulash» tugmasini qayta bosing.",
        "ru": "Ссылка устарела. Нажмите «Подключить Telegram» в приложении ещё раз.",
        "en": "The link has expired. Tap “Connect Telegram” in the app again.",
    },
    "hello": {
        "uz": "Assalomu alaykum! Botni ulash uchun ilovada «Telegram'ni ulash» tugmasini bosing.",
        "ru": "Здравствуйте! Чтобы подключить бота, нажмите «Подключить Telegram» в приложении.",
        "en": "Hello! To connect the bot, tap “Connect Telegram” in the app.",
    },
    "stopped": {
        "uz": "Hisobotlar to'xtatildi. Qayta ulash uchun ilovadan foydalaning.",
        "ru": "Отчёты отключены. Подключить снова можно в приложении.",
        "en": "Reports are turned off. You can connect again from the app.",
    },
    "report_title": {"uz": "Haftalik hisobot", "ru": "Недельный отчёт", "en": "Weekly report"},
    "tasks": {"uz": "Vazifalar", "ru": "Задания", "en": "Tasks"},
    "points": {"uz": "Ball", "ru": "Баллы", "en": "Points"},
    "total": {"uz": "jami", "ru": "всего", "en": "total"},
    "rewards": {"uz": "Sovg'aga yetdi", "ru": "Накопил(а) на подарок", "en": "Reached a reward"},
    "screen": {"uz": "Ekran vaqti: kuniga o'rtacha", "ru": "Экранное время: в среднем в день", "en": "Screen time: on average a day"},
    "sos": {"uz": "SOS bosilgan", "ru": "Нажата SOS", "en": "SOS pressed"},
    "times": {"uz": "marta", "ru": "раз", "en": "times"},
    "adults": {"uz": "Kattalar vazifalari", "ru": "Задания взрослых", "en": "Adults' tasks"},
    "hours": {"uz": "{h} soat {m} daqiqa", "ru": "{h} ч {m} мин", "en": "{h} h {m} min"},
    "minutes": {"uz": "{m} daqiqa", "ru": "{m} мин", "en": "{m} min"},
    "no_tasks": {"uz": "bu hafta vazifa yo'q edi", "ru": "на этой неделе заданий не было", "en": "no tasks this week"},
}


def t(key: str, lang: str) -> str:
    return T[key].get(lang) or T[key]["uz"]
