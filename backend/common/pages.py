"""The two public pages the app's Profil screen opens: /privacy/ and /terms/, in Uzbek, Russian and English.

Google Play asks for the address of a privacy policy too. The text says what the server and the app
really do (see backend/README.md); when that changes, change all three languages and UPDATED with
them. The operator's name and a contact come from OPERATOR_NAME and SUPPORT_CONTACT in .env; without
them the page names the team and the app's own "Yordam va fikr" form. How long data is kept comes
from the settings (LOCATION_RETENTION_DAYS and the others), so the page and the cleanup job agree.

The language: ?lang=uz|ru|en (the app adds the one it shows), else the browser's, else Uzbek.
"""

from django.conf import settings
from django.http import HttpResponse
from django.utils.html import escape
from django.views.decorators.http import require_GET

LANGUAGES = ("uz", "ru", "en")
UPDATED = {"uz": "2026-yil 5-dekabr", "ru": "5 декабря 2026 года", "en": "5 December 2026"}
DRAFT = {"uz": "Dastlabki tahrir. Oxirgi yangilanish:", "ru": "Первая редакция. Последнее обновление:", "en": "First edition. Last updated:"}
TITLES = {
    "privacy": {"uz": "Maxfiylik siyosati", "ru": "Политика конфиденциальности", "en": "Privacy policy"},
    "terms": {"uz": "Foydalanish shartlari", "ru": "Условия использования", "en": "Terms of use"},
}
TEAM = {"uz": "Birga jamoasi", "ru": "команда Birga", "en": "the Birga team"}
CONTACT = {
    "uz": ("Savol va murojaatlar uchun: {0} yoki ilovadagi «Yordam va fikr» boʻlimi.",
           "Savol va murojaatlar uchun ilovadagi «Yordam va fikr» boʻlimidan yozing."),
    "ru": ("По вопросам и обращениям: {0} или раздел «Помощь и отзыв» в приложении.",
           "По вопросам и обращениям пишите через раздел «Помощь и отзыв» в приложении."),
    "en": ("For questions and requests: {0} or «Help and feedback» in the app.",
           "For questions and requests, write through «Help and feedback» in the app."),
}

# The colours are the ones of the app (design v2), light and dark.
FRAME = """<!doctype html>
<html lang="__LANG__">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>Birga: __TITLE__</title>
<style>
:root { --bg: #EEF0FB; --card: #FFFFFF; --text: #121735; --second: #5C6278; --brand: #2B45D9; }
@media (prefers-color-scheme: dark) {
  :root { --bg: #0B0E22; --card: #161A36; --text: #F2F3FB; --second: #A4AACB; --brand: #9DAAFF; }
}
* { box-sizing: border-box; }
body { margin: 0; padding: 24px 20px 48px; background: var(--bg); color: var(--text);
  font: 16px/1.55 system-ui, -apple-system, "Segoe UI", Roboto, sans-serif; }
main { max-width: 680px; margin: 0 auto; }
.top { display: flex; justify-content: space-between; align-items: baseline; gap: 12px; flex-wrap: wrap; }
.name { color: var(--brand); font-size: 26px; font-weight: 800; margin: 0 0 4px; }
.langs a { color: var(--second); text-decoration: none; margin-left: 12px; font-size: 15px; }
.langs a.on { color: var(--brand); font-weight: 700; }
h1 { font-size: 24px; line-height: 1.25; margin: 0 0 6px; }
.date { color: var(--second); font-size: 14px; margin: 0 0 20px; }
section { background: var(--card); border-radius: 22px; padding: 18px 20px; margin: 0 0 12px; }
h2 { font-size: 18px; line-height: 1.3; margin: 0 0 8px; }
p { margin: 0 0 10px; }
ul { margin: 0 0 10px; padding-left: 20px; }
li { margin: 0 0 6px; }
section > :last-child { margin-bottom: 0; }
section a { color: var(--brand); }
</style>
</head>
<body>
<main>
<div class="top"><p class="name">Birga</p><p class="langs">__LANGS__</p></div>
<h1>__TITLE__</h1>
<p class="date">__DRAFT__ __UPDATED__.</p>
__BODY__
</main>
</body>
</html>
"""

PRIVACY = {}
TERMS = {}

PRIVACY["uz"] = """
<section>
<h2>Qisqacha</h2>
<p>Birga oilalar uchun ilova: ota-ona bolaning telefondagi vaqtini vazifa va ragʻbat orqali tartibga soladi. Ilova yashirin ishlamaydi: bola telefonida «Himoya yoqilgan» bildirishnomasi doim turadi va «Ota-onam nimani koʻradi» sahifasi bor.</p>
<p>Biz maʼlumotni sotmaymiz, reklama uchun ishlatmaymiz va reklama koʻrsatmaymiz.</p>
</section>
<section>
<h2>Kim javobgar</h2>
<p>Maʼlumotlar uchun __OPERATOR__ javob beradi. __CONTACT__</p>
</section>
<section>
<h2>Qanday maʼlumot yigʻiladi</h2>
<p>Kattalar (ota-ona, buvi va bobo):</p>
<ul>
<li>telefon raqami, ism va ilova tili: hisobga kirish va xabarlar uchun;</li>
<li>oila nomi, oiladagi kattalar va ularning roli;</li>
<li>oʻz vazifalari, qadamlar, mashqlar, yurish va yugurish yoʻli, kiritilgan boʻlsa vazn va boʻy (Sogʻlom hayot boʻlimi uchun);</li>
<li>jamoaga yozilgan murojaatlar.</li>
</ul>
<p>Bola (faqat ota-ona ulagan telefondan):</p>
<ul>
<li>bolaning ismi va ota-ona kiritgan sozlamalar;</li>
<li>telefon modeli va oʻrnatilgan ilovalar roʻyxati;</li>
<li>har ilova kuniga necha daqiqa ishlatilgani;</li>
<li>joylashuv (ruxsat berilgan boʻlsa) va SOS tugmasi bosilgani;</li>
<li>vazifani bajarganini koʻrsatuvchi rasmlar;</li>
<li>qadamlar, mashqlar, yurish va yugurish yoʻli;</li>
<li>himoya oʻchirilgani yoki ilovani oʻchirishga urinish haqida belgi.</li>
</ul>
<p>Bogʻcha va maktab boʻlimi (ota-ona bolani guruhga qoʻshgan boʻlsa):</p>
<ul>
<li>ota-ona tarbiyachi yoki oʻqituvchiga yozgan xabarlar (ovqat, dori, kim olib ketadi, kelmasligi) va doimiy eslatmalar, masalan allergiya;</li>
<li>tarbiyachining javoblari, davomat belgilari, kunlik menyu va eʼlonlar;</li>
<li>tarbiyachi yoki oʻqituvchining ismi, telefon raqami, guruh nomi va joyi.</li>
</ul>
</section>
<section>
<h2>Nima yigʻilmaydi</h2>
<ul>
<li>xabarlar, qoʻngʻiroqlar va ularning mazmuni;</li>
<li>brauzer tarixi va saytlar ichidagi mazmun;</li>
<li>kontaktlar, galereyadagi boshqa rasmlar, mikrofon yozuvi;</li>
<li>parollar va toʻlov kartasi maʼlumotlari.</li>
</ul>
<p>Mashqlarni sanashda kamera tasviri faqat telefonning oʻzida koʻriladi: video hech qayerga yuborilmaydi va saqlanmaydi.</p>
</section>
<section>
<h2>Nima uchun ishlatiladi</h2>
<ul>
<li>ota-onaga bolaning ekran vaqti, vazifalari, ballari va joylashuvini koʻrsatish;</li>
<li>bola telefonida ota-ona qoʻygan limit va qoidalarni bajarish;</li>
<li>SOS va boshqa ogohlantirishlarni oiladagi kattalarga yetkazish;</li>
<li>ota-ona va tarbiyachi oʻrtasida bola haqidagi xabarlarni yetkazish;</li>
<li>xizmatni ishlatib turish va nosozliklarni tuzatish.</li>
</ul>
</section>
<section>
<h2>Kim koʻradi</h2>
<p>Bolaning maʼlumotini faqat oʻsha oilaga qoʻshilgan kattalar koʻradi. Buvi va bobo (kuzatuvchi) koʻradi, lekin qoidalarni oʻzgartira olmaydi.</p>
<p>Tarbiyachi yoki oʻqituvchi faqat ota-ona unga yozgan xabarlarni, doimiy eslatmalarni, bolaning ismini va ota-onaning ismi va telefon raqamini koʻradi. Joylashuv, ekran vaqti va boshqa maʼlumotlar unga koʻrinmaydi. Bolani guruhga faqat ota-ona qoʻshadi va istalgan payt chiqara oladi.</p>
<p>Xizmat ishlashi uchun ayrim maʼlumot quyidagilarga uzatiladi:</p>
<ul>
<li>SMS yuboruvchi xizmat: kirish kodini yuborish uchun telefon raqami; tarbiyachida ilova boʻlmasa, ota-ona yozgan xabar ham uning raqamiga SMS boʻlib boradi;</li>
<li>bildirishnoma xizmati (Google Firebase, ulanganda): telefonga xabar yetkazish uchun texnik belgi;</li>
<li>xarita (OpenFreeMap, OpenStreetMap maʼlumoti): xarita rasmlari shu serverdan yuklanadi; u telefonning internet manzilini va koʻrilayotgan hududni koʻradi, lekin ism, raqam va joylashuv nuqtalarini olmaydi;</li>
<li>Telegram: faqat oʻzingiz haftalik hisobotni ulagan boʻlsangiz.</li>
</ul>
<p>Qonun talab qilgan hollardan tashqari maʼlumot boshqa hech kimga berilmaydi.</p>
</section>
<section>
<h2>Qancha saqlanadi</h2>
<ul>
<li>vazifa rasmlari: __PHOTO__, keyin oʻchadi;</li>
<li>joylashuv nuqtalari: __PLACES__gacha;</li>
<li>ilovalardan foydalanish vaqti: __USAGE__gacha;</li>
<li>bogʻcha va maktab xabarlari, davomat, menyu va eʼlonlar: __KINDER__gacha; bola guruhdan chiqqanda yoki guruh yopilganda: __ENDED__dan keyin hammasi oʻchadi;</li>
<li>kirish kodlari: 1 kun;</li>
<li>qolgan maʼlumot: hisob oʻchirilguncha.</li>
</ul>
</section>
<section>
<h2>Sizning huquqlaringiz</h2>
<ul>
<li>Ilovada «Profil» boʻlimida ismingizni oʻzgartirishingiz mumkin.</li>
<li>Bola telefonini istalgan payt uzishingiz, bolani yoki oilani oʻchirishingiz mumkin: uning maʼlumoti ham oʻchadi.</li>
<li>«Profil», «Hisobni oʻchirish»: hisobingiz va siz yaratgan oila (boshqa ota-ona boʻlmasa) butunlay oʻchiriladi.</li>
<li>Maʼlumotingiz nusxasini soʻrash yoki savol berish uchun bizga yozing.</li>
</ul>
</section>
<section>
<h2>Bolalar</h2>
<p>Hisobni faqat kattalar ochadi. Bola telefoni faqat ota-ona bergan kod va ota-onaning tasdigʻi bilan ulanadi. Ilovani bolaning telefoniga uning xabarisiz oʻrnatish va yashirish mumkin emas.</p>
</section>
<section>
<h2>Oʻzgarishlar</h2>
<p>Bu hujjat yangilanishi mumkin. Yangilangan sana yuqorida turadi.</p>
</section>
"""

PRIVACY["ru"] = """
<section>
<h2>Коротко</h2>
<p>Birga — приложение для семьи: родители упорядочивают время ребёнка в телефоне через задания и поощрение. Приложение не работает тайно: на телефоне ребёнка всегда видно уведомление «Защита включена» и есть страница «Что видят родители».</p>
<p>Мы не продаём данные, не используем их для рекламы и не показываем рекламу.</p>
</section>
<section>
<h2>Кто отвечает</h2>
<p>За данные отвечает __OPERATOR__. __CONTACT__</p>
</section>
<section>
<h2>Какие данные собираются</h2>
<p>Взрослые (родители, бабушки и дедушки):</p>
<ul>
<li>номер телефона, имя и язык приложения: для входа в аккаунт и сообщений;</li>
<li>название семьи, взрослые в семье и их роли;</li>
<li>собственные задания, шаги, упражнения, путь ходьбы и бега, вес и рост, если введены (для раздела «Здоровая жизнь»);</li>
<li>обращения к команде.</li>
</ul>
<p>Ребёнок (только с телефона, который подключили родители):</p>
<ul>
<li>имя ребёнка и настройки, введённые родителями;</li>
<li>модель телефона и список установленных приложений;</li>
<li>сколько минут в день использовалось каждое приложение;</li>
<li>местоположение (если разрешено) и нажатия кнопки SOS;</li>
<li>фото, подтверждающие выполнение задания;</li>
<li>шаги, упражнения, путь ходьбы и бега;</li>
<li>отметки о выключении защиты или попытке удалить приложение.</li>
</ul>
<p>Раздел «Детсад и школа» (если родитель добавил ребёнка в группу):</p>
<ul>
<li>сообщения родителя воспитателю или учителю (питание, лекарства, кто заберёт, отсутствие) и постоянные напоминания, например об аллергии;</li>
<li>ответы воспитателя, отметки посещаемости, меню дня и объявления;</li>
<li>имя и номер телефона воспитателя или учителя, название и место группы.</li>
</ul>
</section>
<section>
<h2>Что не собирается</h2>
<ul>
<li>сообщения, звонки и их содержание;</li>
<li>история браузера и содержимое сайтов;</li>
<li>контакты, другие фото из галереи, записи микрофона;</li>
<li>пароли и данные платёжных карт.</li>
</ul>
<p>При подсчёте упражнений изображение с камеры обрабатывается только на самом телефоне: видео никуда не отправляется и не сохраняется.</p>
</section>
<section>
<h2>Для чего используются</h2>
<ul>
<li>показывать родителям экранное время, задания, баллы и местоположение ребёнка;</li>
<li>применять на телефоне ребёнка лимиты и правила, заданные родителями;</li>
<li>доставлять SOS и другие предупреждения взрослым в семье;</li>
<li>передавать сообщения о ребёнке между родителями и воспитателем;</li>
<li>поддерживать работу сервиса и исправлять сбои.</li>
</ul>
</section>
<section>
<h2>Кто видит</h2>
<p>Данные ребёнка видят только взрослые, добавленные в эту семью. Бабушки и дедушки (наблюдатели) видят их, но не могут менять правила.</p>
<p>Воспитатель или учитель видит только сообщения, которые написал ему родитель, постоянные напоминания, имя ребёнка, а также имя и номер телефона родителя. Местоположение, экранное время и другие данные ему не видны. Добавить ребёнка в группу может только родитель, и он может в любой момент его оттуда убрать.</p>
<p>Для работы сервиса часть данных передаётся:</p>
<ul>
<li>сервису отправки SMS: номер телефона для отправки кода входа; если у воспитателя нет приложения, сообщение родителя приходит на его номер по SMS;</li>
<li>сервису уведомлений (Google Firebase, если подключён): технический идентификатор для доставки сообщений на телефон;</li>
<li>карте (OpenFreeMap, данные OpenStreetMap): изображения карты загружаются с её сервера; он видит интернет-адрес телефона и просматриваемый район, но не получает имён, номеров и точек местоположения;</li>
<li>Telegram: только если вы сами подключили еженедельный отчёт.</li>
</ul>
<p>Кроме случаев, предусмотренных законом, данные никому больше не передаются.</p>
</section>
<section>
<h2>Сколько хранятся</h2>
<ul>
<li>фото заданий: __PHOTO__, затем удаляются;</li>
<li>точки местоположения: до __PLACES__;</li>
<li>время использования приложений: до __USAGE__;</li>
<li>сообщения детсада и школы, посещаемость, меню и объявления: до __KINDER__; когда ребёнок вышел из группы или группа закрыта, всё удаляется через __ENDED__;</li>
<li>коды входа: 1 день;</li>
<li>остальные данные: до удаления аккаунта.</li>
</ul>
</section>
<section>
<h2>Ваши права</h2>
<ul>
<li>В разделе «Профиль» приложения можно изменить своё имя.</li>
<li>В любой момент можно отключить телефон ребёнка, удалить ребёнка или семью: их данные тоже удаляются.</li>
<li>«Профиль», «Удалить аккаунт»: ваш аккаунт и созданная вами семья (если в ней нет другого родителя) удаляются полностью.</li>
<li>Чтобы запросить копию своих данных или задать вопрос, напишите нам.</li>
</ul>
</section>
<section>
<h2>Дети</h2>
<p>Аккаунт открывают только взрослые. Телефон ребёнка подключается только по коду родителя и с подтверждением родителя. Установить и скрыть приложение на телефоне ребёнка без его ведома нельзя.</p>
</section>
<section>
<h2>Изменения</h2>
<p>Этот документ может обновляться. Дата обновления указана вверху.</p>
</section>
"""

PRIVACY["en"] = """
<section>
<h2>In short</h2>
<p>Birga is an app for families: parents bring order to a child's phone time through tasks and rewards. The app never works in secret: the child's phone always shows the «Protection is on» notification and has a «What my parents see» page.</p>
<p>We do not sell data, do not use it for advertising and do not show ads.</p>
</section>
<section>
<h2>Who is responsible</h2>
<p>The data is the responsibility of __OPERATOR__. __CONTACT__</p>
</section>
<section>
<h2>What is collected</h2>
<p>Adults (parents, grandparents):</p>
<ul>
<li>phone number, name and the app's language: to sign in and for messages;</li>
<li>the family's name, the adults in it and their roles;</li>
<li>their own tasks, steps, exercises, walking and running routes, and weight and height if entered (for Healthy life);</li>
<li>messages written to the team.</li>
</ul>
<p>The child (only from a phone the parents connected):</p>
<ul>
<li>the child's name and the settings the parents entered;</li>
<li>the phone model and the list of installed apps;</li>
<li>how many minutes a day each app was used;</li>
<li>location (if allowed) and presses of the SOS button;</li>
<li>photos showing a task was done;</li>
<li>steps, exercises, walking and running routes;</li>
<li>a mark that protection was switched off or someone tried to uninstall the app.</li>
</ul>
<p>Kindergarten &amp; school (if a parent added the child to a group):</p>
<ul>
<li>notes a parent writes to the teacher (food, medicine, who picks up, absences) and standing notes, such as an allergy;</li>
<li>the teacher's answers, attendance marks, the day's menu and announcements;</li>
<li>the teacher's name and phone number, the group's name and place.</li>
</ul>
</section>
<section>
<h2>What is not collected</h2>
<ul>
<li>messages, calls and what they say;</li>
<li>browser history and what is inside websites;</li>
<li>contacts, other photos in the gallery, microphone recordings;</li>
<li>passwords and payment card details.</li>
</ul>
<p>When exercises are counted, the camera picture is looked at only on the phone itself: the video is never sent anywhere or saved.</p>
</section>
<section>
<h2>What it is used for</h2>
<ul>
<li>showing parents the child's screen time, tasks, points and location;</li>
<li>applying the parents' limits and rules on the child's phone;</li>
<li>delivering SOS and other alerts to the adults in the family;</li>
<li>passing notes about the child between parents and the teacher;</li>
<li>keeping the service running and fixing faults.</li>
</ul>
</section>
<section>
<h2>Who sees it</h2>
<p>A child's data is seen only by the adults added to that family. Grandparents (viewers) see it but cannot change the rules.</p>
<p>A teacher sees only the notes a parent wrote to them, the standing notes, the child's name, and the parent's name and phone number. Location, screen time and everything else stay hidden from them. Only a parent can add a child to a group, and can take the child out at any time.</p>
<p>For the service to work, some data goes to:</p>
<ul>
<li>the SMS service: the phone number, to send the sign-in code; if a teacher has no app, a parent's note also goes to the teacher's number by SMS;</li>
<li>the notification service (Google Firebase, once connected): a technical token to deliver messages to the phone;</li>
<li>the map (OpenFreeMap, OpenStreetMap data): map images load from its server, which sees the phone's internet address and the area being viewed, but gets no names, numbers or location points;</li>
<li>Telegram: only if you connected the weekly report yourself.</li>
</ul>
<p>Apart from what the law requires, data is given to nobody else.</p>
</section>
<section>
<h2>How long it is kept</h2>
<ul>
<li>task photos: __PHOTO__, then deleted;</li>
<li>location points: up to __PLACES__;</li>
<li>app usage time: up to __USAGE__;</li>
<li>kindergarten and school notes, attendance, menus and announcements: up to __KINDER__; when a child leaves a group or the group is closed, everything is deleted after __ENDED__;</li>
<li>sign-in codes: 1 day;</li>
<li>everything else: until the account is deleted.</li>
</ul>
</section>
<section>
<h2>Your rights</h2>
<ul>
<li>You can change your name in the app's «Profile».</li>
<li>You can disconnect the child's phone, delete the child or the family at any time: their data is deleted too.</li>
<li>«Profile», «Delete the account»: your account and the family you made (if there is no other parent) are deleted completely.</li>
<li>Write to us to ask for a copy of your data or with any question.</li>
</ul>
</section>
<section>
<h2>Children</h2>
<p>Only adults open an account. A child's phone connects only with a parent's code and the parent's approval. The app cannot be installed and hidden on a child's phone without the child knowing.</p>
</section>
<section>
<h2>Changes</h2>
<p>This document may be updated. The date of the update is at the top.</p>
</section>
"""

TERMS["uz"] = """
<section>
<h2>Xizmat haqida</h2>
<p>Birga ota-onaga bolaning telefondagi vaqtini tartibga solish, vazifa va sovgʻalar belgilash, joylashuvni koʻrish, oila aʼzolarining faolligini kuzatish va bogʻcha yoki maktabdagi tarbiyachi bilan bola haqida yozishish imkonini beradi. Xizmatni __OPERATOR__ taqdim etadi.</p>
</section>
<section>
<h2>Kim foydalanishi mumkin</h2>
<ul>
<li>Hisobni 18 yoshga toʻlgan shaxs ochadi.</li>
<li>Bola telefonini faqat bolaning ota-onasi yoki qonuniy vakili ulaydi.</li>
<li>Ilovani boshqa kattalarni yashirincha kuzatish uchun ishlatish taqiqlanadi.</li>
<li>Tarbiyachi yoki oʻqituvchi ota-onalar yozgan maʼlumotni faqat bolaga gʻamxoʻrlik qilish uchun ishlatadi va boshqalarga bermaydi.</li>
</ul>
</section>
<section>
<h2>Hisob</h2>
<p>Hisobga telefon raqami va SMS kod bilan kiriladi. Kodni hech kimga bermang. Hisobingiz orqali qilingan amallar uchun oʻzingiz javob berasiz.</p>
</section>
<section>
<h2>Tariflar</h2>
<p>Ilovaning asosiy qismi bepul. «Oila Premium» tarifi qoʻshimcha imkoniyat beradi; narxi va shartlari ilovaning «Tariflar» sahifasida koʻrsatiladi. Toʻlov tartibi ishga tushganda shu yerda yoziladi.</p>
</section>
<section>
<h2>Xizmatning chegaralari</h2>
<ul>
<li>Ilova ota-ona eʼtiborining oʻrnini bosmaydi: u yordamchi vosita.</li>
<li>Joylashuv, ekran vaqti va mashqlarni sanash telefon, internet va sozlamalarga bogʻliq, shuning uchun xato yoki kechikish boʻlishi mumkin.</li>
<li>Shoshilinch ishda (ayniqsa dori haqida) faqat xabarga tayanmang: tarbiyachi koʻrganini ilovada tekshiring yoki qoʻngʻiroq qiling.</li>
<li>Bola telefonida ilova oʻchirilsa yoki ruxsatlar olib tashlansa, qoidalar ishlamaydi; bu haqda ota-onaga xabar beriladi.</li>
<li>Xizmat vaqtincha toʻxtashi yoki oʻzgarishi mumkin.</li>
</ul>
</section>
<section>
<h2>Maʼlumotlar</h2>
<p>Qanday maʼlumot yigʻilishi va saqlanishi <a href="/privacy/__QUERY__">Maxfiylik siyosati</a>da yozilgan.</p>
</section>
<section>
<h2>Hisobni yopish</h2>
<p>Hisobingizni istalgan payt ilovada oʻchirishingiz mumkin. Shartlar qoʻpol buzilsa, hisobni toʻxtatib qoʻyishimiz mumkin.</p>
</section>
<section>
<h2>Oʻzgarishlar va aloqa</h2>
<p>Shartlar yangilanishi mumkin; yangilangan sana yuqorida turadi. __CONTACT__</p>
</section>
"""

TERMS["ru"] = """
<section>
<h2>О сервисе</h2>
<p>Birga помогает родителям упорядочить время ребёнка в телефоне, назначать задания и подарки, видеть местоположение, следить за активностью членов семьи и переписываться о ребёнке с воспитателем в детсаду или учителем в школе. Сервис предоставляет __OPERATOR__.</p>
</section>
<section>
<h2>Кто может пользоваться</h2>
<ul>
<li>Аккаунт открывает лицо, достигшее 18 лет.</li>
<li>Телефон ребёнка подключает только родитель или законный представитель ребёнка.</li>
<li>Запрещено использовать приложение для тайного наблюдения за другими взрослыми.</li>
<li>Воспитатель или учитель использует сведения от родителей только для заботы о ребёнке и никому их не передаёт.</li>
</ul>
</section>
<section>
<h2>Аккаунт</h2>
<p>Вход выполняется по номеру телефона и коду из SMS. Никому не сообщайте код. За действия, совершённые через ваш аккаунт, отвечаете вы.</p>
</section>
<section>
<h2>Тарифы</h2>
<p>Основная часть приложения бесплатна. Тариф «Семейный Premium» даёт дополнительные возможности; цена и условия указаны на странице «Тарифы» в приложении. Порядок оплаты появится здесь, когда она заработает.</p>
</section>
<section>
<h2>Ограничения сервиса</h2>
<ul>
<li>Приложение не заменяет внимание родителей: это вспомогательный инструмент.</li>
<li>Местоположение, экранное время и подсчёт упражнений зависят от телефона, интернета и настроек, поэтому возможны ошибки и задержки.</li>
<li>В срочных делах (особенно о лекарстве) не полагайтесь только на сообщение: проверьте в приложении, что воспитатель его прочитал, или позвоните.</li>
<li>Если на телефоне ребёнка удалить приложение или снять разрешения, правила перестают работать; родителям приходит об этом сообщение.</li>
<li>Сервис может временно останавливаться или меняться.</li>
</ul>
</section>
<section>
<h2>Данные</h2>
<p>Какие данные собираются и как хранятся, описано в <a href="/privacy/__QUERY__">Политике конфиденциальности</a>.</p>
</section>
<section>
<h2>Закрытие аккаунта</h2>
<p>Вы можете удалить аккаунт в приложении в любой момент. При грубом нарушении условий мы можем приостановить аккаунт.</p>
</section>
<section>
<h2>Изменения и связь</h2>
<p>Условия могут обновляться; дата обновления указана вверху. __CONTACT__</p>
</section>
"""

TERMS["en"] = """
<section>
<h2>About the service</h2>
<p>Birga lets parents bring order to a child's phone time, set tasks and rewards, see the location, follow the family's activity and write to the child's kindergarten or school teacher about the child. The service is provided by __OPERATOR__.</p>
</section>
<section>
<h2>Who may use it</h2>
<ul>
<li>An account is opened by a person aged 18 or over.</li>
<li>A child's phone is connected only by the child's parent or legal guardian.</li>
<li>Using the app to secretly watch other adults is forbidden.</li>
<li>A teacher uses what parents write only to care for the child and gives it to nobody else.</li>
</ul>
</section>
<section>
<h2>The account</h2>
<p>You sign in with your phone number and an SMS code. Never give the code to anyone. You are responsible for what is done through your account.</p>
</section>
<section>
<h2>Plans</h2>
<p>The main part of the app is free. The «Family Premium» plan adds more; its price and conditions are on the app's «Plans» page. How to pay will be described here once payment works.</p>
</section>
<section>
<h2>Limits of the service</h2>
<ul>
<li>The app does not replace a parent's attention: it is a helper.</li>
<li>Location, screen time and exercise counts depend on the phone, the internet and the settings, so mistakes and delays can happen.</li>
<li>For anything urgent (above all medicine), do not rely on a note alone: check in the app that the teacher has seen it, or call.</li>
<li>If the app is uninstalled or its permissions are removed on the child's phone, the rules stop working; the parents are told.</li>
<li>The service may stop for a while or change.</li>
</ul>
</section>
<section>
<h2>Data</h2>
<p>What data is collected and how it is kept is described in the <a href="/privacy/__QUERY__">Privacy policy</a>.</p>
</section>
<section>
<h2>Closing the account</h2>
<p>You can delete your account in the app at any time. If the terms are seriously broken, we may suspend the account.</p>
</section>
<section>
<h2>Changes and contact</h2>
<p>The terms may be updated; the date of the update is at the top. __CONTACT__</p>
</section>
"""


def days(n: int, lang: str, until: bool = False) -> str:
    """"30 kun", "30 дней", "30 days". until: after Russian «до», which wants «21 дня», «30 дней»."""
    if lang == "ru":
        last, tens = n % 10, n % 100
        if until:
            word = "дня" if last == 1 and tens != 11 else "дней"
        else:
            word = "день" if last == 1 and tens != 11 else "дня" if 2 <= last <= 4 and not 12 <= tens <= 14 else "дней"
        return f"{n} {word}"
    if lang == "en":
        return f"{n} day" if n == 1 else f"{n} days"
    return f"{n} kun"


def language(request) -> str:
    asked = request.GET.get("lang", "")[:2].lower()
    if asked in LANGUAGES:
        return asked
    for part in request.headers.get("Accept-Language", "").split(","):
        code = part.split(";")[0].strip()[:2].lower()
        if code in LANGUAGES:
            return code
    return "uz"


def _page(request, name: str, bodies: dict) -> HttpResponse:
    lang = language(request)
    team = escape(settings.OPERATOR_NAME) or TEAM[lang]
    with_contact, without = CONTACT[lang]
    contact = with_contact.format(escape(settings.SUPPORT_CONTACT)) if settings.SUPPORT_CONTACT else without
    body = bodies[lang]
    for key, value in {
        "__OPERATOR__": team,
        "__CONTACT__": contact,
        "__PHOTO__": days(settings.TASK_PHOTO_RETENTION_DAYS, lang),
        "__PLACES__": days(settings.LOCATION_RETENTION_DAYS, lang, until=True),
        "__USAGE__": days(settings.USAGE_RETENTION_DAYS, lang, until=True),
        "__KINDER__": days(settings.KINDER_RETENTION_DAYS, lang, until=True),
        "__ENDED__": days(settings.ENDED_KINDER_DAYS, lang),
        "__QUERY__": f"?lang={lang}",
    }.items():
        body = body.replace(key, value)
    on = ' class="on"'
    links = " ".join(
        f'<a href="?lang={code}"{on if code == lang else ""}>{label}</a>'
        for code, label in (("uz", "Oʻzbekcha"), ("ru", "Русский"), ("en", "English"))
    )
    html = FRAME
    for key, value in {
        "__LANG__": lang,
        "__LANGS__": links,
        "__DRAFT__": DRAFT[lang],
        "__UPDATED__": UPDATED[lang],
        "__TITLE__": TITLES[name][lang],
        "__BODY__": body,
    }.items():
        html = html.replace(key, value)
    response = HttpResponse(html, content_type="text/html; charset=utf-8")
    response["Content-Language"] = lang
    response["Vary"] = "Accept-Language"
    return response


@require_GET
def privacy(request):
    return _page(request, "privacy", PRIVACY)


@require_GET
def terms(request):
    return _page(request, "terms", TERMS)
