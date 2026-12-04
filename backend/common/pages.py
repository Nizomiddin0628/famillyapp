"""The two public pages the app's Profil screen opens: /privacy/ and /terms/.

Google Play asks for the address of a privacy policy too. The text says what the server and the app
really do (see backend/README.md); when that changes, change the text and UPDATED with it. The
operator's name and a contact come from OPERATOR_NAME and SUPPORT_CONTACT in .env; without them
the page names the team and the app's own "Yordam va fikr" form.
"""

from django.conf import settings
from django.http import HttpResponse
from django.utils.html import escape
from django.views.decorators.http import require_GET

UPDATED = "2026-yil 4-dekabr"

# The colours are the ones of the app (design v2), light and dark.
FRAME = """<!doctype html>
<html lang="uz">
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
.name { color: var(--brand); font-size: 26px; font-weight: 800; margin: 0 0 4px; }
h1 { font-size: 24px; line-height: 1.25; margin: 0 0 6px; }
.date { color: var(--second); font-size: 14px; margin: 0 0 20px; }
section { background: var(--card); border-radius: 22px; padding: 18px 20px; margin: 0 0 12px; }
h2 { font-size: 18px; line-height: 1.3; margin: 0 0 8px; }
p { margin: 0 0 10px; }
ul { margin: 0 0 10px; padding-left: 20px; }
li { margin: 0 0 6px; }
section > :last-child { margin-bottom: 0; }
</style>
</head>
<body>
<main>
<p class="name">Birga</p>
<h1>__TITLE__</h1>
<p class="date">Dastlabki tahrir. Oxirgi yangilanish: __UPDATED__.</p>
__BODY__
</main>
</body>
</html>
"""

PRIVACY = """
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
<li>telefon raqami va ism: hisobga kirish uchun;</li>
<li>oila nomi, oiladagi kattalar va ularning roli;</li>
<li>oʻz vazifalari, qadamlar, mashqlar va yugurishlar (Sogʻlom hayot boʻlimi yoqilgan boʻlsa);</li>
<li>jamoaga yozilgan murojaatlar.</li>
</ul>
<p>Bola (faqat ota-ona ulagan telefondan):</p>
<ul>
<li>bolaning ismi va ota-ona kiritgan sozlamalar;</li>
<li>telefon modeli va oʻrnatilgan ilovalar roʻyxati;</li>
<li>har ilova kuniga necha daqiqa ishlatilgani;</li>
<li>joylashuv (ruxsat berilgan boʻlsa) va SOS tugmasi bosilgani;</li>
<li>vazifani bajarganini koʻrsatuvchi rasmlar;</li>
<li>qadamlar, mashqlar va yugurishlar;</li>
<li>himoya oʻchirilgani yoki ilovani oʻchirishga urinish haqida belgi.</li>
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
</section>
<section>
<h2>Nima uchun ishlatiladi</h2>
<ul>
<li>ota-onaga bolaning ekran vaqti, vazifalari, ballari va joylashuvini koʻrsatish;</li>
<li>bola telefonida ota-ona qoʻygan limit va qoidalarni bajarish;</li>
<li>SOS va boshqa ogohlantirishlarni oiladagi kattalarga yetkazish;</li>
<li>xizmatni ishlatib turish va nosozliklarni tuzatish.</li>
</ul>
</section>
<section>
<h2>Kim koʻradi</h2>
<p>Bolaning maʼlumotini faqat oʻsha oilaga qoʻshilgan kattalar koʻradi. Buvi va bobo (kuzatuvchi) koʻradi, lekin qoidalarni oʻzgartira olmaydi.</p>
<p>Xizmat ishlashi uchun ayrim maʼlumot quyidagilarga uzatiladi:</p>
<ul>
<li>SMS yuboruvchi xizmat: kirish kodini yuborish uchun telefon raqami;</li>
<li>bildirishnoma xizmati (Google Firebase, ulanganda): telefonga xabar yetkazish uchun texnik belgi;</li>
<li>Telegram: faqat oʻzingiz haftalik hisobotni ulagan boʻlsangiz.</li>
</ul>
<p>Qonun talab qilgan hollardan tashqari maʼlumot boshqa hech kimga berilmaydi.</p>
</section>
<section>
<h2>Qancha saqlanadi</h2>
<ul>
<li>vazifa rasmlari: 7 kun, keyin oʻchadi;</li>
<li>joylashuv nuqtalari: 30 kungacha;</li>
<li>ilovalardan foydalanish vaqti: 180 kungacha;</li>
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

TERMS = """
<section>
<h2>Xizmat haqida</h2>
<p>Birga ota-onaga bolaning telefondagi vaqtini tartibga solish, vazifa va sovgʻalar belgilash, joylashuvni koʻrish va oila aʼzolarining faolligini kuzatish imkonini beradi. Xizmatni __OPERATOR__ taqdim etadi.</p>
</section>
<section>
<h2>Kim foydalanishi mumkin</h2>
<ul>
<li>Hisobni 18 yoshga toʻlgan shaxs ochadi.</li>
<li>Bola telefonini faqat bolaning ota-onasi yoki qonuniy vakili ulaydi.</li>
<li>Ilovani boshqa kattalarni yashirincha kuzatish uchun ishlatish taqiqlanadi.</li>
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
<li>Bola telefonida ilova oʻchirilsa yoki ruxsatlar olib tashlansa, qoidalar ishlamaydi; bu haqda ota-onaga xabar beriladi.</li>
<li>Xizmat vaqtincha toʻxtashi yoki oʻzgarishi mumkin.</li>
</ul>
</section>
<section>
<h2>Maʼlumotlar</h2>
<p>Qanday maʼlumot yigʻilishi va saqlanishi <a href="/privacy/" style="color: var(--brand)">Maxfiylik siyosati</a>da yozilgan.</p>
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


def _page(title: str, body: str) -> HttpResponse:
    operator = escape(settings.OPERATOR_NAME) or "Birga jamoasi"
    if settings.SUPPORT_CONTACT:
        contact = f"Savol va murojaatlar uchun: {escape(settings.SUPPORT_CONTACT)} yoki ilovadagi «Yordam va fikr» boʻlimi."
    else:
        contact = "Savol va murojaatlar uchun ilovadagi «Yordam va fikr» boʻlimidan yozing."
    body = body.replace("__OPERATOR__", operator).replace("__CONTACT__", contact)
    html = FRAME.replace("__BODY__", body).replace("__TITLE__", title).replace("__UPDATED__", UPDATED)
    return HttpResponse(html, content_type="text/html; charset=utf-8")


@require_GET
def privacy(request):
    return _page("Maxfiylik siyosati", PRIVACY)


@require_GET
def terms(request):
    return _page("Foydalanish shartlari", TERMS)
