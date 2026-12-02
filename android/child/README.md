# Bola ilovasi (0.3.1)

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

## 0.2 da qo'shilgani

| Qism | Qanday ishlaydi |
|---|---|
| Bugungi vazifalar | Bosh ekranda kartalar: nomi, ball va bonus daqiqa, holati (yuborilmoqda, tekshirilyapti, tasdiqlandi, qaytarildi va ota-ona izohi). Ro'yxat ilova ochiq paytda har 30 soniyada yangilanadi |
| Rasm bilan topshirish | Telefonning o'z kamerasi ochiladi, rasm ilovaning yopiq papkasiga tushadi (galereyaga emas), taxminan 200 KB gacha siqiladi va yuborilgach o'chiriladi. Limit tugagan yoki qulf bo'lsa ham kamera 3 daqiqa ochiq turadi |
| Internetsiz | Topshiriq, joylashuv va SOS navbatga yoziladi va internet paydo bo'lishi bilan yuboriladi. Kechagi vazifani ertasi kuni topshirish ham mumkin |
| Ball va sovg'alar | Bosh ekranda ball va eng yaqin sovg'aga qancha qolgani; alohida sahifada hamma sovg'alar, har biri chizig'i bilan |
| SOS | Katta qizil tugma, tasdiq so'raydi. Joylashuv bilan yuboriladi, internet bo'lmasa har 20 soniyada qayta uriniladi va qo'ng'iroq qilish taklif qilinadi |
| Joylashuv | Har 10 daqiqada (telefon uxlaganda ham, alarm orqali) va SOS bosilganda. Ruxsat ixtiyoriy: "Joylashuv" va "Joylashuv: har doim" |
| Ekran vaqti ota-onaga | Har bir ilovada bugun qancha vaqt o'tgani har 15 daqiqada yuboriladi; telefon o'chiq bo'lgan kunning oxirgi raqamlari keyin yetkaziladi |
| "Ota-onam nimani ko'radi" | Yangi narsalar qo'shildi: ilovalar bo'yicha vaqt, joylashuv, vazifa rasmi |

0.1 dan yangilanganda ruxsatlar ekrani bir marta qayta ochiladi: joylashuvni yoqish uchun.

## 0.3.1 da tuzatilgani

- Tugmalar (SOS, ball kartasi, to'siq oynasidagi tugma) bosilganda iz qoldiradi.
- Android 14 va pastida status bar va navigatsiya paneli ilova foni rangida (oldin kulrang va qora edi).
- Ulash kodi maydoni ilova shriftida.

## 0.3 da qo'shilgani: QR havolasi bilan ulash

| Qism | Qanday ishlaydi |
|---|---|
| Havola | Ota-ona ilovasidagi QR kodni telefonning o'z kamerasi o'qiydi va `https://<server>/p/<kod>` ni ochadi. Havola ilovaga ikki yo'l bilan yetadi: Android uni darhol ilovada ochadi (serverda App Links sozlangan bo'lsa), yoki brauzerdagi sahifaning "Birga ilovasida ochish" tugmasi (`famillyapp://pair/<kod>`) |
| `LinkActivity` | Havoladan 6 raqamni oladi va ulash ekraniga beradi. Telefon allaqachon ulangan bo'lsa, hech narsa o'zgarmaydi |
| Ulash ekrani | Kod maydonga yoziladi va "Kod QR koddan olindi" degan izoh chiqadi. Kod faqat "Ulash" bosilganda yuboriladi: havolani istalgan sayt ham yubora oladi |
| Skaner | Ilova ichida yo'q: kamera ruxsati ham, kutubxona ham kerak emas |

Ulash ekrani endi telefon burilganda qayta qurilmaydi: yozilgan kod o'chmaydi.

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
| `LinkActivity.kt` | QR koddagi ulash havolasini qabul qiladi |
| `Store.kt` | Telefonda saqlanadigan narsalar va jurnal |
| `Ui.kt`, `res/` | Ko'rinish: dizayn v2 ranglari, Unbounded va Onest shriftlari (`assets/fonts`, litsenziyalari `licenses/` da) |
| `RewardsActivity.kt` | Ball va sovg'alar sahifasi |
| `Photos.kt` | Vazifa rasmi: kamera uchun fayl, siqish, rasmni ilova papkasiga yozdiruvchi provider |
| `Places.kt` | Joylashuv (Android'ning o'zi, Google kutubxonasisiz) |
| `Queues.kt` | Yuborilishi kerak bo'lgan narsalar navbati va vazifa, sovg'a ro'yxatlari |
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
Copy-Item "$HOME\projects\famillyapp\android\child\app\build\outputs\apk\debug\app-debug.apk" (Join-Path ([Environment]::GetFolderPath("Desktop")) "birga-bola-0.3.1.apk")
```

Ish stolidagi APK faylini Telegram'da Saved Messages'ga tashlang, telefonda ochib o'rnating. Sinov ilovasi (Bloklash sinovi) telefonda tursa, avval undagi himoyani o'chiring: ikkalasi birga ishlasa, natijani ajratib bo'lmaydi.

## 3. Ulash

Ota-ona ilovasi bilan: bola, "Telefon ulash", bola telefonining kamerasi bilan QR kodni o'qing yoki kodni bola telefoniga yozing, "Ulash"ni bosing, keyin ota-ona ilovasida "Tasdiqlash" (`android/parent/README.md`). Yoki kompyuterdan `tools\parent.ps1` bilan:

Buyruqlar ro'yxati: `powershell -ExecutionPolicy Bypass -File tools\parent.ps1 help`

1. `login +998...`: kirish. SMS ulanmaguncha kod server jurnalida turadi; skript uni qanday ko'rishni aytadi.
2. `family Xalilovlar`, keyin `child Amir`: oila va bola (bir marta).
3. `code`: 6 raqamli kod. Uni telefondagi ilovaga yozing.
4. `approve`: telefon modelini ko'rsatadi; `ha` deb tasdiqlang.
5. Telefonda ruxsatlarni yoqing va "Davom etish"ni bosing.
6. `apps`: telefondagi ilovalar; `block youtube`: yopish; `limit 60`: kunlik limit; `lock 10`: 10 daqiqaga qulflash; `unlock`; `status`.

## 4. Sinov A: bloklash tezligi

`block youtube` qiling, 2 daqiqa kuting (qoidalar yangilanadi) yoki ilovani ochib-yoping (darhol yangilanadi). YouTube'ni 10 marta oching. Keyin ilovada **Jurnalni yuborish** ni bosing: hisobotdagi "0,3 soniya ichida" va "1 soniya ichida" qatorlari natija.

## 4.1. Vazifa, ball va SOS sinovi

1. `task "Xonani yig'ish" 10`: rasm bilan vazifa; `task "Kitob o'qish" 5 rasmsiz`: rasmsiz. `templates` va `tmpl 3`: tayyor shablondan.
2. Telefonda vazifa 30 soniya ichida chiqadi. "Rasmga olish" yoki "Bajardim" ni bosing.
3. `review`: tekshirish kutayotganlar; `photo 1`: rasmni ochadi; `ok 1` yoki `no 1 "izoh"`.
4. `reward "Velosiped" 30`, keyin `rewards`. Ball yetganda telefonda "Yetding!" chiqadi; `give 1`: sovg'ani berish.
5. Telefonda SOS ni bosing: `alerts` SOS ni, `where` joylashuvni ko'rsatadi (`where open`: xaritada).
6. 15 daqiqadan keyin `usage`: ilovalar bo'yicha bugungi vaqt.

## 5. Sinov B: 24 soat

Telefonni bir sutka odatdagidek ishlating, bir marta o'chirib-yoqing. Keyin **Jurnalni yuborish**. Hisobotda xizmat necha marta qayta ishga tushgani, qancha vaqt to'xtab qolgani va joylashuv necha marta olingani chiqadi. Shu vaqt ichida `parent.ps1 devices` "oxirgi aloqa" ni ko'rsatadi: u 30 daqiqadan eskirmasligi kerak (telefon o'chiq paytdan tashqari).

Uchala telefonda (Xiaomi, Samsung, Tecno) takrorlang. Bepul tarifda bolaga bitta telefon ulanadi, shuning uchun avval admin'da oilaga Premium bering (Families, oilani belgilang, "Give Premium with no end date"): bolaga 3 tagacha telefon ulanadi.

## Ma'lum cheklovlar

- Push (Firebase) hali ulanmagan: qoida o'zgarishi telefonga 2 daqiqa ichida yetadi (ilova ochilsa, darhol). Ota-ona "hozir yangila" (`locate`) qilsa ham telefon uni Firebase'siz eshitmaydi: joylashuv baribir har 10 daqiqada keladi.
- Ilova yopiq paytda Android joylashuvni soatiga bir necha martagina beradi; ba'zi telefonlar eski nuqtani qaytaradi. Jurnaldagi "Joylashuv olindi / olinmadi" qatori har bir telefon qanday ishlashini ko'rsatadi.
- Google Play'ga chiqarishda "Joylashuv: har doim" uchun alohida ariza va video kerak bo'ladi (ota-ona nazorati ilovalariga ruxsat beriladi).
- Ekran o'chiq paytda xizmat ilovalarni tekshirmaydi (batareya uchun), lekin tirik turadi.
- Ikki oynali rejimda faqat oxirgi tanlangan ilova ko'riladi.
- Telefon, sozlamalar va bosh ekran hech qachon yopilmaydi: aks holda telefonni boshqarib bo'lmay qoladi. Bola sozlamalardan ruxsatni o'chirsa, ota-onaga ogohlantirish ketadi.
- Qurilma tokeni ilovaning yopiq papkasida saqlanadi (zaxira nusxaga kirmaydi).
