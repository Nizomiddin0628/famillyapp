# Oilaviy ilova: backend (0.2)

Ota-ona ilovasi va bola telefonidagi ilova uchun server. Django 5.2, Django REST Framework, PostgreSQL, Redis.

## Hozir nima bor

| Qism | Holat |
|---|---|
| Ma'lumotlar modeli: oila, a'zo, bola, qurilma, ulash kodi, vazifa, bajarilish, sovg'a, ball, qoida, kunlik foydalanish, joylashuv, tarif, obuna | Jadvallar va admin tayyor |
| Kirish: telefon raqam va SMS kod; har kirish alohida sessiya, chiqish | API tayyor (SMS hozircha server jurnaliga yoziladi) |
| Oila, a'zolar va rollar, bola profili | API tayyor |
| Bola telefonini ulash: 6 raqamli kod, keyin ota-ona tasdig'i | API tayyor |
| Bepul va Premium: tarif chegaralari, obunalar, admin'dan boshqarish | Tayyor (to'lov keyin) |
| Bola telefoni uchun "men kimman" va "tirikman" so'rovlari | API tayyor |
| Eski yozuvlarni tozalash (har soat) | Tayyor |
| Vazifa, sovg'a, qoida, foydalanish va joylashuv API | Hali yo'q (3-6 haftalar) |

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

76 ta test. Ular GitHub'da har push'da ikki marta yuradi: SQLite'da, hamda PostgreSQL va Redis bilan.

## API (hammasi `/api/v1/` ostida)

| So'rov | Kim chaqiradi | Nima qiladi |
|---|---|---|
| `POST auth/code/` | Ota-ona ilovasi | Telefon raqamga SMS kod yuboradi |
| `POST auth/verify/` | Ota-ona ilovasi | Kodni tokenga almashtiradi; birinchi kirishda hisob yaratadi |
| `POST auth/refresh/` | Ota-ona ilovasi | Yangi access token beradi; chiqilgan bo'lsa `401 session_ended` |
| `POST auth/logout/` | Ota-ona ilovasi | Shu telefondagi kirishni tugatadi |
| `GET, PATCH me/` | Ota-ona ilovasi | O'z profili |
| `GET, POST families/` | Ota-ona ilovasi | Oilalar ro'yxati (tarif, a'zolar va bolalar bilan); oila yaratish |
| `GET, POST families/{id}/children/` | Ota-ona ilovasi | Bolalar ro'yxati; bola qo'shish (tarif chegarasi bilan) |
| `GET, PATCH, DELETE children/{id}/` | Ota-ona ilovasi | Bola profili |
| `POST children/{id}/pairing-code/` | Ota-ona ilovasi | Ulash kodi beradi |
| `GET children/{id}/devices/` | Ota-ona ilovasi | Bolaning telefonlari, tasdiq kutayotganlari bilan |
| `POST devices/{id}/approve/` | Ota-ona ilovasi | Kutayotgan telefonni tasdiqlaydi |
| `DELETE devices/{id}/` | Ota-ona ilovasi | Telefonni uzadi yoki rad etadi |
| `GET plans/` | Ota-ona ilovasi | Tariflar, narxlar va imkoniyatlar (Premium taklifi ekrani uchun) |
| `POST pair/` | Bola ilovasi | Kod bilan ulanadi, token oladi va tasdiq kutadi |
| `GET device/me/` | Bola ilovasi | Holati; tasdiqlangach bola va oila ma'lumoti |
| `POST device/heartbeat/` | Bola ilovasi | "Tirikman" signali, push tokeni |

To'liq shartnoma `openapi.yaml` faylida. Ilovalar shu fayl bo'yicha yoziladi.

**Telefonni ulash tartibi:**

1. Ota-ona kod oladi.
2. Bola telefoni kodni yuboradi va `pending` holatga o'tadi. Bu holatda u bola ismini ham, oila nomini ham ko'rmaydi.
3. Ota-ona ilovasida "Redmi 12 ulanmoqchi" chiqadi, ota-ona tasdiqlaydi.
4. Shundan keyin telefon ishlay boshlaydi.

Shu tasdiq tufayli tasodifan topilgan kod bilan begona oilaga kirib bo'lmaydi. Tasdiqlanmagan telefon 15 daqiqadan keyin qaytadan ulanishi kerak.

**Ikki xil token bor:**

- **Ota-ona:** `Authorization: Bearer <access>`. Access 30 daqiqa yashaydi, refresh 90 kun. Har kirish alohida sessiya: bittasidan chiqilsa, boshqalari ishlayveradi. Admin "Sign out of every phone" amali bilan hammasini tugatadi.
- **Bola telefoni:** `Authorization: Device <token>`. Ulanganda bir marta beriladi, serverda faqat xeshi saqlanadi.

Xatolar doim bir xil ko'rinishda keladi: `{"code": "invalid_code", "detail": "..."}`. Ilova `code` bo'yicha o'z tilidagi matnni ko'rsatadi.

## Millionlab foydalanuvchi uchun nimalar qilingan

| Joy | Qaror |
|---|---|
| Baza | PostgreSQL. Har jadval kaliti vaqt bo'yicha tartiblangan UUID (v7): yangi yozuvlar indeks oxiriga tushadi, indeks ixcham qoladi |
| Kesh va cheklovlar | Redis: so'rovlar soni cheklovi va oila tarifi barcha ishchilar va serverlar uchun umumiy |
| Bola telefoni signali | Bazaga faqat nimadir o'zgarganda yoki 2 daqiqada bir marta yoziladi |
| Ekran vaqti | Bir telefonga bir kunda bitta qator (ilovalar JSON ichida), har ilova va soatga emas: taxminan 100 baravar kam qator |
| Ilovalar ro'yxati | Telefon qatorida bitta JSON, har ilovaga alohida qator emas |
| Ball balansi | Bolaning qatorida saqlanadi, har safar yillik yozuvlarni qo'shib chiqilmaydi |
| Tarif tekshiruvi | Keshdan o'qiladi (bazaga so'rov yo'q); obuna o'zgarsa o'sha oila keshi, tarif o'zgarsa hammasi yangilanadi |
| Eski yozuvlar | Har soat: SMS kodlar (1 kun), joylashuv (30 kun), foydalanish (180 kun), eski sessiyalar. Bo'lib-bo'lib o'chiriladi, jadval qulflanib qolmaydi |
| CGNAT | Mobil operatorlarda ko'p mijoz bitta IP ortida, shuning uchun IP bo'yicha cheklov keng; asosiy himoya telefon raqami (SMS) va ota-ona tasdig'i (ulash) bo'yicha |
| Admin | Katta jadvallarda to'liq sanoq o'chirilgan, sahifalar millionlab qatorda ham tez ochiladi |

## Serverga qo'yish (Ubuntu 24.04, Caddy bor umumiy server)

Server boshqa saytlar bilan umumiy, ular Caddy orqali ishlaydi. API ularga tegmaydi, uning hammasi o'ziniki:
- port: 8020
- xizmatlar: `family-api` va `family-cleanup`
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
| `journalctl -u family-cleanup -n 20` | Oxirgi tozalash nima o'chirgani |
| `curl http://127.0.0.1:8020/health/` | Server ichidan tekshirish |

## Ma'lum cheklovlar

- SMS xizmati ulanmagan: kod server jurnaliga yoziladi. `accounts/sms.py` ga yangi sinf qo'shib, `.env` da `SMS_BACKEND` ni almashtirish kifoya.
- Chiqilgandan keyin ham allaqachon berilgan access token o'z muddatigacha (30 daqiqagacha) ishlaydi. Refresh token esa darhol to'xtaydi.
- Bitta kichik server (1 GB xotira) sinov va pilot uchun yetadi. Millionlab foydalanuvchida API bir nechta serverda yuradi, PostgreSQL alohida serverga o'tadi va joylashuv hamda foydalanish jadvallari oylarga bo'linadi (partitioning). Kod bunga tayyor: holat serverda emas, baza va Redis'da saqlanadi.
- `check --deploy` HSTS haqida ogohlantiradi: u yakuniy domen bilan yoqiladi.
