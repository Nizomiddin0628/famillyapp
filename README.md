# Oilaviy ilova

Ota-ona va bola uchun ilova: vazifalar, sovg'alar, ekran vaqti, joylashuv.

| Papka | Nima | Holat |
|---|---|---|
| `backend/` | Server: Django va REST API | 0.5.1: MVP uchun to'liq. Kirish (Eskiz SMS), oila va taklif, ulash, Bepul/Premium, vazifalar, ball va sovg'a, ekran vaqti, foydalanish, joylashuv, SOS, ogohlantirishlar, push, Telegram hisobot, murojaatlar |
| `android/block-probe/` | Bloklash sinovi: bola telefonida ilovani yopish va fon xizmati tirikligini o'lchash (Kotlin) | 0.1: Windows'da build o'tdi, telefonda Test A o'tdi (tanlangan ilova bloklanadi); Test B (24 soat, uch telefon) kutilmoqda |
| `android/` (qolgani) | Ota-ona ilovasi va bola ilovasi | 2-haftadan |
| `tools/` | Zipni GitHub'ga yuklash skripti | |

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
