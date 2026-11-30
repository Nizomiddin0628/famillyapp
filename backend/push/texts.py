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
    "uninstall_attempt": {
        "uz": ("{child} ilovani o'chirmoqchi bo'ldi", "Telefonni tekshiring."),
        "ru": ("{child} пытался(ась) удалить приложение", "Проверьте телефон."),
        "en": ("{child} tried to remove the app", "Check the phone."),
    },
    "member_joined": {
        "uz": ("{name} oilaga qo'shildi", ""),
        "ru": ("{name} присоединился(ась) к семье", ""),
        "en": ("{name} joined the family", ""),
    },
}


def render(kind: str, language: str, params: dict) -> tuple[str, str]:
    variants = TEXTS[kind]
    title, body = variants.get(language) or variants["uz"]
    safe = {k: str(v) for k, v in params.items()}
    return title.format(**safe), body.format(**safe)
