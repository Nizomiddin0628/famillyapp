"""Texts the server writes itself for Bog'cha va maktab: SMS to a teacher and the teacher's web page.
In the language of whoever reads them: a teacher with an account in theirs, a teacher without one
in the language of the parent who added them."""

KIND = {
    "food": {"uz": "Ovqat", "ru": "Питание", "en": "Food"},
    "medicine": {"uz": "Dori", "ru": "Лекарство", "en": "Medicine"},
    "pickup": {"uz": "Olib ketish", "ru": "Кто заберёт", "en": "Pick-up"},
    "absent": {"uz": "Kelmaydi", "ru": "Не придёт", "en": "Absent"},
    "other": {"uz": "Xabar", "ru": "Сообщение", "en": "Message"},
}

T = {
    # SMS to a teacher who has no app: every note at once.
    "sms_contact": {
        "uz": "Birga: {child} haqida ({kind}): {text} Javob: {link}",
        "ru": "Birga: о ребёнке {child} ({kind}): {text} Ответ: {link}",
        "en": "Birga: about {child} ({kind}): {text} Reply: {link}",
    },
    # SMS to a teacher with the app who has not opened a note for 15 minutes (the parent asked for it).
    "sms_unseen": {
        "uz": "Birga: {child} ota-onasidan koʻrilmagan xabar ({kind}): {text} Ilovani oching.",
        "ru": "Birga: непрочитанное сообщение от родителей {child} ({kind}): {text} Откройте приложение.",
        "en": "Birga: an unread note from {child}'s parents ({kind}): {text} Open the app.",
    },
    "not_give": {"uz": "bermang: {items}.", "ru": "не давать: {items}.", "en": "do not give: {items}."},
    "medicine_at": {"uz": "{medicine} {dose}, soat {time}.", "ru": "{medicine} {dose}, в {time}.", "en": "{medicine} {dose} at {time}."},
    "pickup_by": {"uz": "{person} olib ketadi, soat {time}.", "ru": "заберёт {person}, в {time}.", "en": "{person} picks up at {time}."},
    "pickup_person": {"uz": "{person} olib ketadi.", "ru": "заберёт {person}.", "en": "{person} picks up."},
    "absent_until": {"uz": "{until} gacha kelmaydi.", "ru": "не придёт до {until}.", "en": "absent until {until}."},
    "absent_today": {"uz": "bugun kelmaydi.", "ru": "сегодня не придёт.", "en": "absent today."},
    # The page /t/<token>/ for a teacher without the app.
    "page_title": {"uz": "{child}: ota-onaning xabarlari", "ru": "{child}: сообщения родителей", "en": "{child}: notes from the parents"},
    "page_from": {"uz": "{parent} yozgan. Birga ilovasi orqali.", "ru": "Пишет {parent} через приложение Birga.", "en": "From {parent}, through the Birga app."},
    "page_always": {"uz": "Doim esda tuting", "ru": "Помнить всегда", "en": "Always remember"},
    "page_notes": {"uz": "Xabarlar", "ru": "Сообщения", "en": "Notes"},
    "page_none": {"uz": "Hozircha xabar yoʻq.", "ru": "Пока сообщений нет.", "en": "No notes yet."},
    "page_seen": {"uz": "Koʻrdim", "ru": "Видел(а)", "en": "Seen"},
    "page_seen_at": {"uz": "Koʻrildi {time}", "ru": "Просмотрено {time}", "en": "Seen {time}"},
    "page_reply": {"uz": "Javob yozish", "ru": "Написать ответ", "en": "Write a reply"},
    "page_send": {"uz": "Yuborish", "ru": "Отправить", "en": "Send"},
    "page_sent": {"uz": "Yuborildi: ota-ona ilovada koʻradi.", "ru": "Отправлено: родители увидят в приложении.", "en": "Sent: the parents see it in the app."},
    "page_app": {
        "uz": "Ilovani oʻrnatsangiz, xabarlar darhol keladi va davomatni ham belgilay olasiz.",
        "ru": "Установите приложение: сообщения будут приходить сразу, и можно отмечать посещаемость.",
        "en": "Install the app: notes arrive at once and you can mark attendance too.",
    },
    "page_gone": {"uz": "Bu havola endi ishlamaydi.", "ru": "Эта ссылка больше не действует.", "en": "This link no longer works."},
}


def t(key: str, lang: str, **params) -> str:
    table = T.get(key) or KIND.get(key) or {}
    text = table.get(lang) or table.get("uz", key)
    return text.format(**params) if params else text


def kind_name(kind: str, lang: str) -> str:
    return KIND.get(kind, KIND["other"]).get(lang) or KIND["other"]["uz"]
