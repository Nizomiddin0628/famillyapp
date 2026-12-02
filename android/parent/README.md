# Ota-ona ilovasi (0.3)

Ota-ona telefonidagi ilova: oila, bolalar, telefon ulash, ekran vaqti va qoidalar, vazifalar va tekshirish, ball va sovg'alar, joylashuv, ogohlantirishlar. `tools\parent.ps1` qiladigan hamma narsa endi telefonda, tugmalar bilan.

Bola ilovasi kabi tashqi kutubxonasiz: faqat Android'ning o'zi (Kotlin, `HttpURLConnection`, `org.json`). Ilova nomi ("Birga ota-ona") va identifikatori (`uz.famillyapp.parent`) vaqtincha: Google Play'ga birinchi yuklashdan oldin yakuniysi qo'yiladi. Ranglar va shriftlar bola ilovasi bilan bir xil (dizayn v2).

## Ekranlar

| Ekran | Nima bor |
|---|---|
| Kirish | Uch qadam bir ekranda: telefon raqami (`+998` maydon yonida, raqam o'zi `90 123 45 67` bo'lib yoziladi), 6 raqamli kod (6-raqam yozilishi bilan tekshiriladi, "Kodni qayta olish" sanog'i, "Raqamni o'zgartirish"), yangi hisob uchun ism. Har xato o'z qadami ostida, sababi bilan |
| Pastki menyu | Asosiy, Vazifalar, Oila (dizayn v2 dagi suzuvchi menyu) |
| Bosh ekran | Salom va bugungi sana, oila va tarif belgisi, "Tekshirish kutmoqda" va yangi ogohlantirishlar, har bola uchun rangli katta karta: bugungi ekran vaqti halqada (bugungi limit va vazifa bonusi bilan), vazifalar bajarilgani, ball, telefon yoki qulf. Bitta so'rov (`overview`), har 30 soniyada yangilanadi. Bir nechta oilada bo'lsangiz, tepada oilani almashtirish |
| Vazifalar | Haftalik maqsad (har katta va har bola: bajarildi / jami), mening bugungi vazifalarim (bosib "bajardim"), har bolaning vazifalari: bosib o'zgartirish yoki olib tashlash, "vazifa berish" |
| Oila yo'q bo'lsa | Oila yaratish (birinchi bola bilan birga) yoki taklif kodi bilan qo'shilish. Bitta ota-ona bitta oila yaratadi |
| Bola | Ismini o'zgartirish, vazifa uchun bonus (qo'shilsin/yo'q, kuniga ko'pi bilan), telefonlar (model, oxirgi aloqa, uzish; tarifda joy bo'lsa "Yana telefon ulash"; tasdiq kutayotgan telefon bo'lsa eslatma), bugungi ekran vaqti va eng ko'p ishlatilgan ilovalar, kunlik limit (-15/+15 daqiqa, cheklovsiz), "hozir qulflash" (30 daqiqa, 1 soat, 2 soat) va qulfni ochish, oxirgi joylashuv va "Xaritada ochish", bugungi vazifalar va holati, bolani o'chirish |
| Telefon ulash | 6 raqamli kod, o'sha kodning QR kodi (0.2) va qolgan vaqt. Bola telefoni kodni yozishi yoki QR'ni o'qib "Ulash"ni bosishi bilan shu yerda model chiqadi: "Tasdiqlash" yoki "Rad etish" |
| Vazifa berish | Tayyor vazifalar (bir bosishda) yoki o'zingiz yozasiz: ball, bonus daqiqa, takrorlanish (bir marta, har kuni, du-ju, haftada), rasm bilan yoki rasmsiz. Shu forma vazifani o'zgartirish va ota-onaning o'z vazifasi uchun ham |
| Kun davomidagi yo'l | Bugun, kecha va oldingi kunlar: har nuqta vaqti bilan, butun yo'l Google Maps'da. Bepul tarifda Premium taklifi |
| Tariflar | Bepul va Oila Premium: narx, chegaralar, nima bor. "Premium olish" hozircha jamoaga so'rov yuboradi (to'lov saytda va botda bo'ladi) |
| Yordam va fikr | Savol, muammo yoki g'oya jamoaga |
| Tekshirish | Topshirilgan vazifalar rasmi bilan (rasmni bossangiz, to'liq ochiladi). "Tasdiqlash" ball va bonus daqiqa beradi; "Qaytarish" izoh bilan, bola izohni ko'radi |
| Ball va sovg'alar | Hisob, sovg'alar va har birining chizig'i, "Berish", sovg'a qo'shish, qo'lda +5/+10/-5 yoki istalgan ball, ball tarixi |
| Ilovalar | Bola telefonidagi ilovalar: oddiy (limitga kiradi), yopiq, doim ochiq (limitga kirmaydi) |
| Ogohlantirishlar | SOS, jim qolgan telefon, o'chirilgan ruxsat, ilovani o'chirishga urinish. Ochilganda "ko'rildi" bo'ladi. Ogohlantirishni bossangiz, o'sha bolaning sahifasi ochiladi (SOS joyi shu yerda) |
| Oila | Tarif chegaralari, kattalar va ularning roli, taklif kodi (ikkinchi ota-ona yoki buvi-bobo) va uni Telegram/SMS orqali yuborish, Telegram haftalik hisobot, chiqish, oiladan chiqish, hisobni o'chirish |

Buvi va bobo (kuzatuvchi) hamma narsani ko'radi, lekin tugmalar faqat ota-onada: limit, qulf, vazifa, ball, ilovalar va o'chirish ularga ko'rinmaydi.

## Ichida nima bor

| Fayl | Nima qiladi |
|---|---|
| `Api.kt` | Server bilan aloqa. Kirish tokeni 30 daqiqa yashaydi: eskirsa, o'zi yangisini oladi. Server rad etsagina (boshqa joyda chiqilgan, hisob o'chirilgan) kirish unutiladi; internet yo'qligida unutilmaydi |
| `Session.kt` | Kirish va tanlangan oila (ilovaning yopiq papkasida, zaxira nusxaga kirmaydi) |
| `Screen.kt` | Hamma ekranlar uchun umumiy: sarlavha va orqaga tugmasi, tarmoq ishi fon oqimida, "Yuklanmoqda", xato va "Qayta urinish", tanlov tugmalari, so'rov oynalari |
| `Qr.kt` | QR kodni kutubxonasiz yasaydi (bayt rejimi, M darajasi, 1-6 versiya, 106 baytgacha). Ichida Android yo'q: `checks/QrTest.kt` uni mustaqil kodlovchi yasagan rasmlar bilan solishtiradi |
| `Texts.kt` | Server xato kodlari o'zbekcha matnda, vaqt ("5 daqiqa oldin"), daqiqalar. Rus va ingliz tili keyin shu fayldan |
| `LoginActivity.kt`, `MainActivity.kt`, `ChildActivity.kt`, `PairActivity.kt`, `TaskActivity.kt`, `ReviewActivity.kt`, `RewardsActivity.kt`, `AppsActivity.kt`, `AlertsActivity.kt`, `FamilyActivity.kt` | Yuqoridagi ekranlar |
| `Ui.kt`, `res/`, `assets/fonts` | Ko'rinish: bola ilovasidan olingan (dizayn v2 ranglari, Unbounded va Onest) |

Server tomonida `backend/common/tests_parent_app.py` bor: ilova har ekranda yuboradigan so'rovlar va javobdan o'qiydigan har bir maydon. Ilova maydonlarni nomi bilan o'qiydi, shuning uchun serverda maydon nomi o'zgarsa, build buzilmaydi, ekran bo'sh chiqadi. Bu testlar shuni ushlaydi.

## 1. Yig'ish

Kompyuterda (PowerShell):

```powershell
$env:JAVA_HOME = [Environment]::GetEnvironmentVariable("JAVA_HOME", "User")
$env:ANDROID_HOME = [Environment]::GetEnvironmentVariable("ANDROID_HOME", "User")
cd $HOME\projects\famillyapp\android\parent; .\gradlew.bat assembleDebug
```

Bola ilovasi yig'ilgan kompyuterda Gradle va Android 16 platformasi allaqachon bor: 1-2 daqiqa ketadi. Oxirida `BUILD SUCCESSFUL` chiqadi. Xato chiqsa, qizil qatorlarni Claude'ga yuboring.

## 2. Telefonga o'rnatish

Kompyuterda (PowerShell):

```powershell
Copy-Item "$HOME\projects\famillyapp\android\parent\app\build\outputs\apk\debug\app-debug.apk" (Join-Path ([Environment]::GetFolderPath("Desktop")) "birga-ota-ona-0.3.apk")
```

APK ni Telegram'da Saved Messages'ga tashlang va o'z telefoningizda (ota-ona telefoni) ochib o'rnating. Bu ilovaga maxsus ruxsat kerak emas: faqat internet.

## 3. Birinchi sinov

1. Kirish: `+998` dan keyingi 9 ta raqam, "Kod olish". SMS (Eskiz) ulanmaguncha kod server jurnalida turadi: `ssh famserver "journalctl -u family-api --since '10 min ago' --no-pager | grep SMS"`. Kod 5 daqiqa ishlaydi.
2. Bosh ekranda oilangiz va Amir chiqadi (oldin `parent.ps1` bilan yaratilgan).
3. Amir, keyin "Telefon ulash". Bola telefonining kamerasini QR kodga tuting (yoki kodni bola ilovasiga yozing) va bola telefonida "Ulash"ni bosing. Bir necha soniyada shu ekranda telefon modeli chiqadi: "Tasdiqlash".
4. Bola ekranida limit va qulfni sinang: bola telefoniga 2 daqiqa ichida yetadi (bola ilovasi ochilsa, darhol).
5. "Vazifa berish", telefonda topshiring, bosh ekranda "Tekshirish kutmoqda" chiqadi.

`tools\parent.ps1` qoladi: kompyuterdan tez tekshirish uchun qulay.

## 0.2.1 da tuzatilgani (2026-12-02)

Telefondagi birinchi sinovdan keyin, kirish ekrani va umumiy ko'rinish.

| Joy | Nima edi | Endi |
|---|---|---|
| Kirish | Ism kod bilan bir joyda so'ralardi; xato pastda bir lahza chiqib yo'qolardi; kod maydoniga minus yozsa bo'lardi; kod qayta so'ralganda server rad etardi, ekran sababini aytmasdi | Raqam, kod, ism alohida qadamlar; xato qadam ostida turadi; kod maydoni faqat 6 raqam, oxirgisi bilan o'zi tekshiriladi; qayta olish sanog'i; SMS'dagi kodni Android o'zi taklif qila oladi |
| Internet xatosi | Har doim "Internetga ulanib bo'lmadi" | Sababi aytiladi: manzil topilmadi (DNS), javob kelmadi, xavfsiz ulanish o'rnatilmadi (soat noto'g'ri), ulanib bo'lmadi; ostida kichik harf bilan texnik nom (`UnknownHostException` va h.k.) |
| Xabarlar | Android toast: Android 12 dan ikki qatorga qisqaradi, ba'zi telefonlarda ko'rinmaydi | Ilovaning o'z xabari ekran pastida, xato qizil |
| Tugmalar va kartalar | Bosilganda hech qanday iz qolmasdi | Bosilish to'lqini (ripple); kutayotgan tugma xira va bosilmaydi |
| Tanlov tugmalari | Oq kartada oq tugmalar ko'rinmasdi (limit, rol, ilova qoidasi) | Och ko'k tugmalar, tanlangani to'q ko'k |
| Maydonlar | Roboto shrifti, qaysi maydonda turganingiz ko'rinmasdi; savol oynasidagi maydon oq fonda ko'rinmasdi | Onest shrifti, tanlangan maydon ko'k chiziq bilan, oynadagi maydon ko'rinadi |
| Android 14 va pasti | Status bar kulrang, navigatsiya paneli qora | Ilova foni rangida |
| Tarif | "Free", "Family Premium" (server nomi) | "Bepul", "Oila Premium" |
| Qorong'i rejim | Sovg'alar kartasida va avatarda och matn sariq fonda o'qilmasdi | To'q matn, och fonlar |
| Orqaga tugmasi | `‹` belgisi | Strelka rasmi |
| Taklif kodi maydoni | Klaviatura so'z taklif qilib, kodni buzardi | Faqat katta harf, takliflarsiz |
| Oila nomini o'zgartirish | Eski nom kulrang maslahat bo'lib turardi | Eski nom maydonda, belgilangan |
| Vazifa berish | Tayyor vazifa tanlanganda forma 20 ta vazifa ostida ko'rinmay qolardi | Forma o'zi ko'rinadi |

## 0.2 da qo'shilgani: QR bilan ulash

Ulash ekranida kod ostida QR kod turadi. Unda havola bor: `https://<server>/p/<kod>`.

1. Bola telefonining **o'z kamerasi** (yoki Google Lens, tezkor sozlamalardagi "QR skaner") QR'ni o'qiydi va havolani ochadi. Bola ilovasida alohida skaner va kamera ruxsati yo'q: ilova kutubxonasiz qoladi.
2. Server sozlangan bo'lsa (`backend/README.md`, "App Links"), havola darhol bola ilovasida ochiladi. Sozlanmagan bo'lsa, brauzerda sahifa ochiladi: "Birga ilovasida ochish" tugmasi va kodning o'zi.
3. Bola ilovasida kod maydonga o'zi yoziladi. "Ulash" bosiladi, keyin ota-ona ilovasida odatdagidek "Tasdiqlash".

Kod o'zi yuborilmaydi, chunki havolani istalgan sayt ham yubora oladi: telefonni ushlab turgan odam "Ulash"ni bosadi, ota-ona esa tasdiqlaydi.

QR doim oq fonda qora: qorong'i rejimda ham, kameralar shuni yaxshi o'qiydi. Tekshiruv (ilovaga kirmaydi):

```powershell
kotlinc app\src\main\java\uz\famillyapp\parent\Qr.kt checks\QrTest.kt -d out; kotlin -cp out QrTestKt
```

## 0.1.1 da tuzatilgani (kod tekshiruvi, 2026-12-02)

| Joy | Nima edi | Endi |
|---|---|---|
| Kirish | `+998 ` maydon ichida turardi: kursor uning oldida qolsa, raqam `901234567+998` bo'lib ketar va server "faqat +998" deb rad etardi | `+998` maydon yonida, maydonda faqat 9 ta raqam; to'liq raqamni qo'yib yuborsa ham ishlaydi |
| Vazifa berish | Ball va bonus maydonida `10` turganda `20` yozilsa `1020` bo'lardi (1000 ball) | Maydon bosilganda eski qiymat belgilanadi, yozilgani uning o'rniga tushadi |
| Hamma tugmalar | Ikki marta tez bosilsa, vazifa ikki marta berilardi | Bitta o'zgarish serverga ketayotganda ikkinchisi olinmaydi |
| Bola sahifasi | Bir nechta telefondan (Premium) faqat bittasi ko'rinardi, ikkinchi telefonni ulash tugmasi yo'q edi | Hamma telefonlar; tarifda joy bo'lsa "Yana telefon ulash"; tasdiq kutayotgan telefon haqida eslatma |
| Telefon ulash | "Rad etish"dan keyin kartochka ekranda qolardi; telefon burilsa yangi kod olinib, bolaga yozilgan kod o'lardi | Kartochka darhol yo'qoladi; kod ekran qayta qurilganda ham saqlanadi |
| Hamma ekranlar | Telefon burilsa, ekran qayta qurilib, yozilgan narsa o'chardi | Burilganda ekran qayta qurilmaydi (`configChanges`) |
| Qulf | "30 daqiqaga qulflash" ota-ona telefonining soati bilan hisoblanardi: soat noto'g'ri bo'lsa, qulf qisqa yoki uzun chiqardi | Server soati bilan (javobning `Date` sarlavhasi) |
| Tekshirish | Har qarordan keyin hamma rasm qayta yuklanardi; rasmning faqat o'rtasi ko'rinardi | Rasmlar xotirada turadi; bosilsa to'liq ochiladi |
| Sovg'alar | "Berish" ball yetmaganda ham turardi (server rad etardi) | Faqat ball yetganda |
| Bosh ekran | Sekin internetda 30 soniyalik yangilanishlar navbatga yig'ilardi | Bir vaqtda bitta yangilanish |
| Tarif chegarasi | Bitta umumiy matn | Qaysi chegara ekani aytiladi: bola, katta yoki telefon |
| Savol oynalari | Klaviatura o'zi ochilmasdi | O'zi ochiladi |

## Ma'lum cheklovlar

- Push (Firebase) hali ulanmagan: SOS va topshirilgan vazifa haqida bildirishnoma kelmaydi. Ilovani ochganda bosh ekranda ko'rinadi va ochiq turganda har 30 soniyada yangilanadi. Telegram'ga hozircha faqat haftalik hisobot keladi.
- Xarita ilovaning ichida emas: "Xaritada ochish" telefondagi xarita ilovasini (Google Maps, Yandex) ochadi. Kun davomidagi yo'l (`locations`) keyingi versiyada.
- To'lov (Premium sotib olish) hali yo'q: hozircha admin panelda beriladi.
- Faqat yorug' rejim dizayni chizilgan; telefon qorong'i rejimda bo'lsa, bola ilovasidagi qorong'i ranglar ishlatiladi.
- Til hozircha faqat o'zbekcha.
