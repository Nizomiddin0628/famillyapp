# Bloklash sinovi (prototip)

Rejadagi 7 va 8-vazifalar uchun texnik sinov: bola telefonida tanlangan ilovani 1 soniya ichida yopa olamizmi va fon xizmati Xiaomi, Samsung, Tecno telefonlarida 24 soat tirik qoladimi.

Bu haqiqiy bola ilovasi emas. Bitta ekranli sinov ilovasi bo'lib, undan olingan natija haqiqiy ilovani qanday qurishni hal qiladi. Haqiqiy bola ilovasi 2-haftadan boshlanadi.

## Ichida nima bor

| Fayl | Nima qiladi |
|---|---|
| `BlockService.kt` | Fon xizmati. Ekran yoniq paytda har 0,5 soniyada qaysi ilova ochiqligini so'raydi (UsageStatsManager), har daqiqada jurnalga "tirikman" deb yozadi |
| `BlockOverlay.kt` | Bloklangan ilova ustidan to'liq ekranli oyna. Teginish va Orqaga tugmasini o'zi oladi; yagona chiqish yo'li bosh ekran |
| `MainActivity.kt` | Ruxsatlar, ilovalarni tanlash, yoqish/o'chirish va sinov natijasi |
| `BootReceiver.kt` | Telefon qayta yoqilganda himoyani qayta ishga tushiradi |
| `Permissions.kt` | Ruxsatlarni tekshirish va telefon brendining sozlama oynalari |
| `Store.kt` | Sozlamalar va jurnal fayli |

Hech qanday tashqi kutubxona ishlatilmagan: faqat Android'ning o'zi.

## 1. Android Studio'da ochish

1. Android Studio bo'lmasa, https://developer.android.com/studio dan o'rnating.
2. Android Studio'da **Open** ni bosib, `C:\Users\xalil\projects\famillyapp\android\block-probe` papkasini tanlang.
3. Birinchi ochilishda Gradle va Android vositalari yuklanadi (internet kerak, 5-15 daqiqa).
4. Android Studio Gradle yoki AGP versiyasini yangilashni taklif qilsa, rozi bo'lsangiz bo'ladi.

Agar yig'ishda xato chiqsa, **Build** oynasidagi qizil qatorlarni menga yuboring. Kodni bu yerda yig'ib ko'ra olmadim (Android vositalari yo'q), faqat sintaksisi tekshirilgan.

## 2. Telefonga o'rnatish

1. Telefonda **Sozlamalar → Telefon haqida** bo'limiga kiring va **Build raqami** (MIUI'da "MIUI versiyasi") ustiga 7 marta bosing. Shunda "Dasturchi rejimi" yoqiladi.
2. **Dasturchi sozlamalari** ichida **USB debugging** ni yoqing. Xiaomi'da qo'shimcha ravishda **Install via USB** va **USB debugging (Security settings)** ni ham yoqing.
3. Telefonni USB bilan ulang. Telefon so'rasa, "Ruxsat berish" tugmasini bosing.
4. Android Studio'da yuqoridagi ro'yxatdan telefonni tanlab, **Run ▶** ni bosing.

## 3. Sozlash (ilovaning o'zida)

1. **1. Ruxsatlar:**
   - Har qatordagi **Ochish** tugmasi bilan ruxsatni yoqing. Birinchi ikkitasi (foydalanish ma'lumoti va boshqa ilovalar ustida ko'rsatish) majburiy.
   - Batareya va avtoishga tushirishni ham yoqing.
   - Xiaomi'da "fonda qalqib chiquvchi oynalar" ruxsatini ham yoqing.
2. **3. Qaysi ilovalar bloklansin:** YouTube va bitta o'yinni belgilang.
3. **2. Himoya:** **Himoyani yoqish** ni bosing. Bildirishnomalar panelida "Himoya yoqilgan" chiqadi.

## 4. Sinov A: 1 soniya ichida bloklash (7-vazifa)

YouTube'ni 10 marta oching. Har safar darhol qorong'i ko'k oyna chiqib, "Bu ilova hozir yopiq" deb yozishi kerak. **Bosh ekranga qaytish** tugmasi yoki Orqaga tugmasi sizni bosh ekranga qaytaradi.

Keyin ilovaga qaytib, **4. Sinov natijasi** bo'limida **1 soniya ichida: 10 / 10 (mezon bajarildi)** yozuvini tekshiring.

## 5. Sinov B: 24 soat (8-vazifa)

Telefonni bir sutka odatdagidek ishlating: ekran o'chib-yonsin, boshqa ilovalar ochilsin. Bir marta telefonni o'chirib-yoqing va oradan-oraga bloklangan ilovani ochib ko'ring.

24 soatdan keyin ilovani oching va **Jurnalni yuborish** tugmasini bosing. Matnni Telegram orqali o'zingizga yuboring, keyin shu chatga tashlang.

Hisobotda quyidagilar bo'ladi:
- **Xizmat qayta ishga tushgan:** Android yoki telefon brendi xizmatni necha marta o'ldirgani.
- **Xizmat to'xtab qolgan vaqtlar:** bloklash ishlamagan daqiqalar.
- **Bloklash:** necha marta bloklangani va qancha vaqtda.

Telefon uxlagan vaqt to'xtash hisoblanmaydi, faqat xizmatning o'zi o'lgan vaqt hisoblanadi.

Uchala telefonda (Xiaomi, Samsung, Tecno) bir xil sinovni o'tkazing. Har birida qaysi sozlamalar kerak bo'lganini yozib qo'ying (Excel'dagi 8.3-qadam).

## Ma'lum cheklovlar

- Bloklash ekranning ustidan qo'yilgan oyna: bola Home tugmasini bossa, bosh ekranga chiqadi, bloklangan ilovaga qaytsa, oyna yana chiqadi. Haqiqiy ilovada ham shunday bo'ladi.
- Ekran o'chiq paytda xizmat ilovalarni tekshirmaydi (batareyani tejash uchun), lekin tirik turadi.
- Sinov ilovasi Google Play'ga chiqarish uchun emas.
