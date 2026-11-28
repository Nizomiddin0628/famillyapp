# Oilaviy ilova: backend (0.1)

Ota-ona ilovasi va bola telefonidagi ilova uchun server. Django 5.2 va Django REST Framework.

## Hozir nima bor

| Qism | Holat |
|---|---|
| Ma'lumotlar modeli: oila, a'zo, bola, qurilma, ulash kodi, vazifa, bajarilish, sovg'a, ball, qoida, ilovalar, foydalanish, joylashuv | Jadvallar va admin tayyor |
| Kirish: telefon raqam va SMS kod, token | API tayyor (SMS hozircha server jurnaliga yoziladi) |
| Oila, a'zolar va rollar, bola profili | API tayyor |
| Bir martalik ulash kodi (6 raqam, 10 daqiqa) va bola telefonini ulash | API tayyor |
| Bola telefoni uchun "men kimman" va "tirikman" so'rovlari | API tayyor |
| Vazifa, sovg'a, qoida, foydalanish va joylashuv API | Hali yo'q (3-6 haftalar) |

## Kompyuterda ishga tushirish (Windows PowerShell)

```powershell
cd backend
py -m venv .venv
.venv\Scripts\activate
pip install -r requirements.txt
copy .env.example .env
```

`.env` faylida ikki qatorni o'zgartiring: `DEBUG=true` va `OTP_DEBUG_ECHO=true`. Keyin:

```powershell
python manage.py migrate
python manage.py createsuperuser
python manage.py runserver
```

- API hujjati (har so'rovni shu yerda sinab ko'rish mumkin): http://127.0.0.1:8000/api/docs/
- Admin: http://127.0.0.1:8000/admin/ (kirishda superuser yaratganda yozgan telefon raqamingiz so'raladi)
- Tekshiruv: http://127.0.0.1:8000/health/

## Testlar

```powershell
python manage.py test
```

37 ta test: kirish, kod cheklovlari, oila va rollar, ulash kodi, qurilma tokeni.

## API (hammasi `/api/v1/` ostida)

| So'rov | Kim chaqiradi | Nima qiladi |
|---|---|---|
| `POST auth/code/` | Ota-ona ilovasi | Telefon raqamga SMS kod yuboradi |
| `POST auth/verify/` | Ota-ona ilovasi | Kodni tokenga almashtiradi; birinchi kirishda hisob yaratadi |
| `POST auth/refresh/` | Ota-ona ilovasi | Yangi access token beradi |
| `GET, PATCH me/` | Ota-ona ilovasi | O'z profili |
| `GET, POST families/` | Ota-ona ilovasi | Oilalar ro'yxati (a'zolar va bolalar bilan); oila yaratish |
| `GET, POST families/{id}/children/` | Ota-ona ilovasi | Bolalar ro'yxati; bola qo'shish |
| `GET, PATCH, DELETE children/{id}/` | Ota-ona ilovasi | Bola profili |
| `POST children/{id}/pairing-code/` | Ota-ona ilovasi | Ulash kodi beradi |
| `POST pair/` | Bola ilovasi | Kod bilan ulanadi, qurilma tokenini oladi |
| `GET device/me/` | Bola ilovasi | Bu telefon kimga tegishli |
| `POST device/heartbeat/` | Bola ilovasi | "Tirikman" signali, push tokeni |

To'liq shartnoma `openapi.yaml` faylida. Ilovalar shu fayl bo'yicha yoziladi.

Ikki xil token bor:

- Ota-ona: `Authorization: Bearer <access>` (30 daqiqa yashaydi, refresh 90 kun).
- Bola telefoni: `Authorization: Device <token>` (ulanganda bir marta beriladi, serverda faqat xeshi saqlanadi).

Xatolar doim bir xil ko'rinishda keladi: `{"code": "invalid_code", "detail": "..."}`. Ilova `code` bo'yicha o'z tilidagi matnni ko'rsatadi.

## Serverga qo'yish (Ubuntu 24.04, Caddy bor umumiy server)

Server boshqa saytlar bilan umumiy: ular Caddy orqali ishlaydi. API ularga tegmaydi: o'z porti (8020), o'z xizmati (`family-api`), o'z baza papkasi (`/var/lib/famillyapp`) va o'z Caddy fayli (`/etc/caddy/famillyapp.caddy`) bor. Asosiy Caddyfile'ga faqat bitta `import` qatori qo'shiladi; undan oldin zaxira nusxa olinadi va yangi sozlama tekshiriladi.

Birinchi marta, serverda root sifatida:

```bash
git clone https://github.com/Nizomiddin0628/famillyapp.git /opt/famillyapp
bash /opt/famillyapp/backend/deploy/server-install.sh famillyapp.<ip-chiziqcha-bilan>.sslip.io
cd /opt/famillyapp/backend && runuser -u www-data -- .venv/bin/python manage.py createsuperuser
```

`sslip.io` manzili domen sotib olmasdan HTTPS beradi: Caddy sertifikatni o'zi oladi. Domen olingach, xuddi shu skriptni yangi domen bilan qayta ishga tushirish va `.env` dagi `ALLOWED_HOSTS` hamda `CSRF_TRUSTED_ORIGINS` ni yangilash kifoya.

Keyingi har yangilanishda:

```bash
bash /opt/famillyapp/backend/deploy/server-update.sh
```

Foydali buyruqlar:

| Buyruq | Nima uchun |
|---|---|
| `systemctl status family-api` | Xizmat ishlayaptimi |
| `journalctl -u family-api -n 50` | Oxirgi 50 qator jurnal (SMS kodlar ham shu yerda) |
| `curl http://127.0.0.1:8020/health/` | Server ichidan tekshirish |

## Ma'lum cheklovlar

- SMS xizmati ulanmagan: kod server jurnaliga yoziladi (`journalctl -u family-api`). `accounts/sms.py` ga yangi sinf qo'shib, `.env` da `SMS_BACKEND` ni almashtirish kifoya.
- So'rovlar soni cheklovi har gunicorn ishchisida alohida sanaladi. Redis ulanganda umumiy bo'ladi.
- Faqat SQLite'da sinalgan. PostgreSQL'ga o'tish uchun `.env` da `DATABASE_URL` yoziladi; o'tishdan oldin testlarni PostgreSQL'da ham yurgizish kerak.
- `check --deploy` ikki ogohlantirish beradi (HSTS va HTTPS'ga yo'naltirish). HTTPS'ga yo'naltirishni Caddy o'zi qiladi; HSTS domen olingach yoqiladi.
