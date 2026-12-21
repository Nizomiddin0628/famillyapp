"""Notification texts for parents, in the language each parent chose. {placeholders} come from the event."""

TEXTS = {
    "device_pending": {
        "uz": ("Yangi telefon ulanmoqchi", "{device}: {child} uchun. Ilovada tasdiqlang."),
        "ru": ("Новый телефон хочет подключиться", "{device}: для {child}. Подтвердите в приложении."),
        "en": ("A new phone wants to connect", "{device} for {child}. Approve it in the app."),
    },
    "submission_new": {
        "uz": ("{child} vazifani topshirdi", "{task}"),
        "ru": ("{child} выполнил(а) задание", "{task}"),
        "en": ("{child} handed in a task", "{task}"),
    },
    "reward_reached": {
        "uz": ("{child} sovg'aga yetdi", "{reward}"),
        "ru": ("{child} накопил(а) на подарок", "{reward}"),
        "en": ("{child} reached a reward", "{reward}"),
    },
    "sos": {
        "uz": ("SOS: {child}", "{child} yordam so'rayapti. Joylashuvni oching."),
        "ru": ("SOS: {child}", "{child} просит о помощи. Откройте местоположение."),
        "en": ("SOS: {child}", "{child} is asking for help. Open the location."),
    },
    "device_silent": {
        "uz": ("{child} telefoni jim", "{minutes} daqiqadan beri aloqa yo'q."),
        "ru": ("Телефон {child} молчит", "Нет связи уже {minutes} минут."),
        "en": ("{child}'s phone is silent", "No contact for {minutes} minutes."),
    },
    "device_back": {
        "uz": ("{child} telefoni yana aloqada", ""),
        "ru": ("Телефон {child} снова на связи", ""),
        "en": ("{child}'s phone is back", ""),
    },
    "protection_off": {
        "uz": ("{child} telefonida himoya o'chdi", "Ruxsatlardan biri olib tashlandi. Telefonni tekshiring."),
        "ru": ("Защита на телефоне {child} отключена", "Одно из разрешений отозвано. Проверьте телефон."),
        "en": ("Protection is off on {child}'s phone", "A permission was removed. Check the phone."),
    },
    "location_off": {
        "uz": ("{child} telefonida joylashuv o'chirildi", "Joylashuv qayta yoqilmaguncha bola telefonidagi ilovalar yopiq turadi."),
        "ru": ("На телефоне {child} выключена геолокация", "Пока геолокацию не включат снова, приложения на телефоне ребёнка закрыты."),
        "en": ("Location was turned off on {child}'s phone", "The apps on your child's phone stay closed until location is back on."),
    },
    "uninstall_attempt": {
        "uz": ("{child} ilova o'chirish oynasini ochdi", "Birga o'chirilayotgan bo'lishi mumkin. Telefonni tekshiring."),
        "ru": ("{child} открыл(а) окно удаления приложения", "Возможно, удаляют Birga. Проверьте телефон."),
        "en": ("{child} opened an app removal window", "Birga may be being removed. Check the phone."),
    },
    "app_removed": {
        "uz": ("{child} telefonidan Birga o'chirildi", "Ilova o'chirilgan yoki ma'lumotlari tozalangan: qoidalar ishlamayapti. Qayta ulashdan oldin bola bilan gaplashing."),
        "ru": ("Birga удалено с телефона {child}", "Приложение удалено или его данные очищены: правила не действуют. Поговорите с ребёнком, прежде чем подключать снова."),
        "en": ("Birga was removed from {child}'s phone", "The app was removed or its data cleared, so the rules are off. Talk with your child before connecting it again."),
    },
    "zone_enter": {
        "uz": ("{child}: {zone}", "{child} shu yerga yetib keldi."),
        "ru": ("{child}: {zone}", "{child} уже здесь."),
        "en": ("{child}: {zone}", "{child} has arrived here."),
    },
    "zone_exit": {
        "uz": ("{child} {zone}dan chiqdi", "Joylashuvni oching."),
        "ru": ("{child}: выход из зоны «{zone}»", "Откройте местоположение."),
        "en": ("{child} left {zone}", "Open the location."),
    },
    "pickup": {
        "uz": ("{child}: meni olib keting", "{child} olib ketishingizni so'rayapti. Joylashuvni oching."),
        "ru": ("{child}: заберите меня", "{child} просит забрать. Откройте местоположение."),
        "en": ("{child}: pick me up", "{child} is asking to be picked up. Open the location."),
    },
    "app_code_reset": {
        "uz": ("{name}: Birga kodi qayta o'rnatildi", "Telefonda yangi kirish va yangi kod. Agar bu siz bo'lmasangiz, telefonni tekshiring."),
        "ru": ("{name}: код Birga сброшен", "На телефоне новый вход и новый код. Если это были не вы, проверьте телефон."),
        "en": ("{name}: the Birga code was reset", "A new sign-in and a new code on the phone. If this wasn't you, check the phone."),
    },
    "member_joined": {
        "uz": ("{name} oilaga qo'shildi", ""),
        "ru": ("{name} присоединился(ась) к семье", ""),
        "en": ("{name} joined the family", ""),
    },
}


# Bog'cha va maktab (0.10.0). To the teacher:
TEXTS.update({
    "kinder_join": {
        "uz": ("Guruhga qoʻshilish soʻrovi", "{child} ({parent}) «{group}» guruhiga qoʻshilmoqchi. Ilovada tasdiqlang."),
        "ru": ("Заявка в группу", "{child} ({parent}) хочет в группу «{group}». Подтвердите в приложении."),
        "en": ("A request to join", "{child} ({parent}) wants to join «{group}». Approve it in the app."),
    },
    "kinder_note": {
        "uz": ("{child}: {kind}", "{text}"),
        "ru": ("{child}: {kind}", "{text}"),
        "en": ("{child}: {kind}", "{text}"),
    },
    "kinder_parent_message": {
        "uz": ("{child} ota-onasidan xabar", "{text}"),
        "ru": ("Сообщение от родителей {child}", "{text}"),
        "en": ("A message from {child}'s parents", "{text}"),
    },
    # To the family:
    "kinder_approved": {
        "uz": ("{child} guruhga qoʻshildi", "{group}: endi tarbiyachiga yozishingiz mumkin."),
        "ru": ("{child} в группе", "{group}: теперь можно писать воспитателю."),
        "en": ("{child} joined the group", "{group}: you can write to the teacher now."),
    },
    "kinder_reply": {
        "uz": ("{teacher} javob berdi", "{child}: {text}"),
        "ru": ("{teacher} ответил(а)", "{child}: {text}"),
        "en": ("{teacher} replied", "{child}: {text}"),
    },
    "kinder_given": {
        "uz": ("{child}ga dori berildi", "{medicine}, {time}"),
        "ru": ("{child}: лекарство дано", "{medicine}, {time}"),
        "en": ("{child} was given the medicine", "{medicine}, {time}"),
    },
    "kinder_arrived": {
        "uz": ("{child} keldi", "{group}, {time}"),
        "ru": ("{child} пришёл(ла)", "{group}, {time}"),
        "en": ("{child} arrived", "{group}, {time}"),
    },
    "kinder_left": {
        "uz": ("{child}ni olib ketishdi", "{who} · {time}"),
        "ru": ("{child} забрали", "{who} · {time}"),
        "en": ("{child} was picked up", "{who} · {time}"),
    },
    "kinder_announcement": {
        "uz": ("{group}: eʼlon", "{text}"),
        "ru": ("{group}: объявление", "{text}"),
        "en": ("{group}: announcement", "{text}"),
    },
    "kinder_homework": {
        "uz": ("{group}: {subject} boʻyicha vazifa", "{text}"),
        "ru": ("{group}: задание по предмету {subject}", "{text}"),
        "en": ("{group}: {subject} homework", "{text}"),
    },
})


def render(kind: str, language: str, params: dict) -> tuple[str, str]:
    variants = TEXTS[kind]
    title, body = variants.get(language) or variants["uz"]
    safe = {k: str(v) for k, v in params.items()}
    return title.format(**safe), body.format(**safe)


# Dori, shifokor va emlash (care). To the parents:
TEXTS.update({
    "dose_late": {
        "uz": ("{child} dorini ichmadi", "{medicine}, soat {time}. Bola telefonida hali belgilanmagan."),
        "ru": ("{child} не принял(а) лекарство", "{medicine}, в {time}. На телефоне ребёнка ещё не отмечено."),
        "en": ("{child} has not taken a medicine", "{medicine} at {time}. Not marked on the child's phone yet."),
    },
    "visit_day": {
        "uz": ("Eslatma: {title}", "{child}, {day} soat {time}."),
        "ru": ("Напоминание: {title}", "{child}, {day} в {time}."),
        "en": ("Reminder: {title}", "{child}, {day} at {time}."),
    },
    "visit_hour": {
        "uz": ("Bir soatdan keyin: {title}", "{child}, soat {time}."),
        "ru": ("Через час: {title}", "{child}, в {time}."),
        "en": ("In an hour: {title}", "{child} at {time}."),
    },
})


# Kundalik (0.13.0). To the family, when the child adds a mark from school:
TEXTS.update({
    "grade_new": {
        "uz": ("{child}: yangi baho", "{subject} fanidan {value}"),
        "ru": ("{child}: новая оценка", "{subject}: {value}"),
        "en": ("{child}: a new mark", "{subject}: {value}"),
    },
})
