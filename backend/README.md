# Oilaviy ilova: backend (0.10.1)

Ota-ona ilovasi va bola telefonidagi ilova uchun server. Django 5.2, Django REST Framework, PostgreSQL, Redis.

## Hozir nima bor

| Qism | Holat |
|---|---|
| Ma'lumotlar modeli: oila, a'zo, bola, qurilma, ulash kodi, vazifa, bajarilish, sovg'a, ball, qoida, kunlik foydalanish, joylashuv, tarif, obuna | Jadvallar va admin tayyor |
| Kirish: telefon raqam va SMS kod; har kirish alohida sessiya, chiqish | API tayyor (SMS hozircha server jurnaliga yoziladi) |
| Oila, a'zolar va rollar, bola profili | API tayyor |
| Bola telefonini ulash: 6 raqamli kod, keyin ota-ona tasdig'i | API tayyor |
| QR bilan ulash: kod havola ko'rinishida (`/p/<kod>`), bola telefonining kamerasi ochadi | Tayyor (0.5.4) |
| Bepul va Premium: tarif chegaralari, obunalar, admin'dan boshqarish | Tayyor (to'lov keyin) |
| Bola telefoni uchun "men kimman" va "tirikman" so'rovlari | API tayyor |
| Vazifalar: 20 ta tayyor shablon (uch tilda), takrorlanish, rasm bilan topshirish, tasdiqlash yoki qaytarish | API tayyor (0.3) |
| Ball va sovg'alar: balans, tarix, sovg'aga yetish, sovg'ani berish, qo'lda ball qo'shish | API tayyor (0.3) |
| Ekran vaqti qoidalari: kunlik limit, vazifa evaziga bonus daqiqa, "hozir qulfla", bloklangan va doim ruxsat ilovalar | API tayyor (0.3) |
| Bola telefonidagi ilovalar ro'yxati va kunlik foydalanish vaqti | API tayyor (0.3) |
| Push (Firebase): ota-onaga o'z tilida xabar, bola telefoniga "yangila" signali | Tayyor (0.4). Firebase kaliti qo'yilguncha xabarlar server jurnaliga yoziladi |
| Joylashuv: oxirgi joy (Bepul), kunlik yo'l (Premium, 30 kun), "hozir yangila" | API tayyor (0.4) |
| SOS tugmasi, "telefon jim qoldi" (30 daqiqa), himoya o'chirilganda ogohlantirish, ogohlantirishlar lentasi | API tayyor (0.4) |
| Ikkinchi ota-ona va buvi-boboni kod bilan taklif qilish, rollar, a'zoni chiqarish, oila sozlamalari | API tayyor (0.4) |
| Ota-onaning o'z vazifalari (10 ta shablon) va oilaning haftalik maqsadi | API tayyor (0.4) |
| Hisobni o'chirish (Google Play talabi) | API tayyor (0.4) |
| Eski yozuvlarni tozalash (har soat), vazifa rasmlari 7 kunda o'chadi; bog'cha xabarlari, davomat, menyu va e'lonlar 90 kunda; guruhdan chiqqan bola va yopilgan guruh 30 kundan keyin (0.10) | Tayyor |
| Telegram bot: ota-ona hisobini ulash, har yakshanba 20:00 da haftalik hisobot | Tayyor (0.5). Bot tokeni qo'yilgach ishlaydi |
| Eskiz SMS | Tayyor (0.5). Eskiz hisobi va tasdiqlangan shablon kerak |
| Server xatolari va yangi murojaatlar jamoa Telegram guruhiga | Tayyor (0.5) |
| Murojaatlar (ota-ona va bola ilovasidan), admin'da ko'rish | API tayyor (0.5) |
| Pilot ko'rsatkichlari: `manage.py pilot_metrics` | Tayyor (0.5) |
| Sog'lom hayot (`health`): har kunlik qadam (bola va kattalar), yugurish va mashqlar, oila reytingi, bola va katta uchun maqsad; "Ertalabki mashq" vazifasi (`Task.exercise`): bola telefoni sanab, maqsadga yetganda o'zi topshiradi, ota-ona odatdagidek tasdiqlaydi | API tayyor (0.7) |
| Profil sozlamalari: harf-belgi rangi (`avatar`), qaysi bildirishnoma kelishi (`notifications`), tinch vaqt 22:00–07:00 (faqat SOS). SOS'ni o'chirib bo'lmaydi | API tayyor (0.8) |
| Maxfiylik siyosati `/privacy/` va foydalanish shartlari `/terms/` (Google Play ham so'raydi) | Tayyor (0.8). Matn dastlabki; xizmat egasi va aloqa `.env` da (`OPERATOR_NAME`, `SUPPORT_CONTACT`) |
| Yurish va yugurish (0.9): yugurish yo'li (GPS nuqtalari), kaloriya (vazn bo'yicha), yurilgan masofa (qadam va bo'y bo'yicha), kunlar tarixi (hafta, oy, yil) va bitta kun yo'llari bilan; bola va kattaning vazni va bo'yi | API tayyor (0.9) |
| Bog'cha va maktab (`kinder`, 0.10): guruh va 6 belgili kod, ota-ona so'rovi va tarbiyachi tasdig'i, ikkinchi tarbiyachi; ota-ona xabarlari (ovqat, dori, kim olib ketadi, kelmaydi; bugun, bir necha kun yoki doim), doimiy eslatma (allergiya); tarbiyachi: bugungi kun, "Ko'rdim", "Berdim", javob va kun yakuni (ovqat, uyqu, kayfiyat), davomat (keldi, ketdi, kim olib ketdi), menyu va oshpaz ro'yxati, e'lon; ilovasi yo'q o'qituvchiga SMS va `/t/<token>/` sahifasi; 15 daqiqada ko'rilmasa SMS | API tayyor (0.10) |
| Uch til (0.10): push, Telegram, bog'cha SMS'lari, `/privacy/` va `/terms/` o'zbek, rus va ingliz tilida; til `me/` dagi `language` da, ilova o'zi yuboradi | Tayyor |
| Payme/Click, rasmlar uchun Cloudflare R2 | Keyin (qaror bo'yicha) |

## Bepul va Premium

Tarif oilaga beriladi: bitta oiladagi hamma kattalar va bolalar bir tarifda.

| | Bepul | Oila Premium |
|---|---|---|
| Narx | 0 | 19 000 so'm/oy, 149 000 so'm/yil |
| Bolalar | 1 | cheklovsiz |
| Kattalar | 2 | cheklovsiz |
| Har bolaga telefon | 1 | 3 |
| Joylashuv tarixi | faqat hozirgi joy | 30 kun |
| Har ilovaga alohida limit, YouTube ro'yxati, geozona, AI tekshiruv, hamma darslar | yo'q | bor |

Bu qiymatlar admin'da **Plans** bo'limida o'zgartiriladi va bir necha soniyada kuchga kiradi. "Cheklovsiz" bo'lsa ham xavfsizlik chegarasi bor: 10 bola, 10 katta, 5 telefon.

**Oilaga Premium berish:** admin'da **Families** bo'limini oching, oilani nomi yoki a'zosining telefon raqami bilan qidiring, belgilang va amal tanlang:

- Give Premium for 30 days
- Give Premium for 1 year
- Give Premium with no end date
- Back to Free now

Ikki marta Premium berilsa, kunlar qo'shiladi. Har o'zgarish **Subscriptions** bo'limida tarix bo'lib qoladi: kim, qachon, qancha muddatga bergani.

Muddat tugasa, oila o'zi Bepul tarifga qaytadi, buning uchun hech narsa qilish shart emas.

Payme va Click ulanganda ular ham xuddi shunday obuna yozadi (`source = payme/click`, `external_id` = to'lov raqami). Hozir buning uchun joy tayyor, to'lovning o'zi hali yo'q.

**Bir kishi bitta oila yaratadi.** Tarif oilaga berilgani uchun ikkinchi oila ikkinchi bepul tarif bo'lib qolardi. Shuning uchun biror oilada ota-ona (`parent`) bo'lgan kishi yangi oila yarata olmaydi: server `409 family_exists` va o'sha oilaning `family` raqamini qaytaradi. Buvi, bobo va ikkinchi ota-ona oilaga taklif kodi bilan qo'shiladi. Faqat kuzatuvchi (`guardian`) bo'lgan kishi, masalan o'g'lining oilasidagi buvi, o'z oilasini yarata oladi. Bir kishi ko'pi bilan 5 ta oilada bo'la oladi.

Ilovada tarif chegarasiga yetilsa, server `403` va `{"code": "plan_limit", "limit": "children", "allowed": 1, "plan": "free"}` qaytaradi. Ilova shunda Premium taklifini ko'rsatadi.

## Kompyuterda ishga tushirish (Windows PowerShell)

```powershell
cd backend
py -m venv .venv
.venv\Scripts\activate
pip install -r requirements.txt
copy .env.example .env
```

`.env` faylida ikki qatorni o'zgartiring: `DEBUG=true` va `OTP_DEBUG_ECHO=true`. Kompyuterda PostgreSQL va Redis shart emas: `DATABASE_URL` bo'sh bo'lsa SQLite ishlaydi. Keyin:

```powershell
python manage.py migrate
python manage.py createsuperuser
python manage.py runserver
```

- API hujjati (har so'rovni shu yerda sinab ko'rish mumkin): http://127.0.0.1:8000/api/docs/
- Admin: http://127.0.0.1:8000/admin/
- Tekshiruv: http://127.0.0.1:8000/health/

## Testlar

```powershell
python manage.py test
```

316 ta test. Ular GitHub'da har push'da ikki marta yuradi: SQLite'da, hamda PostgreSQL va Redis bilan. Beshtasi bir vaqtda kelgan so'rovlarni sinaydi (`accounts/tests_races.py`); ularga haqiqiy qator qulfi kerak, shuning uchun faqat PostgreSQL'da yuradi, SQLite'da o'tkazib yuboriladi.

## API (hammasi `/api/v1/` ostida)

| So'rov | Kim chaqiradi | Nima qiladi |
|---|---|---|
| `POST auth/code/` | Ota-ona ilovasi | Telefon raqamga SMS kod yuboradi |
| `POST auth/verify/` | Ota-ona ilovasi | Kodni tokenga almashtiradi; birinchi kirishda hisob yaratadi |
| `POST auth/refresh/` | Ota-ona ilovasi | Yangi access token beradi; chiqilgan bo'lsa `401 session_ended`. Refresh token umrining ikkinchi yarmida bo'lsa (90 kunning 45 kunidan keyin), javobda yangi `refresh` ham keladi: ishlatilayotgan telefon kirishdan chiqib qolmaydi |
| `POST auth/logout/` | Ota-ona ilovasi | Shu telefondagi kirishni tugatadi |
| `GET, PATCH me/` | Ota-ona ilovasi | O'z profili: ism, qadam maqsadi, `avatar` (harf-belgi rangi, 0–4), `language` (`uz`, `ru`, `en`: push, Telegram va SMS shu tilda), `notifications` (`protection`, `silent`, `tasks`, `rewards`, `pairing`, `members`, `kinder` (0.10), `quiet_hours`; PATCH'da istalgan birini yuborish mumkin, qolganlari o'zgarmaydi). `is_staff` (faqat o'qiladi): jamoa a'zosi, ilova unga sinov rejimini ko'rsatadi |
| `GET families/{id}/overview/` | Ota-ona ilovasi | Bosh ekran bitta so'rovda: har bola bugun (vazifalar, ekran vaqti va bugungi limit, ball, telefon, qulf), tekshirish kutayotganlar, ko'rilmagan ogohlantirishlar, birinchi qadamlar uchun `has_tasks` va `has_rewards` |
| `GET, POST families/` | Ota-ona ilovasi | Oilalar ro'yxati (tarif, a'zolar va bolalar bilan); oila yaratish (bir kishi bitta oila yaratadi, ikkinchisiga `409 family_exists`) |
| `GET, POST families/{id}/children/` | Ota-ona ilovasi | Bolalar ro'yxati; bola qo'shish (tarif chegarasi bilan) |
| `GET, PATCH, DELETE children/{id}/` | Ota-ona ilovasi | Bola profili |
| `POST children/{id}/pairing-code/` | Ota-ona ilovasi | Ulash kodi beradi |
| `GET children/{id}/devices/` | Ota-ona ilovasi | Bolaning telefonlari, tasdiq kutayotganlari bilan |
| `POST devices/{id}/approve/` | Ota-ona ilovasi | Kutayotgan telefonni tasdiqlaydi |
| `DELETE devices/{id}/` | Ota-ona ilovasi | Telefonni uzadi yoki rad etadi |
| `GET plans/` | Ota-ona ilovasi | Tariflar, narxlar va imkoniyatlar (Premium taklifi ekrani uchun) |
| `GET task-templates/` | Ota-ona ilovasi | 20 ta tayyor vazifa (o'zbek, rus, ingliz). O'zbekcha nomlar ilovadagi matnlar kabi `ʻ` (U+02BB) va `ʼ` (U+02BC) bilan yoziladi (0.7.1) |
| `GET, POST families/{id}/tasks/` | Ota-ona ilovasi | Vazifalar ro'yxati (`?child=`, `?archived=true`); vazifa berish (shablondan yoki o'zi yozib) |
| `GET, PATCH, DELETE tasks/{id}/` | Ota-ona ilovasi | Vazifani ko'rish, o'zgartirish, arxivga olish (tarix saqlanadi) |
| `GET children/{id}/day/` | Ota-ona ilovasi | Bolaning bir kunlik vazifalari va nima topshirgani (`?date=`) |
| `GET families/{id}/submissions/` | Ota-ona ilovasi | Tekshirish kutayotgan topshiriqlar (`?status=`, `?child=`) |
| `POST submissions/{id}/approve/` | Ota-ona ilovasi | Tasdiqlash: ball va bonus daqiqa beriladi |
| `POST submissions/{id}/reject/` | Ota-ona ilovasi | Izoh bilan qaytarish; bola qayta topshira oladi |
| `GET submissions/{id}/photo/` | Ota-ona ilovasi | Topshiriq rasmi (7 kun saqlanadi) |
| `GET, POST children/{id}/rewards/` | Ota-ona ilovasi | Ball, sovg'alar va ularga qancha qolgani; sovg'a qo'shish |
| `PATCH, DELETE rewards/{id}/` | Ota-ona ilovasi | Sovg'ani o'zgartirish yoki o'chirish (berilmagan bo'lsa) |
| `POST rewards/{id}/give/` | Ota-ona ilovasi | Sovg'ani berish: ball sarflanadi |
| `GET, POST children/{id}/points/` | Ota-ona ilovasi | Ball tarixi (50 tadan); qo'lda ball qo'shish yoki ayirish |
| `GET, PATCH children/{id}/screen-rule/` | Ota-ona ilovasi | Kunlik limit, bonus, "hozir qulfla" |
| `GET, PUT children/{id}/app-rules/` | Ota-ona ilovasi | Bloklangan va doim ruxsat ilovalar (ro'yxat butunligicha almashtiriladi) |
| `GET children/{id}/apps/` | Ota-ona ilovasi | Bola telefonidagi ilovalar va har biriga qoida |
| `GET children/{id}/usage/` | Ota-ona ilovasi | Bir kunlik foydalanish vaqti, ilovalar bo'yicha |
| `PUT me/push-token/` | Ota-ona ilovasi | Firebase tokeni (kirgandan keyin va token yangilanganda) |
| `POST me/delete/` | Ota-ona ilovasi | Hisobni o'chirish (`{"confirm": true}`) |
| `PATCH families/{id}/` | Ota-ona ilovasi | Oila nomi va vaqt mintaqasi |
| `GET, POST families/{id}/invites/` | Ota-ona ilovasi | Taklif kodlari: ikkinchi ota-ona yoki buvi-bobo uchun |
| `DELETE invites/{id}/` | Ota-ona ilovasi | Taklifni bekor qilish |
| `POST invites/accept/` | Ota-ona ilovasi | Kod bilan oilaga qo'shilish (kattalar chegarasi tekshiriladi) |
| `PATCH, DELETE families/{id}/members/{user_id}/` | Ota-ona ilovasi | Rolni o'zgartirish; a'zoni chiqarish yoki o'zi chiqib ketish |
| `GET families/{id}/my-day/` | Ota-ona ilovasi | Ota-onaning o'z vazifalari (bir kun) |
| `POST, DELETE tasks/{id}/done/` | Ota-ona ilovasi | O'z vazifasini "bajardim" deb belgilash yoki bekor qilish |
| `GET families/{id}/week/` | Ota-ona ilovasi | Haftalik maqsad: har katta va har bola nechta vazifa bajargani |
| `GET children/{id}/location/` | Ota-ona ilovasi | Oxirgi joylashuv |
| `GET children/{id}/locations/` | Ota-ona ilovasi | Kunlik yo'l (Premium) |
| `POST children/{id}/locate/` | Ota-ona ilovasi | Jonli kuzatuv: bola telefoni 90 soniya davomida GPS bilan har 10 soniyada joy yuboradi (push bilan, push bo'lmasa `X-Locate` sarlavhasi bilan). Ilova bola sahifasi ochiq turganda buni har 35 soniyada so'raydi; boshqa paytda joy har 10 daqiqada keladi |
| `GET, POST families/{id}/zones/`, `PATCH, DELETE families/{id}/zones/{zid}/` | Ota-ona ilovasi | Xavfsiz zonalar: oilaning joylari (nom, markaz, radius 50–5000 m) va hozir kim o'sha yerda. Yaratish va o'zgartirish faqat ota-onaga. Bepul tarifda 2 ta, Premium'da 20 ta (`403 plan_limit`, `limit: zones`). Bola zonaga kirsa yoki chiqsa, kattalarga `zone_enter` / `zone_exit` ogohlantirishi va push boradi (chetda turgan bola uchun 60 m zaxira, 300 m dan yomon aniqlik hisobga olinmaydi, 20 daqiqadan eski joy push bermaydi) |
| `GET families/{id}/alerts/` | Ota-ona ilovasi | SOS, jim telefon, himoya ogohlantirishlari (`?unseen=true`) |
| `POST families/{id}/alerts/seen/` | Ota-ona ilovasi | Hammasini ko'rildi deb belgilash |
| `POST pair/` | Bola ilovasi | Kod bilan ulanadi, token oladi va tasdiq kutadi |
| `GET device/me/` | Bola ilovasi | Holati; tasdiqlangach bola va oila ma'lumoti |
| `POST device/heartbeat/` | Bola ilovasi | "Tirikman" signali, push tokeni |
| `GET device/tasks/` | Bola ilovasi | Bugungi vazifalar va har birining holati |
| `POST device/photos/` | Bola ilovasi | Vazifa rasmini yuklash (JPEG, PNG, WebP; 1,5 MB gacha) |
| `POST device/tasks/{id}/submit/` | Bola ilovasi | Vazifani topshirish; qayta yuborish xavfsiz |
| `GET device/rewards/` | Bola ilovasi | Ball va "sovg'aga qancha qoldi" |
| `GET device/rules/` | Bola ilovasi | Bugungi qoidalar (internetsiz ishlash uchun nusxa); o'zgarmagan bo'lsa `304` |
| `PUT device/apps/` | Bola ilovasi | Telefondagi ilovalar ro'yxati |
| `PUT device/usage/` | Bola ilovasi | Kunlik foydalanish vaqti (7 kun orqagacha) |
| `POST device/locations/` | Bola ilovasi | Joylashuvlar (bir yuborishda 100 tagacha). Qayta yuborish xavfsiz: bir telefonning bir vaqtdagi nuqtasi bir marta saqlanadi |
| `POST device/sos/` | Bola ilovasi | SOS tugmasi: hamma kattalarga shoshilinch xabar |
| `POST device/pickup/` | Bola ilovasi | "Meni olib keting": hamma kattalarga joylashuv bilan push (tinch vaqtda ham); bir daqiqa ichida qayta bosilsa, bitta xabar |
| `GET device/zones/` | Bola ilovasi | Oilaning zonalari (markaz, `radius_m`, `exit_m`): telefon ularni Android'ga (Google geofencing) beradi, chegaradan o'tganda joyini darhol yuboradi. Zona o'zgarsa, bola telefonlariga `sync` (`zones`) push boradi |
| `PUT device/steps/` | Bola ilovasi | Bugungi (yoki 7 kun ichidagi) qadamlar jami. Faqat oshadi |
| `POST device/workouts/` | Bola ilovasi | Yurish (`walk`, 0.9.1), yugurish (`run`) yoki mashq (13 tur, `tasks.models.Exercise`) (`client_id` bilan, qayta yuborish xavfsiz). `task` bilan: maqsadga yetgan mashq vazifani topshiradi; `task_problem` nima uchun topshirilmaganini aytadi. Yurish va yugurishda `route`: `[[kenglik, uzunlik, boshidan soniya], ...]`, 6000 nuqtagacha (0.9). Javobda `kcal` |
| `GET device/health/days/` | Bola ilovasi | Kunlar tarixi: `?days=` 1–366 (standart 30), eskisi birinchi; har kun qadam, `walk_m`, `walk_gps_m` (0.9.1), `run_m`, `kcal`, yurish, yugurish va mashqlar soni; `weight_kg`, `height_cm`, `body_known` |
| `GET device/health/day/` | Bola ilovasi | Bitta kun (`?date=`, standart bugun): jamlar va hamma mashq va yugurish, yugurish `route` bilan |
| `GET device/health/` | Bola ilovasi | Bolaning o'z haftasi (`me`) va oila reytingi (`people`) |
| `PUT me/steps/`, `POST me/workouts/` | Ota-ona ilovasi | Kattaning o'z qadamlari, yugurishi (`route` bilan) va mashqlari |
| `GET me/health/days/`, `GET me/health/day/` | Ota-ona ilovasi | Kattaning o'z kunlar tarixi va bitta kuni (bola telefonidagidek) |
| `GET children/{id}/health/days/`, `GET children/{id}/health/day/` | Ota-ona ilovasi | Bolaning kunlar tarixi va bitta kuni, yugurish yo'llari bilan: oilaning hamma kattalari (buvi-bobo ham) |
| `GET families/{id}/health/` | Ota-ona ilovasi | Butun oila: har bola va katta bugun va hafta bo'yicha qadam, yurish, yugurish, kaloriya (`kcal_today`, `kcal_week`), bugungi mashqlar; ko'p qadam birinchi. Maqsadlar: `PATCH children/{id}/` (`steps_goal`, `run_goal_m`), `PATCH me/` (`steps_goal`). Vazn va bo'y: `PATCH children/{id}/` va `PATCH me/` (`weight_kg`, `height_cm`; `null` = yoshga ko'ra o'rtacha) |
| `POST device/alerts/` | Bola ilovasi | Himoya kuchsizlandi: ruxsat olib tashlandi yoki ilovani o'chirishga urinish |
| `GET, POST, PATCH, DELETE me/telegram/` | Ota-ona ilovasi | Telegram holati; ulash havolasi; haftalik hisobotni yoqish/o'chirish; uzish |
| `POST support/` | Ota-ona ilovasi | Jamoaga murojaat: savol, muammo yoki g'oya |
| `POST device/support/` | Bola ilovasi | Bola telefonidan murojaat |

**Bog'cha va maktab (0.10, `kinder`).** Tarbiyachi oddiy hisob bilan kiradi (ilovada "Tarbiyachi yoki o'qituvchiniki"), guruh ochadi va ota-onalarga 6 belgili kodni beradi. Ota-ona bolani guruhga qo'shadi, tarbiyachi tasdiqlaydi. Tarbiyachi faqat ota-ona yozgan xabarlarni, doimiy eslatmalarni, bola va ota-onaning ismini va ota-onaning raqamini ko'radi; joylashuv, ekran vaqti va boshqa narsa unga ochilmaydi (test tekshiradi).

| So'rov | Kim | Nima qiladi |
|---|---|---|
| `GET children/{id}/kinder/` | Ota-ona | Bolaning guruhlari va SMS o'qituvchilari: holat, bugungi xabarlar, doimiy eslatmalar, menyu, e'lonlar, yangi javoblar soni |
| `POST children/{id}/kinder/join/` | Ota-ona | Guruh kodi bilan so'rov (`pending`); tarbiyachiga push |
| `POST children/{id}/kinder/contact/` | Ota-ona | Ilovasi yo'q o'qituvchi: ism va raqam; xabarlar unga SMS bo'lib boradi |
| `DELETE kinder/enrollments/{id}/` | Ota-ona | Guruhdan chiqish yoki o'qituvchini olib tashlash (30 kundan keyin hammasi o'chadi) |
| `POST kinder/enrollments/{id}/notes/` | Ota-ona | Xabar: `kind` (`food`, `medicine`, `pickup`, `absent`, `other`), `span` (`today`, `days` + `until`, `always` = doimiy eslatma), `items` (menyudan), `medicine`, `dose`, `at_time`, `person`, `sms_wanted` |
| `GET kinder/enrollments/{id}/thread/`, `POST .../replies/` | Ikkalasi | Oxirgi 7 kunlik yozishma; javob (tarbiyachi: `kind` `text`, `meal`, `sleep`, `mood`) |
| `POST kinder/enrollments/{id}/standing/`, `PATCH, DELETE .../standing/{sid}/` | Ota-ona | Doimiy eslatmalar (allergiya va boshqalar): qo'shish, o'zgartirish, olib tashlash |
| `GET, POST kinder/groups/`, `POST kinder/groups/join/` | Tarbiyachi | O'z guruhlari, yangi guruh; ikkinchi tarbiyachi alohida 8 belgili tarbiyachilar kodi (`staff_code`) bilan qo'shiladi. Ota-onalarning 6 belgili kodi bu yerda ishlamaydi: tarbiyachi guruhdagi hamma bolani va ota-onalarning raqamini ko'radi |
| `PATCH, DELETE kinder/groups/{gid}/`, `POST .../code/` | Tarbiyachi | Nomini o'zgartirish, yopish, yangi kod (ota-onalar kodi; `{"staff": true}` bilan tarbiyachilar kodi) |
| `GET kinder/groups/{gid}/children/` | Tarbiyachi | Bolalar va ota-onalari, kutayotgan so'rovlar |
| `GET kinder/groups/{gid}/today/` | Tarbiyachi | Bugun: davomat soni, e'tibor kerak xabarlar (dori vaqti bilan), doimiy eslatmalar, menyu |
| `POST kinder/groups/{gid}/attendance/` | Tarbiyachi | `present`, `absent`, `left` (+ `picked_by`); ota-onaga push |
| `GET kinder/groups/{gid}/inbox/` | Tarbiyachi | Har bola bo'yicha oxirgi xabar va o'qilmaganlar |
| `PUT kinder/groups/{gid}/menu/`, `GET, POST .../announcements/` | Tarbiyachi | Kunlik menyu; e'lonlar va hamma ota-onaga yangi e'lon |
| `POST kinder/enrollments/{id}/approve/`, `.../decline/` | Tarbiyachi | So'rovni tasdiqlash yoki rad etish |
| `POST kinder/notes/{id}/seen/`, `.../done/` | Tarbiyachi | "Ko'rdim" (ota-ona ko'radi), "Berdim" (dori; ota-onaga push) |

Ilovasi yo'q o'qituvchi SMS'dagi havola bilan `/t/<token>/` sahifasini ochadi (kirishsiz, faqat o'sha bola): xabarlarni ko'radi, "Ko'rdim" bosadi va javob yozadi. SMS va sahifa ota-onaning tilida. `sms_wanted` bilan yuborilgan xabarni tarbiyachi 15 daqiqada ko'rmasa, `kinder_remind` (har 5 daqiqada `family-watch` bilan) unga bir marta SMS yuboradi. SMS faqat Eskiz ulangan bo'lsa ketadi (`accounts.services.sms_allowed`).

To'liq shartnoma `openapi.yaml` faylida. Ilovalar shu fayl bo'yicha yoziladi.

**Maxfiylik siyosati va shartlar** (ochiq sahifalar, `/api/v1/` ostida emas): `GET /privacy/` va `GET /terms/`, uch tilda (0.10): `?lang=uz|ru|en`, bo'lmasa brauzer tili, bo'lmasa o'zbekcha. Saqlash muddatlari sozlamalardan olinadi, shuning uchun sahifa va tozalash bir xil gapiradi. Ilovaning Profil bo'limi ularni brauzerda o'z tilida ochadi; Google Play'ga ham `/privacy/` manzili beriladi. Matn `common/pages.py` da: server yoki ilova nima yig'ishi o'zgarsa, uchala tildagi matn va `UPDATED` sanasi ham o'zgaradi. Xizmat egasi va aloqa `.env` da: `OPERATOR_NAME` (masalan, ro'yxatdan o'tgan nom), `SUPPORT_CONTACT` (e-pochta yoki Telegram). Bo'sh bo'lsa "Birga jamoasi" va ilovadagi "Yordam va fikr" yoziladi. Play'ga yuklashdan oldin ikkalasini to'ldiring va matnni yurist bilan ko'rib chiqing.

**QR bilan ulash** (bu ikki manzil `/api/v1/` ostida emas):

| Manzil | Nima qiladi |
|---|---|
| `GET /p/<6 raqam>` | Ota-ona ilovasidagi QR kod shu havolani saqlaydi. Bola telefonining kamerasi uni ochadi: kod katta raqamlar bilan va "Birga ilovasida ochish" tugmasi. Sahifa kodni bazadan qidirmaydi, shuning uchun qaysi kod borligini hech kimga aytmaydi |
| `GET /.well-known/assetlinks.json` | Android uchun dalil: `/p/...` havolalari Birga ilovasiga tegishli. `ANDROID_APP_CERT_SHA256` bo'sh bo'lsa `404` |

Havola kodning o'zidan ortiq hech narsa bermaydi: bola ilovasi kodni maydonga yozib qo'yadi, "Ulash" bosilgach `POST pair/` ketadi va ota-ona tasdig'i baribir kerak.

**Telefonni ulash tartibi:**

1. Ota-ona kod oladi.
2. Bola telefoni kodni yuboradi va `pending` holatga o'tadi. Bu holatda u bola ismini ham, oila nomini ham ko'rmaydi.
3. Ota-ona ilovasida "Redmi 12 ulanmoqchi" chiqadi, ota-ona tasdiqlaydi.
4. Shundan keyin telefon ishlay boshlaydi.

Shu tasdiq tufayli tasodifan topilgan kod bilan begona oilaga kirib bo'lmaydi. Tasdiqlanmagan telefon 15 daqiqadan keyin qaytadan ulanishi kerak.

**Vazifa, ball va bonus daqiqa:**

1. Ota-ona vazifa beradi: shablondan bitta bosish bilan yoki o'zi yozib. Takrorlanish: bir marta, har kuni, dushanba-juma, haftada bir.
2. Bola telefoni rasmni avval `device/photos/` ga yuklaydi, keyin vazifani `photo_key` bilan topshiradi. Bugungi yoki kechagi vazifani topshirish mumkin: yarim tunda internet bo'lmagan bo'lsa ham yo'qolmaydi.
3. Ota-ona tasdiqlasa:
   - bola vazifa ballini oladi;
   - o'sha kunning limitiga bonus daqiqa qo'shiladi, lekin kunlik bonus chegarasidan oshmaydi (standart 60 daqiqa);
   - ball yetgan sovg'alar "reached" bo'ladi.
4. Qaytarsa, bola izohni ko'radi va qayta topshiradi.
5. Sovg'a berilganda ball sarflanadi. Balans hech qachon noldan pastga tushmaydi, har o'zgarish tarixda qoladi.

"Bir marta" vazifasi bajarilmaguncha har kuni ro'yxatda turadi, shuning uchun o'tkazib yuborilgan kun uni yo'qotmaydi. Vazifa o'chirilmaydi, arxivga olinadi: berilgan ballar tarixi saqlanadi.

Bola telefoni `device/rules/` ni ishga tushganda va har bir necha daqiqada so'raydi, olgan nusxani saqlaydi va internetsiz ham shu bo'yicha bloklaydi. Javobda `ETag` bor: telefon uni qaytarib yuborsa va hech narsa o'zgarmagan bo'lsa, server bo'sh `304` qaytaradi. Push (FCM) ulangach, o'zgarish bo'lganda telefon darhol so'raydi.

**Push xabarlar:**
- Ota-ona ilovasi kirgandan keyin Firebase tokenini `PUT me/push-token/` ga yuboradi. Matn ota-onaning tilida keladi (o'zbek, rus, ingliz).
- Ota-ona quyidagi hollarda xabar oladi: yangi telefon ulanmoqchi, vazifa topshirildi, sovg'aga yetildi, SOS, telefon jim qoldi yoki qaytdi, himoya o'chirildi, oilaga yangi a'zo qo'shildi; bog'cha (0.10): tarbiyachi javobi, dori berildi, bola keldi yoki olib ketildi, so'rov tasdiqlandi, e'lon.
- Tarbiyachi: qo'shilish so'rovi, ota-onaning xabari va javobi. Bular o'chirilmaydi (tarbiyachining ishi).
- Har katta o'zi uchun tanlaydi (`me/` dagi `notifications`, ilovada Profil, Bildirishnomalar). O'chirilgan tur faqat push'ni to'xtatadi: hodisa ogohlantirishlar ro'yxatida va bosh ekranda qoladi. "Tinch vaqt" yoqilsa, oila vaqti bilan 22:00 dan 07:00 gacha faqat SOS keladi. SOS'ni o'chirib bo'lmaydi. Yangi turdagi xabar qo'shilsa, `push/services.py` dagi `SWITCHES` ga ham yoziladi (test buni tekshiradi).
- Bola telefoni ko'rinmas `sync` signalini oladi (`what` = tasks, rules, rewards): tegishli ro'yxatni qayta so'raydi. `locate_now` kelsa, joylashuvni darhol yuboradi; `unpaired` kelsa, qayta ulanish ekranini ochadi.

**Jim telefon:** bola telefoni "tirikman" signalini yuborib turadi (har 5–15 daqiqada). Server har 5 daqiqada tekshiradi: 30 daqiqadan beri signal bo'lmasa, oiladagi hamma kattalar bir marta xabar oladi, telefon qaytganda yana bir marta. Telefon o'chirilayotganda `event: "shutdown"` yuboradi, shunda o'chiq telefon uchun ogohlantirish chiqmaydi.

**Ikki xil token bor:**

- **Ota-ona:** `Authorization: Bearer <access>`. Access 30 daqiqa yashaydi, refresh 90 kun. Har kirish alohida sessiya: bittasidan chiqilsa, boshqalari ishlayveradi. Admin "Sign out of every phone" amali bilan hammasini tugatadi.
- **Bola telefoni:** `Authorization: Device <token>`. Ulanganda bir marta beriladi, serverda faqat xeshi saqlanadi.

Xatolar doim bir xil ko'rinishda keladi: `{"code": "invalid_code", "detail": "..."}`. Ilova `code` bo'yicha o'z tilidagi matnni ko'rsatadi.

## Kaloriya va yurilgan masofa (0.9)

`health/calories.py`, taxminiy (fitnes ilovalardagidek):

| Nima | Qanday |
|---|---|
| Yurish | qadam (o'sha kungi yugurish qadamlarisiz) × qadam uzunligi (0,414 × bo'y), yoki kunning GPS bilan yurishlari (0.9.1, `kind: walk`) ko'proq bo'lsa o'shalar; ikkalasi hech qachon qo'shilmaydi (GPS yurishning qadamlari kunlik qadamda bor); kaloriya ≈ 0,5 × kg × km |
| Yugurish | GPS masofasi; kaloriya ≈ 1 × kg × km |
| Mashqlar | MET × kg × soat (adjimaniya, planka, hamla, qorin pressi 3,8; o'tirib-turish 5; sakrash, tortilish, tizzani baland ko'tarish 8; arqon 8,8; ko'prikcha, engashish, devor yonida o'tirish 2,8; bir oyoqda turish 2,3); vaqti yo'q bo'lsa bir marta 3 soniya. Planka, devor yonida o'tirish va bir oyoqda turish soniyada sanaladi (`tasks.models.TIMED`) |
| Vazn va bo'y | Oila kiritgani; bo'sh bo'lsa bolaning yoshiga ko'ra o'rtacha (JSST jadvali bo'yicha), katta uchun 70 kg va 170 sm. Javobda `body_known: false` bo'ladi va ilova kiritishni so'raydi |

Mashq va yugurish kaloriyasi saqlanayotganda o'sha kungi vazn bilan hisoblanib yoziladi (`Workout.kcal`); yurish har so'rovda qadamdan hisoblanadi. 0.9 dan oldingi mashqlar migratsiyada (`health.0002`) to'ldiriladi.

Yo'l faqat yurish va yugurishda yoziladi (telefon har GPS nuqtasini saqlaydi, uzun yugurish 5000 nuqtagacha siyraklanadi). Yo'l bolaning o'zi va oilaning kattalariga ko'rinadi, boshqa hech kimga emas. Kun davomidagi joylashuv (Premium) bundan alohida.

## Millionlab foydalanuvchi uchun nimalar qilingan

| Joy | Qaror |
|---|---|
| Baza | PostgreSQL. Har jadval kaliti vaqt bo'yicha tartiblangan UUID (v7): yangi yozuvlar indeks oxiriga tushadi, indeks ixcham qoladi |
| Kesh va cheklovlar | Redis: so'rovlar soni cheklovi va oila tarifi barcha ishchilar va serverlar uchun umumiy |
| Bola telefoni signali | Bazaga faqat nimadir o'zgarganda yoki 2 daqiqada bir marta yoziladi |
| Ekran vaqti | Bir telefonga bir kunda bitta qator (ilovalar JSON ichida), har ilova va soatga emas: taxminan 100 baravar kam qator |
| Yugurish yo'li | Yugurish qatorida bitta JSON (nuqta alohida qator emas). Ro'yxatlar va oila jadvali uni o'qimaydi (`defer`), faqat bitta kun ekrani o'qiydi |
| Ilovalar ro'yxati | Telefon qatorida bitta JSON, har ilovaga alohida qator emas |
| Ball balansi | Bolaning qatorida saqlanadi, har safar yillik yozuvlarni qo'shib chiqilmaydi. Har o'zgarish bola qatori qulflangan holda tarix yozuvi bilan birga yoziladi: bir vaqtda ikki tasdiq ham ballni yo'qotmaydi |
| Bola telefoni qoidalari | `ETag` bilan: o'zgarmagan bo'lsa `304`, tana bo'sh. Million telefon har necha daqiqada so'rasa ham trafik kam |
| Vazifa rasmlari | 7 kunda o'chadi. Tozalash faqat rasmi bor qatorlarni ko'radigan qisman indeks bilan ishlaydi. Rasm hech qachon ochiq manzilda turmaydi: ota-ona uni oila tekshiruvidan o'tgan so'rov bilan oladi |
| Tarif tekshiruvi | Keshdan o'qiladi (bazaga so'rov yo'q); obuna o'zgarsa o'sha oila keshi, tarif o'zgarsa hammasi yangilanadi |
| Eski yozuvlar | Har soat: SMS kodlar (1 kun), joylashuv (30 kun), foydalanish (180 kun), eski sessiyalar. Bo'lib-bo'lib o'chiriladi, jadval qulflanib qolmaydi |
| SMS kod | Bir raqamga kod so'rovlari navbat bilan bajariladi va kod tekshiruvi qator qulflangan holda o'tadi: bir vaqtda kelgan so'rovlar ortiqcha SMS yubormaydi va 5 ta urinishdan ko'p taxmin qila olmaydi. Bir raqamga soatiga 5 ta, sutkasiga 10 ta kod (`OTP_MAX_PER_DAY`). Kod faqat +998 raqamlarga yuboriladi (`SMS_COUNTRY_CODES`), hamma SMS birga kuniga 2000 tadan oshmaydi (`SMS_DAILY_LIMIT`) |
| Rasm yuklash | Har bolaga sutkasiga 60 ta (`THROTTLE_PHOTO`), IP bo'yicha emas, bola bo'yicha sanaladi: buzuq yoki yomon niyatli telefon diskni to'ldira olmaydi |
| CGNAT | Mobil operatorlarda ko'p mijoz bitta IP ortida, shuning uchun IP bo'yicha cheklov keng; asosiy himoya telefon raqami (SMS) va ota-ona tasdig'i (ulash) bo'yicha |
| Admin | Katta jadvallarda to'liq sanoq o'chirilgan, sahifalar millionlab qatorda ham tez ochiladi |

## Serverga qo'yish (Ubuntu 24.04, Caddy bor umumiy server)

Server boshqa saytlar bilan umumiy, ular Caddy orqali ishlaydi. API ularga tegmaydi, uning hammasi o'ziniki:
- port: 8020
- xizmatlar: `family-api`, `family-cleanup` (har soat), `family-watch` (har 5 daqiqa) va `family-weekly` (yakshanba 20:00)
- baza: `famillyapp` (PostgreSQL)
- Redis bazasi: 7
- papka: `/var/lib/famillyapp`
- Caddy fayli: `/etc/caddy/famillyapp.caddy`

Asosiy Caddyfile'ga faqat bitta `import` qatori qo'shiladi. Undan oldin zaxira nusxa olinadi va yangi sozlama tekshiriladi.

Birinchi marta, serverda root sifatida:

```bash
git clone https://github.com/Nizomiddin0628/famillyapp.git /opt/famillyapp
bash /opt/famillyapp/backend/deploy/server-install.sh famillyapp.<ip-chiziqcha-bilan>.sslip.io
cd /opt/famillyapp/backend && runuser -u www-data -- .venv/bin/python manage.py createsuperuser
```

Skript PostgreSQL bazasi va foydalanuvchisini o'zi yaratadi, parolni `.env` ga yozadi, Redis'ni ulaydi va soatlik tozalashni yoqadi. Har yangilanishda:

```bash
bash /opt/famillyapp/backend/deploy/server-update.sh
```

Bu skript kodni GitHub'dan oladi va o'rnatish skriptini qayta yurgizadi. U faqat o'zgarganini qo'llaydi: bor sozlamalar, ma'lumot va parollar saqlanadi, Caddy esa faqat o'z fayli o'zgarganda qayta yuklanadi.

`sslip.io` manzili domen sotib olmasdan HTTPS beradi, Caddy sertifikatni o'zi oladi. Domen olingach:
1. `.env` dagi `ALLOWED_HOSTS` va `CSRF_TRUSTED_ORIGINS` ni yangilang.
2. Skriptni yangi domen bilan qayta ishga tushiring.
3. `HSTS_SECONDS=31536000` qo'ying.

Foydali buyruqlar:

| Buyruq | Nima uchun |
|---|---|
| `systemctl status family-api` | Xizmat ishlayaptimi |
| `journalctl -u family-api -n 50` | Oxirgi 50 qator jurnal (SMS kodlar ham shu yerda) |
| `journalctl -u family-cleanup -n 20` | Oxirgi tozalash nima o'chirgani. Biror qadam xato bersa, qolganlari baribir bajariladi, o'sha qadam `FAILED` deb yoziladi va xato jamoa guruhiga keladi |
| `journalctl -u family-watch -n 20` | Jim telefonlar tekshiruvi |
| `journalctl -u family-weekly -n 20` | Haftalik hisobotlar yuborilgani |
| `cd /opt/famillyapp/backend && runuser -u www-data -- .venv/bin/python manage.py pilot_metrics --days 7` | Pilot ko'rsatkichlari: faol oilalar va tirik telefonlar ulushi |
| `curl http://127.0.0.1:8020/health/` | Server ichidan tekshirish |

## Ma'lum cheklovlar

- Eskiz ulanmaguncha SMS kod server jurnaliga yoziladi (`journalctl -u family-api`).
- Chiqilgandan keyin ham allaqachon berilgan access token o'z muddatigacha (30 daqiqagacha) ishlaydi. Refresh token esa darhol to'xtaydi.
- Bitta kichik server (1 GB xotira) sinov va pilot uchun yetadi. Millionlab foydalanuvchida API bir nechta serverda yuradi, PostgreSQL alohida serverga o'tadi va joylashuv hamda foydalanish jadvallari oylarga bo'linadi (partitioning). Kod bunga tayyor: holat serverda emas, baza va Redis'da saqlanadi.
- `check --deploy` HSTS haqida ogohlantiradi: u yakuniy domen bilan yoqiladi.
- Vazifa rasmlari hozircha serverning o'z diskida (`/var/lib/famillyapp/media`) saqlanadi. Cloudflare R2 ulanganda faqat sozlama o'zgaradi: kod Django storage API orqali ishlaydi.
- Firebase kaliti qo'yilmaguncha push xabarlar faqat server jurnaliga yoziladi (`journalctl -u family-api`). Ulash tartibi pastda.

## Firebase push'ni yoqish

Ilova 0.9 dan push'ni qabul qiladi (`android/birga/README.md`, "Push"). Server tomoni:

1. Firebase konsolida loyiha oching (masalan `birga`) va unga Android ilova qo'shing: paket `uz.famillyapp.app`. Ilova uchun `google-services.json` ni yuklab oling (u ilova yig'iladigan kompyuterga kerak, serverga emas).
2. **Project settings → Service accounts → Generate new private key**: serverga kerak bo'lgan kalit (`.json`) yuklab olinadi.
3. Kompyuterda (PowerShell): `scp "$HOME\Downloads\<fayl nomi>.json" famserver:/root/fcm-key.json`
4. Server: `ssh -t famserver "bash /opt/famillyapp/backend/deploy/set-firebase.sh /root/fcm-key.json"`

Skript kalitni tekshiradi (service account bo'lishi kerak), uni `/var/lib/famillyapp/fcm.json` ga qo'yadi (`root:www-data`, 640), `/root` dagi nusxani o'chiradi, `.env` da faqat `PUSH_BACKEND` va `FCM_CREDENTIALS_FILE` qatorlarini o'zgartiradi (qolganlari o'zgarmasligini tekshiradi) va `family-api` ni qayta ishga tushiradi. Kalit hech qayerda ko'rsatilmaydi. `--off` push'ni o'chiradi (xabarlar yana jurnalga yoziladi). `.env` ni qo'lda tahrirlamang.

Firebase "bu token endi yo'q" desa, server o'sha tokenni o'zi o'chiradi.

## QR havolasini to'g'ridan-to'g'ri ilovada ochish (App Links)

Sozlanmasa ham QR ishlaydi: kamera havolani brauzerda ochadi, sahifadagi tugma ilovani ochadi. Sozlansa, kamera havolani darhol ilovada ochadi.

1. Ilova yig'ilgan kompyuterda sertifikat izini oling: `android\birga` papkasida `.\gradlew.bat signingReport`, `Variant: debug` ostidagi `SHA-256:` qatori (`AB:CD:...`, 32 juft).
2. Serverdagi `.env` ga yozing: `ANDROID_APP_CERT_SHA256=AB:CD:...`. Bir nechta bo'lsa vergul bilan (masalan, ikkinchi kompyuterning izi, keyin Google Play'ning imzo izi: Play Console, App integrity).
3. `server-update.sh` ni ishga tushiring va brauzerda `https://<server>/.well-known/assetlinks.json` ochilishini tekshiring.
4. Ilovani telefonga qayta o'rnating: Android bu faylni ilova o'rnatilganda o'qiydi.

Paket nomi o'zgarsa (Google Play'ga birinchi yuklashdan oldin), `.env` ga `ANDROID_APP_PACKAGE` ni ham yozing (0.6.1 gacha `ANDROID_CHILD_PACKAGE` edi; eski nom endi o'qilmaydi). Domen o'zgarsa, ilovadagi manzil bilan birga `android/birga` ning `AndroidManifest.xml` idagi `android:host` ham o'zgaradi.

## Maxfiylik siyosatidagi egasi va aloqa

`/privacy/` sahifasi va Google Play xizmatni kim yuritishini va qanday bog'lanishni ko'rsatadi (`OPERATOR_NAME`, `SUPPORT_CONTACT`). Qo'yish: `ssh -t famserver "bash /opt/famillyapp/backend/deploy/set-contact.sh"` (ikkalasi ham hammaga ko'rinadi, sir emas).

Tariflar hozircha o'chiq: hamma oila Premium imkoniyatlari bilan, tarif cheklovisiz ishlaydi (faqat himoya chegaralari: 10 bola, 10 katta, bolaga 5 telefon). Tariflarni yoqish: `.env` ga `PLAN_LIMITS=true` va API qayta ishga tushiriladi.

Jamoaning o'z raqamlari tarif cheklovisiz (`UNLIMITED_PHONES`): shu raqam ota-ona bo'lgan oilada hamma imkoniyat ochiq, bolalar, kattalar va bolaga ulanadigan telefonlar soni 50 tagacha. Sinov oilasi ham shunday. Raqamlar faqat serverdagi `.env` da turadi (repozitoriy ochiq). Qo'shish: `ssh -t famserver "bash /opt/famillyapp/backend/deploy/set-unlimited.sh"`, ro'yxat: `--list`, olib tashlash: `--remove`.

## Telegram botni yoqish

1. Telegram'da **@BotFather** ga `/newbot` yozing, nom va `_bot` bilan tugaydigan username bering. U token beradi.
2. (Ixtiyoriy) Jamoa uchun guruh oching va botni unga qo'shing: server xatolari va yangi murojaatlar shu guruhga keladi. Guruh raqami `-100...` bilan boshlanadi (guruhga @RawDataBot ni qo'shib, u yozgan `chat id` ni oling, keyin uni chiqarib yuboring).
3. Server (0.9.1, `.env` qo'lda ochilmaydi; token ko'rinmasdan yoziladi va hech qayerda chiqmaydi):
   `ssh -t famserver "bash /opt/famillyapp/backend/deploy/set-telegram.sh"`
   Skript tokenni Telegram'da tekshiradi (bot nomini o'zi oladi), webhook sirini o'zi yasaydi, xizmatni qayta ishga tushiradi va `telegram_setup` ni bajaradi. O'chirish: `--off`.

Ota-ona ilovada "Telegramga ulash" tugmasini bosadi, bot ochiladi, **Start** bosiladi va hisob ulanadi. Hisobot har yakshanba 20:00 da (Toshkent) keladi: har bola bo'yicha vazifalar, ball, sovg'a, o'rtacha ekran vaqti, SOS; kattalarning o'z vazifalari. Botda `/stop` yozilsa, hisobot to'xtaydi. 0.9.1 dan bola SOS bossa, Telegram'ni ulagan har bir katta (hisobot yoqilgan-yoqilmaganidan qat'i nazar) darhol xabar oladi: bola ismi, xaritadagi joyi havolasi. Bu push'ga qo'shimcha ikkinchi yo'l.

## Sinov raqami: SMS'siz kirish

Eskiz ulanmaguncha kod telefonga kelmaydi, u server jurnalida turadi (`journalctl -u family-api | grep SMS`). Har safar ssh qilmaslik uchun o'z raqamlaringizga doimiy kod qo'yish mumkin. Google Play'ga yuklashda ham kerak: ilovani tekshiradigan xodimlarga shunday raqam va kod beriladi.

Server (PowerShell orqali ssh):

```powershell
ssh -t famserver "bash /opt/famillyapp/backend/deploy/set-test-code.sh"
```

Skript raqamni va 6 raqamli kodni so'raydi (kod yozilayotganda ko'rinmaydi, ikki marta so'raladi), `.env` da faqat `OTP_TEST_CODES` qatorini o'zgartiradi va `family-api` ni qayta ishga tushiradi. Boshqa qatorlar o'zgarsa, fayl almashtirilmaydi. `.env` ni qo'lda (nano bilan) tahrirlamang: 2026-12-02 da shu yo'l bilan fayl buzilgan.

| Buyruq oxiriga | Nima qiladi |
|---|---|
| hech narsa | Raqam qo'shadi yoki kodini almashtiradi |
| `--list` | Doimiy kodi bor raqamlar (kodlar ko'rsatilmaydi) |
| `--remove` | Raqamning doimiy kodini olib tashlaydi |
| `--demo` | Sinov oilasi (`families/demo.py`): uch raqamiga (+998 00 000 00 01 ota-ona, +998 00 000 00 02 buvi, +998 00 000 00 03 tarbiyachi, 0.10) bitta kod beradi va oilani yasaydi (bor bo'lsa, tegmaydi). Tarbiyachining «Quyoshcha» guruhi (kod `QUYOSH`) va unda Laylo bilan 17 bola |
| `--demo-reset` | Shu, va oila bugungi sanalar bilan qaytadan yasaladi |

Bu raqamga SMS yuborilmaydi va kunlik SMS chegarasiga kirmaydi. Bir raqamga cheklovlar (daqiqada 1, soatiga 5, sutkasiga 10 kod; har kodga 5 urinish) saqlanadi, shuning uchun doimiy kodni taxmin qilish oddiy SMS koddan oson emas. Kod faqat o'sha raqam uchun ishlaydi. Oson kod (123456) faqat serverda sinov ma'lumoti turgan paytda yaraydi: haqiqiy oilalar kelishidan oldin almashtiring.

## Sinov rejimi: jamoa a'zosi (`is_staff`)

Ilovada "Sinov rejimi" bor (`android/birga/README.md`): bitta telefonda ota-ona va bola bo'limlarini ko'rish. Kompyuterda yig'ilgan (debug) ilovada u doim yoqiq. Google Play'dan kelgan ilovada faqat admin panelda **Staff status** belgilangan hisobga ko'rinadi: `/admin/` → Users → raqam → Staff status. Bu belgi API'da hech qanday qo'shimcha huquq bermaydi va API orqali o'zgartirilmaydi.

## Eskiz SMS'ni yoqish

1. eskiz.uz da hisob oching, shartnoma tuzing va hisobni to'ldiring.
2. Kabinetda SMS shablonini tasdiqlating, masalan: `Birga ilovasi: tasdiqlash kodi 123456`.
3. Server (0.9.1, `.env` qo'lda ochilmaydi; parol ko'rinmasdan yoziladi va hech qayerda chiqmaydi):
   `ssh -t famserver "bash /opt/famillyapp/backend/deploy/set-sms.sh"`
   Skript e-pochta, parol, tasdiqlangan matn (kod o'rnida `{code}`) va jo'natuvchi nomini (standart `4546`) so'raydi, Eskiz hisobni qabul qilishini tekshiradi, keyin `.env` ning faqat shu qatorlarini o'zgartirib, xizmatni qayta ishga tushiradi. O'chirish (kodlar yana jurnalga): `--off`.
4. Sinov kodi yo'q raqam bilan ilovaga kiring: SMS kelishi kerak.

Eskiz SMS yubora olmasa, ilova `503 sms_failed` oladi va xato jamoa guruhiga ham keladi.

**SMS xarajatini himoya qilish** (`.env` da o'zgartiriladi):

| Sozlama | Standart | Nima qiladi |
|---|---|---|
| `SMS_COUNTRY_CODES` | `998` | Kod faqat shu davlat kodlaridagi raqamlarga yuboriladi; boshqasiga `400 country_not_supported`. Bir nechta bo'lsa vergul bilan: `998,7`. Bo'sh = hamma davlat |
| `SMS_DAILY_LIMIT` | `2000` | Hamma SMS birga, bir kunda (Toshkent vaqti bilan). Tugasa, yarim tungacha kod yuborilmaydi (`503 sms_limit_reached`) va jamoa guruhiga bir marta xabar keladi. `0` = cheklovsiz |
| `OTP_MAX_PER_DAY` | `10` | Bitta raqamga 24 soatda nechta kod |
