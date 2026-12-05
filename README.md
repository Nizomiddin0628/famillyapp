# Oilaviy ilova

Ota-ona va bola uchun ilova: vazifalar, sovg'alar, ekran vaqti, joylashuv.

| Papka | Nima | Holat |
|---|---|---|
| `backend/` | Server: Django va REST API | 0.10.1: sinov oilasiga `--demo` bog'cha qismini qo'shadi, maxfiylik siyosatida xarita; 0.10.0: Bog'cha va maktab (`kinder`: guruh, ota-ona xabarlari, tarbiyachi kuni, davomat, menyu, e'lon, SMS o'qituvchi sahifasi, eslatma SMS), uch til (push, Telegram, SMS, maxfiylik va shartlar sahifalari), bog'cha ma'lumotlarini saqlash muddati; 0.9.1: GPS bilan yurish (yo'li va kaloriyasi), 8 yangi mashq, SOS Telegram'ga ham, "Hozir yangilash" push'siz ham yetadi, sozlash skriptlari (`set-sms.sh`, `set-telegram.sh`, `set-contact.sh`); 0.9.0: yugurish yo'li, kaloriya, yurilgan masofa, kunlar tarixi, vazn va bo'y; 0.8.2: MVP uchun to'liq, Sog'lom hayot bilan; profil sozlamalari (belgi rangi, bildirishnomalar, tinch vaqt), maxfiylik siyosati va shartlar sahifalari. Kirish (Eskiz SMS), oila va taklif, ulash (kod va QR havolasi), Bepul/Premium, vazifalar, ball va sovg'a, ekran vaqti, foydalanish, joylashuv, SOS, ogohlantirishlar, push, Telegram hisobot, murojaatlar |
| `android/block-probe/` | Bloklash sinovi: bola telefonida ilovani yopish va fon xizmati tirikligini o'lchash (Kotlin) | 0.1: Windows'da build o'tdi, telefonda Test A o'tdi (tanlangan ilova bloklanadi); Test B (24 soat, uch telefon) kutilmoqda |
| `android/birga/` | Birga ilovasi (Kotlin; to'rt kutubxona: Firebase push, ML Kit pose, MapLibre xaritasi va Google joylashuvi, har biri bitta faylda): bitta ilova, birinchi ochilganda "Bu telefon kimniki?". Ota-ona qismi: kirish, oila va taklif, telefon ulash (kod va QR), ekran vaqti, limit va qulf, ilovalar, vazifa va tekshirish, ball va sovg'a, joylashuv va kun davomidagi yo'l, ogohlantirishlar, tariflar. Bola qismi: ulash, ruxsatlar, ekran vaqti va bloklash, vazifalar va rasm, ball va sovg'alar, SOS, joylashuv | 0.12.1: bepul va kalitsiz haqiqiy xarita (MapLibre + OpenStreetMap): yurish, yugurish, ota-ona uchun bolaning joyi va izi; 0.12: uch til (o'zbekcha, ruscha, inglizcha; sozlamalarda almashadi), Bog'cha va maktab (tarbiyachi qismi va ota-ona tomoni); 0.11: yurish va yugurish to'g'irlandi (ruxsat, GPS'ni yoqish oynasi, fused joylashuv, signal sifati), "Yurish" rejimi, 13 ta mashq (hammasi kamera bilan), ota-ona "Hozir yangilash"; 0.10: yurish va yugurish xaritada (Google xaritasi yoki o'zimiz chizgan yo'l), kaloriya, kunlar tarixi va bitta kun, ota-ona bolaning yo'li va tarixini ko'radi, vazn va bo'y; 0.9.3: kamera bilan sanash asosiy usul (bola mashqni tanlaydi, kamera ko'rib sanaydi), o'tirib-turish yuzma-yuz ham sanaladi; 0.9.2: APK hajmi kichraytirildi (protsessor bo'yicha bo'lingan); 0.9.1: sinov oilasi (bitta telefonda ota-ona, buvi va bola); 0.9: kamera bilan mashq sanash (ML Kit, telefonning o'zida) va to'g'ri bajarish maslahati, push (Firebase), yangi mashq rasmlari; 0.8: Profil bo'limi (shaxsiy ma'lumotlar, bildirishnomalar, Telegram, til va ko'rinish, yordam, maxfiylik, chiqish), yorug'/qorong'i rejim tanlovi, o'zimiz chizgan ikonkalar to'plami; bitta ilova, rol tanlash; bosh ekranda birinchi qadamlar va hamma amallar; Sog'lom hayot (qadam, mashqlarni sanash, yugurish, oila reytingi); ishlab chiquvchi uchun sinov rejimi; telefonda sinov ketmoqda |
| `tools/` | `apply-zip.ps1`: zipni GitHub'ga yuklash. `parent.ps1`: kompyuterdan ota-ona amallari (kirish, oila, ulash kodi, limit, qulf, bloklash, vazifa va tekshirish, sovg'a, joylashuv, ogohlantirishlar, ekran vaqti) | |

Ishga tushirish va API ro'yxati: `backend/README.md`.

## Yangilash tartibi

Kod har safar to'liq zip bo'lib keladi (`famillyapp-<versiya>.zip`). GitHub asosiy manba: ikkala noutbuk ham, server ham kodni GitHub'dan oladi.

1. Zipni `Downloads` papkasiga yuklab olasiz.
2. Kompyuterda (PowerShell):

   ```powershell
   cd $HOME\projects\famillyapp; powershell -ExecutionPolicy Bypass -File tools\apply-zip.ps1 "$HOME\Downloads\famillyapp-<versiya>.zip"
   ```

   Skript avval GitHub'dagi oxirgi holatni oladi, keyin papkani zipga tenglaydi, commit qilib push qiladi.
   `.env`, `.venv`, baza fayli va `build` papkalariga tegmaydi.
3. Server (PowerShell orqali):

   ```powershell
   ssh famserver "bash /opt/famillyapp/backend/deploy/server-update.sh"
   ```

Kodni o'zingiz qo'lda o'zgartirsangiz, avval GitHub'ga push qiling va Claude'ga ayting: keyingi zip shu o'zgarishni hisobga olib tayyorlanadi.

Ikkinchi noutbukda birinchi marta faqat bitta buyruq kerak:

```powershell
git clone https://github.com/Nizomiddin0628/famillyapp.git "$HOME\projects\famillyapp"
```
