# Oilaviy ilova: backend (0.3)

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
| Vazifalar: 20 ta tayyor shablon (uch tilda), takrorlanish, rasm bilan topshirish, tasdiqlash yoki qaytarish | API tayyor (0.3) |
| Ball va sovg'alar: balans, tarix, sovg'aga yetish, sovg'ani berish, qo'lda ball qo'shish | API tayyor (0.3) |
| Ekran vaqti qoidalari: kunlik limit, vazifa evaziga bonus daqiqa, "hozir qulfla", bloklangan va doim ruxsat ilovalar | API tayyor (0.3) |
| Bola telefonidagi ilovalar ro'yxati va kunlik foydalanish vaqti | API tayyor (0.3) |
| Eski yozuvlarni tozalash (har soat), vazifa rasmlari 7 kunda o'chadi | Tayyor |
| Joylashuv va SOS (6-hafta), push (FCM), ota-ona vazifalari (7-hafta), rasmlar uchun Cloudflare R2 | Hali yo'q |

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

134 ta test. Ular GitHub'da har push'da ikki marta yuradi: SQLite'da, hamda PostgreSQL va Redis bilan.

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
| `GET task-templates/` | Ota-ona ilovasi | 20 ta tayyor vazifa (o'zbek, rus, ingliz) |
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

To'liq shartnoma `openapi.yaml` faylida. Ilovalar shu fayl bo'yicha yoziladi.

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
| Ball balansi | Bolaning qatorida saqlanadi, har safar yillik yozuvlarni qo'shib chiqilmaydi. Har o'zgarish bola qatori qulflangan holda tarix yozuvi bilan birga yoziladi: bir vaqtda ikki tasdiq ham ballni yo'qotmaydi |
| Bola telefoni qoidalari | `ETag` bilan: o'zgarmagan bo'lsa `304`, tana bo'sh. Million telefon har necha daqiqada so'rasa ham trafik kam |
| Vazifa rasmlari | 7 kunda o'chadi. Tozalash faqat rasmi bor qatorlarni ko'radigan qisman indeks bilan ishlaydi. Rasm hech qachon ochiq manzilda turmaydi: ota-ona uni oila tekshiruvidan o'tgan so'rov bilan oladi |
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
- Vazifa rasmlari hozircha serverning o'z diskida (`/var/lib/famillyapp/media`) saqlanadi. Cloudflare R2 ulanganda faqat sozlama o'zgaradi: kod Django storage API orqali ishlaydi.
- Push (FCM) hali yo'q: bola telefoni qoidalarni o'zi davriy so'raydi, ota-ona ilovasi yangi topshiriqlarni ro'yxatni yangilab ko'radi.
