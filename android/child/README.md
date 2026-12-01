# Bola ilovasi (0.1)

Bola telefonidagi yordamchi ilova. Ota-ona qo'ygan qoidalarni shu telefonda bajaradi: kunlik ekran vaqti, yopiq ilovalar va "hozir qulfla". Yashirin ishlamaydi: "Himoya yoqilgan" bildirishnomasi doim turadi va ichida "Ota-onam nimani ko'radi" sahifasi bor.

Hech qanday tashqi kutubxona ishlatilmagan: faqat Android'ning o'zi. Ilova nomi ("Birga") va identifikatori (`uz.famillyapp.child`) vaqtincha: Google Play'ga birinchi yuklashdan oldin yakuniysi qo'yiladi.

## 0.1 da nima bor

| Qism | Qanday ishlaydi |
|---|---|
| Ulash | Ota-ona ilovasidagi 6 raqamli kod yoziladi, keyin ota-ona tasdiqlaydi. Tasdiqqacha telefon oila haqida hech narsa bilmaydi |
| Ruxsatlar | Har biri sababi va to'g'ri sozlama sahifasini ochadigan tugma bilan. Xiaomi, Tecno, Oppo, Vivo, Huawei uchun avtoishga tushirish sahifasi. APK bilan o'rnatilganda "Cheklangan sozlama" yo'riqnomasi chiqadi |
| Bloklash | Yopiq ilova ochilishi bilan to'siq oynasi chiqadi va ilova bosh ekranga chiqarib yuboriladi (ostida ishlab, ovoz berib turmaydi) |
| Kunlik limit | Bugungi vaqt telefonning o'zida sanaladi. Limit tugasa, hamma ilova yopiladi; telefon, sozlamalar va "doim ochiq" ilovalar qoladi. 5 daqiqa qolganda ogohlantirish |
| Qulf | Ota-ona "hozir qulfla" qilsa, belgilangan vaqtgacha hamma ilova yopiq |
| Internetsiz | Qoidalar nusxasi telefonda saqlanadi, bloklash internetsiz ham ishlaydi. Internet bo'lganda nusxa har 2 daqiqada yangilanadi |
| "Tirikman" | Har 10 daqiqada, telefon uxlab yotganda ham (alarm orqali). Telefon o'chirilayotganda serverga aytadi |
| Ilovalar ro'yxati | Ota-ona qaysi ilovani yopishni tanlashi uchun serverga yuboriladi |
| Himoya o'chirilsa | Ruxsat olib tashlansa, bildirishnoma o'zgaradi va ota-onaga ogohlantirish ketadi |
| Vaqtni aldash | Qoidalar server vaqti bilan tekshiriladi: telefon soatini bir kun oldinga surish yangi limit bermaydi |

Vazifalar, rasm, ball va sovg'alar, SOS, joylashuv va foydalanish vaqtini yuborish keyingi versiyada (0.2).

### Bloklash nega tezroq

| | Sinov ilovasi (block-probe) | Bola ilovasi |
|---|---|---|
| Ekranga qarash | har 0,5 soniyada | bosh ekranda va ilova almashganda har 0,1 soniyada, ilova ichida 0,4 soniyada |
| To'siq oynasi | har safar yangidan yig'ilardi | xizmat ishga tushganda bir marta yig'iladi |
| Bloklangan ilova | oyna ostida ishlab turardi | darhol bosh ekranga chiqariladi |

Ikonkani xira qilish va ilovani umuman ochtirmaslik oddiy ilovaning qo'lidan kelmaydi: buning uchun o'z bosh ekranimiz ("Bola rejimi") yoki Device Owner kerak. Bu 2-bosqichda.

## Ichida nima bor

| Fayl | Nima qiladi |
|---|---|
| `GuardService.kt` | Fon xizmati: qaysi ilova ochiqligini kuzatadi, vaqtni sanaydi, to'siq oynasini chiqaradi |
| `Rules.kt` | Qoidalar va bitta qaror: bu ilova hozir ochiq turishi mumkinmi. Ichida Android yo'q, shuning uchun alohida tekshiriladi |
| `UsageCounter.kt` | Bugungi ekran vaqti; xizmat o'chib qolgan vaqtni Android'ning o'z yozuvidan tiklaydi |
| `BlockOverlay.kt` | To'siq oynasi |
| `Sync.kt`, `Api.kt` | Server bilan aloqa: qoidalar, "tirikman", ilovalar ro'yxati, ogohlantirishlar |
| `Receivers.kt` | Telefon qayta yoqilganda himoyani tiklash; 10 daqiqalik "tirikman" alarmi |
| `PairActivity.kt`, `SetupActivity.kt`, `MainActivity.kt`, `AboutActivity.kt` | Ulash, ruxsatlar, bosh ekran, "Ota-onam nimani ko'radi" |
| `Store.kt` | Telefonda saqlanadigan narsalar va jurnal |
| `Ui.kt`, `res/` | Ko'rinish: dizayn v2 ranglari, Unbounded va Onest shriftlari (`assets/fonts`, litsenziyalari `licenses/` da) |
| `checks/RulesTest.kt` | Qoidalar va vaqt sanash tekshiruvlari (ilovaga kirmaydi) |

## 1. Yig'ish

Kompyuterda (PowerShell):

```powershell
$env:JAVA_HOME = [Environment]::GetEnvironmentVariable("JAVA_HOME", "User")
$env:ANDROID_HOME = [Environment]::GetEnvironmentVariable("ANDROID_HOME", "User")
cd $HOME\projects\famillyapp\android\child; .\gradlew.bat assembleDebug
```

Birinchi marta Gradle Android Gradle plugin 8.10.1 va Android 16 (API 36) platformasini yuklaydi, internet kerak va 5-15 daqiqa ketadi. Oxirida `BUILD SUCCESSFUL` chiqadi.

Xato chiqsa, qizil qatorlarni Claude'ga yuboring. Kod Claude tomonida Android 16 kutubxonasiga qarshi Kotlin kompilyatori bilan tekshirilgan, lekin to'liq yig'ish (resurslar, manifest, APK) faqat sizning kompyuteringizda bo'ladi.

## 2. Telefonga o'rnatish

Kompyuterda (PowerShell):

```powershell
Copy-Item "$HOME\projects\famillyapp\android\child\app\build\outputs\apk\debug\app-debug.apk" (Join-Path ([Environment]::GetFolderPath("Desktop")) "birga-bola-0.1.apk")
```

Ish stolidagi `birga-bola-0.1.apk` faylini Telegram'da Saved Messages'ga tashlang, telefonda ochib o'rnating. Sinov ilovasi (Bloklash sinovi) telefonda tursa, avval undagi himoyani o'chiring: ikkalasi birga ishlasa, natijani ajratib bo'lmaydi.

## 3. Ulash (ota-ona ilovasi bo'lguncha `tools\parent.ps1` bilan)

Buyruqlar ro'yxati: `powershell -ExecutionPolicy Bypass -File tools\parent.ps1 help`

1. `login +998...`: kirish. SMS ulanmaguncha kod server jurnalida turadi; skript uni qanday ko'rishni aytadi.
2. `family Xalilovlar`, keyin `child Amir`: oila va bola (bir marta).
3. `code`: 6 raqamli kod. Uni telefondagi ilovaga yozing.
4. `approve`: telefon modelini ko'rsatadi; `ha` deb tasdiqlang.
5. Telefonda ruxsatlarni yoqing va "Davom etish"ni bosing.
6. `apps`: telefondagi ilovalar; `block youtube`: yopish; `limit 60`: kunlik limit; `lock 10`: 10 daqiqaga qulflash; `unlock`; `status`.

## 4. Sinov A: bloklash tezligi

`block youtube` qiling, 2 daqiqa kuting (qoidalar yangilanadi) yoki ilovani ochib-yoping (darhol yangilanadi). YouTube'ni 10 marta oching. Keyin ilovada **Jurnalni yuborish** ni bosing: hisobotdagi "0,3 soniya ichida" va "1 soniya ichida" qatorlari natija.

## 5. Sinov B: 24 soat

Telefonni bir sutka odatdagidek ishlating, bir marta o'chirib-yoqing. Keyin **Jurnalni yuborish**. Hisobotda xizmat necha marta qayta ishga tushgani va qancha vaqt to'xtab qolgani chiqadi. Shu vaqt ichida `parent.ps1 devices` "oxirgi aloqa" ni ko'rsatadi: u 30 daqiqadan eskirmasligi kerak (telefon o'chiq paytdan tashqari). Uchala telefonda (Xiaomi, Samsung, Tecno) takrorlang.

## Ma'lum cheklovlar

- Push (Firebase) hali ulanmagan: qoida o'zgarishi telefonga 2 daqiqa ichida yetadi (ilova ochilsa, darhol).
- Ekran o'chiq paytda xizmat ilovalarni tekshirmaydi (batareya uchun), lekin tirik turadi.
- Ikki oynali rejimda faqat oxirgi tanlangan ilova ko'riladi.
- Telefon, sozlamalar va bosh ekran hech qachon yopilmaydi: aks holda telefonni boshqarib bo'lmay qoladi. Bola sozlamalardan ruxsatni o'chirsa, ota-onaga ogohlantirish ketadi.
- Qurilma tokeni ilovaning yopiq papkasida saqlanadi (zaxira nusxaga kirmaydi).
