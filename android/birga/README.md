# Birga ilovasi (0.12.1)

Butun oila uchun bitta Android ilova. Birinchi ochilganda "Bu telefon kimniki?" deb so'raydi:

- **Ota-onaniki**: oila, bolalar, telefon ulash, ekran vaqti va qoidalar, vazifalar va tekshirish, ball va sovg'alar, joylashuv, ogohlantirishlar. Buvi va bobo ham shuni tanlaydi.
- **Bolaniki**: bola telefonidagi yordamchi. Ota-ona qo'ygan qoidalarni shu telefonda bajaradi. Yashirin ishlamaydi: "Himoya yoqilgan" bildirishnomasi doim turadi va ichida "Ota-onam nimani ko'radi" sahifasi bor.
- **Tarbiyachi yoki o'qituvchiniki** (0.12): bog'cha guruhi yoki maktab sinfi. Ota-onalar bola haqida yozadi (ovqat, dori, kim olib ketadi, kelmaydi), tarbiyachi ko'radi, javob beradi, davomatni belgilaydi.

Uch tilda (0.12): o'zbekcha, ruscha, inglizcha. Birinchi ekranda tanlanadi, keyin Profil, "Til va ko'rinish" da (bola telefonida bosh ekranning pastida "Til") almashtiriladi. Bildirishnomalar, Telegram hisobot va maxfiylik sahifasi ham shu tilda keladi.

Faqat to'rt tashqi kutubxona, har biri bitta faylda: Firebase Cloud Messaging (push, `lib/Push.kt`), ML Kit pose detection (kamera bilan mashq sanash, `lib/PoseKit.kt`), MapLibre (xarita: OpenStreetMap'ning bepul xaritasi, kalitsiz, `lib/Maps.kt`, 0.12.1) va Google joylashuv kutubxonasi (yurish va yugurishda joylashuv, "joylashuvni yoqing" oynasi, `lib/Gps.kt`, 0.11). Qolgan hammasi Android'ning o'zi (Kotlin, `HttpURLConnection`, `org.json`, camera2). Ilova nomi ("Birga") va identifikatori (`uz.famillyapp.app`) vaqtincha: Google Play'ga birinchi yuklashdan oldin yakuniysi qo'yiladi.

0.3 gacha ikki alohida ilova edi (`android/child`, `uz.famillyapp.child` va `android/parent`, `uz.famillyapp.parent`). 0.4 da ular shu bitta ilovaga birlashdi; kod `child/` va `parent/` paketlarida qoldi.

## Rol tanlash

| Holat | Ilova qayerda ochiladi |
|---|---|
| Birinchi ochilish | Tepada til (O'zbekcha, Русский, English), keyin "Bu telefon kimniki?": uch karta, Ota-onaniki, Bolaniki va Tarbiyachi yoki o'qituvchiniki |
| Ota-ona tanlagan, kirmagan | Kirish ekrani. Pastida "Bu bolaning telefonimi? Bola sifatida ulash" |
| Bola tanlagan, ulanmagan | Ulash ekrani. Pastida "Bu ota-onaning telefonimi? Ota-ona sifatida kirish" |
| Bola telefoni oilaga ulangan (yoki tasdiq kutyapti) | Har doim bola qismi. Tanlovni bola o'zi o'zgartira olmaydi: telefonni faqat ota-ona uzadi |
| Ota-ona kirgan | Har doim ota-ona qismi |
| Tarbiyachi kirgan (0.12) | Tarbiyachi qismi: Bugun, Guruh, Xabarlar, Profil. O'z farzandi bo'lsa, Profil orqali ota-ona qismiga o'tadi |

Tanlov telefonda saqlanadi (`StartActivity.kt`, `Role`).

Birinchi ekranda va kirish ekranida tepada til (Oʻzbekcha, Русский, English) va koʻrinish (Yorugʻ, Qorongʻi, Tizim boʻyicha) tanlanadi (`LookPicker`, 0.13): ilova keyin doim shu tilda va shu rejimda ochiladi, Profil, "Koʻrinish va til" da almashtiriladi.

**Profil tugmasi (0.13).** Ota-ona va bola bosh ekranining oʻng tepasidagi doira (Telegramdagidek, `Accounts.kt`): bosilganda pastdan menyu chiqadi. Unda "Hisob almashtirish" (ota-ona, buvi-bobo koʻrinishi, har bir bola, oilaning boshqa kattalari) va Profil, Oila, Koʻrinish va til. Oilalar oʻz hisobi va farzandlari sahifasini koʻradi; boshqa hisobga yoki bola qismiga oʻtish faqat sinov rejimida. Ilgari bu tanlov bosh ekran tepasidagi qator edi.

**Bola sahifasi (0.13).** Bola tanlanganda avval bitta umumiy koʻrinish: kim, hozir qayerda (xarita va manzil), ekran vaqti, vazifalar, qadam, ball, fanlar va baholar. Qolgan boʻlimlar chap tepadagi menyuda (`SideMenu.kt`): Joylashuv (aniq joy, manzil, kun davomidagi yoʻl), Ekran vaqti, Xavfsiz zonalar, Vazifalar, Ball va sovgʻalar, Sogʻlik, Dori va shifokor, Fanlar va baholar, Bogʻcha va maktab, oʻyinlar, Ilovalar, Saytlar, Bola haqida va telefon. Orqaga: menyu yopiladi, boʻlimdan umumiy koʻrinishga qaytadi.

**Kundalik (0.13).** "Fan qoʻshish" fanlar roʻyxatining tagida: bolaning yoshiga mos fanlar (bogʻcha, 1–4, 5–6, 7–9, 10–11-sinf) belgilanadi yoki "Oʻzim yozaman" bilan oʻz fani qoʻshiladi. Fan bosilsa baho (5, 4, 3, 2) darhol qoʻyiladi; "Baho qoʻyish" hamma fanni ketma-ket oʻtadi.

## Sinov rejimi va sinov oilasi (faqat ishlab chiquvchi uchun)

Bitta telefonda uchala qismni ko'rish uchun: ota-ona, buvi-bobo (faqat ko'radi) va bola. Oilalarda bu rejim yo'q.

**Bir martalik tayyorlov (server).** Serverda "Sinov oilasi" yasaladi va uning ikki kattasiga bitta doimiy kod beriladi:

```powershell
ssh -t famserver "bash /opt/famillyapp/backend/deploy/set-test-code.sh --demo"
```

Skript 6 raqamli kodni ikki marta so'raydi (yozilayotganda ko'rinmaydi), uni ikkala raqamga beradi va oilani yasaydi. `--demo-reset` oilani bugungi sanalar bilan qaytadan yasaydi (eskisi o'chadi, bu telefon bola sifatida ulangan bo'lsa uziladi).

| Kim | Kirish | Nima ko'radi |
|---|---|---|
| Ota-ona ("Sinov Ota") | +998 00 000 00 01 va siz qo'ygan kod | Hamma narsa: vazifa berish, tekshirish (2 ta kutmoqda), qoidalar, sovg'alar, Sog'lom hayot |
| Buvi ("Sinov Buvi") | +998 00 000 00 02 va o'sha kod | Hamma narsani ko'radi, tugmalar yo'q (server ham rad etadi) |
| Bola (Ali) | Kod kerak emas: "Sinov rejimi", **«Ali» sifatida ulash** (ota-ona hisobida turib) | Bola qismi: bugungi vazifalar, ball, sovg'alar, SOS, Sog'lom hayot |

Oilada: Ali (10 yosh, ekran vaqti cheklanmagan, chunki bu telefon sizniki) va Laylo (7 yosh, 90 daqiqa); kitob o'qish, tish yuvish, xona yig'ishtirish (rasm bilan), ertalabki mashq (kamera bilan sanash) vazifalari; ball, "Kino kechasi" sovg'asiga yetilgan; bir haftalik qadamlar; ota-onaning o'z vazifasi.

**Telefonda.** Kompyuterda yig'ilgan (debug) ilovada:

1. Birinchi ekranda (yoki ota-ona bosh ekrani tepasidagi binafsha qatorda) **Sinov rejimi**.
2. "Kim bo'lib ko'rasiz?": **Ota-ona**. Raqam tayyor turadi, kodni yozasiz.
3. Yana "Sinov rejimi": **Bola**, **«Ali» sifatida ulash**. Bola qismi ruxsatlarni so'raydi.
4. Bola qismidan qaytish: pastdagi **Sinov rejimi: kim bo'lib ko'rish**.
5. **Buvi (faqat ko'radi)**: birinchi marta kod bilan kirasiz.

Har hisobga bir marta kirilgach, telefon uni eslab qoladi: keyin almashtirish bir tegishda. Oldin kirgan haqiqiy hisobingiz ham "Boshqa hisoblar" ro'yxatida qoladi.

| Savol | Javob |
|---|---|
| Kimda yoqiq | Kompyuterda yig'ilgan (debug) ilovada doim; Google Play'dan kelgan ilovada faqat admin panelda **Staff status** belgilangan hisobda (`Dev.on`) |
| Ilova qayerda ochiladi | Telefon ham kirgan, ham ulangan bo'lsa: oxirgi turgan bo'limda. Sinov rejimisiz qoida o'zgarmagan: ulangan telefon doim bola bo'limi |
| Uzish | Ota-ona bo'limi, bola, **Telefonni uzish** |

Diqqat: telefon bola sifatida ulangach, o'sha bolaga qo'yilgan limit, qulf va yopiq ilovalar shu telefonning o'ziga ham ta'sir qiladi (Birga ilovasining o'zi, telefon va sozlamalar hech qachon yopilmaydi). Qulfni sinab ko'rsangiz, keyin ota-ona qismida qaytarib oching.

SMS'siz kirish (o'z raqamlaringiz uchun): `backend/README.md`, "Sinov raqami" bo'limi.

## Tillar (0.12)

Har bir matn kodda o'zbekcha yoziladi va `tr()` orqali chiqadi (`L.kt`): `tr("Bugun {0} qadam", n)`. Tarjimalar `app/src/main/assets/i18n/ru.tsv` va `en.tsv` da: har qatorda o'zbekcha matn (kalit), tab, tarjima. Son bilan so'z: `{0|шаг|шага|шагов}` (ruscha: 1, 2–4, 5 va ko'p), `{0|step|steps}` (inglizcha). Tarjimasi yo'q matn o'zbekcha chiqadi.

Til telefonda saqlanadi (`Look.kt`, `Lang`), hisobga ham yuboriladi (`PATCH me/ language`): push va Telegram shu tilda keladi. Til almashsa, ilova birinchi ekrandan qayta ochiladi.

Kodda matn o'zgarsa yoki yangisi qo'shilsa, tekshiruv yetishmagan tarjimani ko'rsatadi (GitHub'da ham yuradi, `.github/workflows/android.yml`):

```powershell
python tools\i18n\check.py . --check      # yetishmagan, ortiqcha, takror, {0} va son shakllari
python tools\i18n\check.py . --todo ru    # ru.tsv ga yetishmagan qatorlar
```

## Bog'cha va maktab (0.12)

| Kim | Nima qiladi |
|---|---|
| Ota-ona (`kinder/KinderActivity`) | Bola sahifasida yoki bosh ekranda "Bog'cha va maktab": guruh kodi bilan qo'shiladi (tarbiyachi tasdiqlaydi) yoki ilovasi yo'q o'qituvchining raqamini yozadi (xabarlar SMS bo'lib boradi). Tez xabarlar: Ovqat (bugungi menyudan tanlab), Dori (nomi, miqdori, soati), Olib ketish, Kelmaydi (bugun yoki bir necha kun), boshqa. "Doim" tanlansa doimiy eslatma bo'ladi (allergiya). Yozishma, "Ko'rdi", "Berildi", davomat, menyu va e'lonlar ko'rinadi |
| Tarbiyachi (`kinder/TeacherActivity`) | Bugun: kelgan, kelmagan, belgilanmagan; e'tibor kerak xabarlar (dori vaqti bilan), "Berdim", "Ko'rdim", "Javob"; doimiy eslatmalar; davomat rejimi (keldi, ketdi, kim olib ketdi); oshpazga ro'yxat (ulashish); menyu. Guruh (`GroupActivity`): kod va ulashish, so'rovlar, bolalar va ota-onalar (qo'ng'iroq), e'lon, yangi kod, ikkinchi guruh, yopish. Xabarlar (`InboxActivity`), Profil (`TeacherProfileActivity`) |
| SMS o'qituvchi | Ilova kerak emas: SMS'dagi havola orqali server sahifasida ko'radi va javob yozadi (`backend/README.md`) |

Tarbiyachi bolaning joylashuvi, ekran vaqti va boshqa ma'lumotlarini ko'rmaydi: faqat ota-ona unga yozganini. Push'lar "Bog'cha va maktab" kanalida; ota-ona ularni Profil, Bildirishnomalar'da o'chira oladi.

## Sogʻlom hayot (ikkala qismda)

| Qism | Qanday ishlaydi |
|---|---|
| Qadam | Telefonning qadam sensori (`TYPE_STEP_COUNTER`, Android 10+ "Jismoniy faollik" ruxsati). Bola telefoni har 10 daqiqada, kattaniki har soatda va ilova ochilganda o'qiydi. Kun oxiridagi oxirgi o'qishdan yarim tungacha bosilgan bir necha qadam ertasiga yoziladi |
| Mashqlar | Adjimaniya, o'tirib-turish, sakrab qo'l-oyoq ochish, turnikda tortilish, planka; 0.11 dan yana: hamla (oldinga qadam), tizzani baland ko'tarish, qorin pressi, ko'prikcha, engashib oyoq uchiga tegish, devor yonida o'tirish (vaqt), arqon sakrash, bir oyoqda turish (vaqt). Bola (yoki katta) mashqni tanlaydi, "Boshlash" ni bosadi, telefonni qo'yib 2–3 metr uzoqlashadi: **kamera har takrorlashni ko'rib sanaydi** (0.9.3 dan asosiy usul, pastda "Kamera bilan (AI)"). Har mashqda ikki rasm, qadam-baqadam yo'riqnoma va ko'p uchraydigan xato. Zaxira: "Kamerasiz: telefon sensori" (kamera yo'q yoki kamera ruxsati berilmagan bo'lsa): adjimaniyada telefon yerda, ko'krak ostida (yaqinlik sensori), boshqalarida cho'ntakda (harakat sensori), plankada vaqt; qorin pressi, ko'prikcha va engashishda ekranga bosib (0.11, `Sensing.TAP`); sensor sezmasa doirani bosib sanaladi (`manual`) |
| Ertalabki mashq | Ota-ona "Vazifa berish" da mashq, necha marta va ballni tanlaydi (odatda har kuni). Bola vazifa kartasida "Boshlash: kamera sanaydi" ni bosadi, kamera sanaydi va maqsadga yetganda o'zi topshiradi; ota-ona "Tekshirish" da nechta va qanday sanalganini ("kamera bilan sanalgan") ko'rib tasdiqlaydi |
| Yurish va yugurish | `RunService` (joylashuv turidagi foreground xizmat): GPS masofa, qadam, vaqt, tezlik; ekran o'chiq va telefon cho'ntakda ishlaydi, har kilometrda signal. 0.10 dan har GPS nuqtasi yo'l bo'lib saqlanadi: paytida xaritada jonli ko'rinadi (masofa, vaqt, temp, kkal), tugagach xaritadagi yo'l, har kilometr vaqti va kaloriya; yo'l serverga ketadi. 0.11: "Yurish" yoki "Yugurish" tanlanadi; bitta "Boshlash" yetishmaganini navbat bilan so'raydi (joylashuv ruxsati, kerak bo'lsa "Aniq", telefonda joylashuvni Android'ning o'z oynasi bilan yoqish, qadam sensori); ruxsat butunlay rad etilgan bo'lsa sozlamalarga yo'l ko'rsatadi; boshlashdan oldin GPS isinadi va signal sifati yoziladi ("GPS yaxshi (±6 m)", "kuchsiz", "yo'qoldi"). Joylashuv Google'ning fused manbasidan (`lib/Gps.kt`, birinchi nuqta soniyalarda); Google Play xizmatlari yo'q telefonda `LocationManager` (GPS va tarmoq) |
| Kaloriya va yurish (0.10) | Bosh qismda "Yurdi", "Yugurdi", "Sarfladi": yurilgan masofa qadam va bo'ydan, kaloriya vazndan (server hisoblaydi, `backend/README.md`, "Kaloriya va yurilgan masofa"). Vazn va bo'y kiritilmagan bo'lsa "taxminan" deyiladi va qayerda kiritish aytiladi |
| Bugungi yo'lim, kunlar tarixi (0.10) | "Bugungi yo'lim" kartasida bugungi yugurish xaritada; "Bugun batafsil" (`DayActivity`: xarita, jamlar, har yugurish va mashq vaqti bilan) va "Kunlar tarixi" (`HistoryActivity`: Hafta, Oy, Yil; yurish va yugurish ustunlari, kunlar ro'yxati; kun bosilsa o'sha kun ochiladi) |
| Oila reytingi | Hamma bola va kattalarning bugungi qadamlari, ko'p qadam birinchi |
| Ota-ona ko'rinishi | Bola sahifasida "Sog'lom hayot: bugun": qadam, yugurish, bugun sarflagan kaloriya, ertalabki mashqlar, hafta, maqsadlar va "Mashq berish"; 0.10 dan "Bugungi yo'l" (bolaning bugungi yugurishlari xaritada, pastida "Kun davomidagi yo'l (joylashuv)") va "Kunlar tarixi"; "Vazn va bo'y" (kaloriya uchun) |
| Kamera bilan (AI) | 0.9 dan, 0.9.3 dan standart usul: mashq ekranida o'zi tanlangan turadi (boshqasi tanlansa, har mashq uchun eslab qolinadi), kamera ruxsati bir marta so'raladi. Telefon 2–3 metr narida turadi: o'tirib-turish, sakrash va tortilishda tik, ro'parada (o'tirib-turish yon tomondan ham sanaladi), adjimaniya va plankada yotiq, yon tomonda (ekran o'zi yotiq ochiladi). ML Kit tananing 13 nuqtasini topadi (telefonning o'zida; tasvir saqlanmaydi va hech qayerga ketmaydi), `PoseCounter` takrorlashni sanaydi va xatoni aytadi: adjimaniyada tirsak burchagi va bel, o'tirib-turishda tos tizzadan qancha balandligi (boldir uzunligida: oldidan ham, yon tomondan ham bir xil o'qiladi) va ko'krak, sakrashda qo'l va oyoq, tortilishda iyak turnikdan oshishi, plankada tana to'g'riligi (faqat to'g'ri ushlangan soniyalar sanaladi). Xato bilan qilingan takrorlash sanalmaydi (xato takrorlash kadrlarining kamida 30 foizida va 3 kadrdan ko'p bo'lsa: modelning bir-ikki kadrlik shovqini to'g'ri takrorlashni o'chirmaydi). Yon tomondan qaralganda yaqin qo'l-oyoq ML Kit chuqurligi (z) bo'yicha tanlanadi: uzoqdagisi tana orqasida, model uni ham "kadrda" deb biladi. Ekranda xira kulrang tasvir ustida skelet (to'g'ri: feruza, xato: za'faron). Butun tana kadrga kirgach 5 soniya sanoq, keyin sanash. Natija `method=camera` bilan yuboriladi |

Sensor sozlamalari (`health/Exercises.kt`) kompyuterda yasalgan sensor yozuvlarida (`checks/ExerciseTest.kt`), kamera qoidalari (`health/PoseRules.kt`) yasalgan tana nuqtalarida (`checks/PoseTest.kt`) tekshirilgan; haqiqiy telefonlarda sinab, kerak bo'lsa burchak chegaralari sozlanadi.

Mashq rasmlari (`res/drawable/ex_*.xml`) `store/exercises.py` dan yasaladi (0.9 uslubi: to'ldirilgan tana, uzoqdagi qo'l-oyoq och, pol va soya, za'faron strelka harakat yo'nalishi); ko'rish uchun `store/exercises-preview.png`.

## Xarita (0.12.1)

Xarita Google yoki Yandex xaritasiga o'xshaydi: ko'chalar, uylar, bog'lar, joy nomlari. U **bepul va kalitsiz**: MapLibre kutubxonasi (`org.maplibre.gl:android-sdk-opengl:13.0.2`) OpenFreeMap serveridagi OpenStreetMap xaritasini chizadi (`https://tiles.openfreemap.org/styles/liberty`). Ro'yxatdan o'tish, kalit, to'lov hisobi va so'rov chegarasi yo'q. 0.10–0.12 dagi Google xaritasi kalitsiz hech narsa ko'rsatmas edi, shuning uchun almashtirildi; `tools/set-maps-key.ps1` olib tashlandi.

| Qayerda | Nima ko'rinadi |
|---|---|
| Yurish va yugurish, boshlashdan oldin | Hozir qayerdaligingiz (GPS topgach), aniqlik doirasi bilan |
| Yurish va yugurish paytida | Yo'l chizig'i va "siz shu yerdasiz", xarita orqangizdan yuradi |
| Natija, "Bugungi yo'lim", "Bugun batafsil" | Butun yo'l, boshi (yashil) va oxiri (sariq) |
| Ota-ona: bola sahifasi | Bolaning oxirgi joyi xaritada, aniqlik doirasi bilan; bosilsa kun davomidagi yo'l |
| Ota-ona: kun davomidagi yo'l (Premium) | Kunning izi, SOS nuqtalari qizil; ro'yxatdagi vaqt bosilsa xarita o'sha joyga yaqinlashadi |

Joy nomlari ilova tilida (ruscha va inglizcha nom xaritada bo'lsa), bo'lmasa joydagi nomi. Bir marta ko'rilgan joylar kutubxona keshida qoladi va internetsiz ham chiqadi. Xarita umuman yuklanmasa (birinchi marta internetsiz), ilova yo'lni o'zi chizadi (`health/RouteView`). Xaritaning burchagida "© OpenStreetMap" yozuvi turadi: bu ma'lumotdan bepul foydalanish sharti.


## Push (0.9)

| Qism | Qanday ishlaydi |
|---|---|
| Yoqish | Firebase konsolida Android ilova `uz.famillyapp.app` qo'shiladi, `google-services.json` yuklab olinadi va `android\birga\app\google-services.json` ga qo'yiladi (har yig'adigan kompyuterda). Fayl git'ga va zipga kirmaydi (repo ochiq); `apply-zip.ps1` unga tegmaydi. Faylsiz ilova yig'iladi va ishlaydi, faqat push'siz. Server tomoni: `backend/README.md`, "Firebase push'ni yoqish" |
| Ota-ona | Kirgandan keyin token `PUT me/push-token/` bilan yuboriladi. Android 13+ da bildirishnoma ruxsati bosh ekranda bir marta so'raladi. Kanallar: SOS (baland), Vazifalar va sovg'alar, Ogohlantirishlar. Ilova yopiq bo'lsa Android o'zi ko'rsatadi, ochiq bo'lsa `PushInbox` ko'rsatadi; bosilganda ilova ochiladi. Profil, Bildirishnomalar'da qaysi turlar kelishi tanlanadi |
| Bola telefoni | Token har heartbeat bilan ketadi. Yashirin xabarlar: `sync` (qoida, vazifa yoki sovg'a o'zgardi: darhol so'raydi), `locate_now` (ota-ona "Hozir yangila": darhol joylashuv), `unpaired` (server javobi hal qiladi) |
| Kod | `lib/Push.kt` (Firebase bilan ishlaydigan yagona fayl), `PushInbox.kt` (xabar nimani bildiradi, Firebase'siz) |

## Ota-ona qismi

| Ekran | Nima bor |
|---|---|
| Kirish | Uch qadam bir ekranda: telefon raqami (`+998` maydon yonida, raqam o'zi `90 123 45 67` bo'lib yoziladi), 6 raqamli kod (6-raqam yozilishi bilan tekshiriladi, "Kodni qayta olish" sanog'i, "Raqamni o'zgartirish"), yangi hisob uchun ism. Har xato o'z qadami ostida, sababi bilan |
| Pastki menyu | Asosiy, Vazifalar, Oila, Profil. Ekran pastiga yopishgan yaxlit panel (ustida ingichka chiziq, tanlangan joy ikonkasi ostida rangli belgi): sahifa uning ostidan ko'rinmaydi |
| Bosh ekran | Salom va bugungi sana, oila va tarif belgisi, "Tekshirish kutmoqda" va yangi ogohlantirishlar, har bola uchun rangli katta karta: bugungi ekran vaqti halqada (limit va vazifa bonusi bilan), vazifalar, ball, telefon yoki qulf. Bitta so'rov (`overview`), har 30 soniyada yangilanadi. "Boshlash": yangi oila uchun 5 qadam (oila, bola, telefon ulash, birinchi vazifa, sovg'a), keyingi qadam ajratib ko'rsatiladi, hammasi bajarilgach yo'qoladi. "Nima qila olasiz": Vazifa berish, Ekran vaqti, Ilovalar, Joylashuv, Ball va sovg'alar, Sog'lom hayot, Tekshirish (bir nechta bola bo'lsa, qaysi biri deb so'raydi). "Tez orada": keyingi bosqich bo'limlari (darslar, eslatmalar, o'qituvchi va bog'cha), hali ishlamaydi |
| Vazifalar | Haftalik maqsad, mening bugungi vazifalarim, har bolaning vazifalari: bosib o'zgartirish yoki olib tashlash, "Vazifa berish" |
| Oila yo'q bo'lsa | Oila yaratish (birinchi bola bilan birga) yoki taklif kodi bilan qo'shilish |
| Bola | Ism, vazifa uchun bonus, telefonlar, bugungi ekran vaqti va eng ko'p ishlatilgan ilovalar, kunlik limit (-15/+15 daqiqa), "hozir qulflash" (30 daqiqa, 1 soat, 2 soat), oxirgi joylashuv, kun davomidagi yo'l, bugungi vazifalar, bolani o'chirish |
| Telefon ulash | 6 raqamli kod, o'sha kodning QR kodi va qolgan vaqt. Bola telefoni kodni yozishi bilan shu yerda model chiqadi: "Tasdiqlash" yoki "Rad etish" |
| Vazifa berish | Tayyor vazifalar yoki o'zingiz yozasiz: ball, bonus daqiqa, takrorlanish, rasm bilan yoki rasmsiz |
| Kun davomidagi yo'l | Bugun, kecha va oldingi kunlar, iz ilovaning o'z xaritasida, SOS qizil; xohlasa xarita ilovasida ham (Premium) |
| Tariflar, yordam | Bepul va Oila Premium; savol, muammo yoki g'oya jamoaga |
| Tekshirish | Topshirilgan vazifalar rasmi bilan: "Tasdiqlash" yoki izoh bilan "Qaytarish" |
| Ball va sovg'alar | Hisob, sovg'alar, "Berish", sovg'a qo'shish, qo'lda ball, tarix |
| Ilovalar | Bola telefonidagi ilovalar: oddiy, yopiq, doim ochiq |
| Ogohlantirishlar | SOS, jim qolgan telefon, o'chirilgan ruxsat, ilovani o'chirishga urinish |
| Oila | Oila nomi va tarifi, kattalar (rangli harf-belgi bilan) va roli, taklif kodi va uni yuborish, oiladan chiqish |
| Profil | Ism, telefon, rol va oila; tarif kartasi; Hisob: Shaxsiy ma'lumotlar, Bildirishnomalar, Telegram hisobot; Ilova: Til, Ko'rinish; Yordam: Yordam va fikr, Maxfiylik siyosati, Foydalanish shartlari, Ilova haqida; Chiqish; Hisobni o'chirish |
| Shaxsiy ma'lumotlar | Harf-belgi va uning rangi (5 ta), ism, telefon raqami (o'zgarmaydi, qulf belgisi), kunlik qadam maqsadi (-/+ 500), vazn va bo'y (0.10, kaloriya uchun, bo'sh qolishi mumkin), "Saqlash" (bitta `PATCH me/`) |
| Bildirishnomalar | SOS (doim yoqiq, o'chmaydi); himoya o'chirildi, telefon jim qoldi; vazifa topshirildi, sovg'aga yetildi, yangi telefon, oilaga katta qo'shildi; tinch vaqt 22:00–07:00. Har kalit bosilishi bilan saqlanadi. Push (Firebase) ulanguncha ekranda shu haqda ogohlantirish turadi |
| Telegram hisobot | Ulash (Telegram ochiladi, botda Start, qaytganda "Ulangan"), haftalik hisobotni yoqish yoki o'chirish, uzish |
| Ko'rinish va til | Tizim / Yorug' / Qorong'i (kichik ekran rasmi bilan); til: o'zbekcha, rus va ingliz "Tez orada". Ko'rinish tanlovi shu telefonda saqlanadi va ikkala bo'limga (ota-ona va bola) ta'sir qiladi |
| Ilova haqida | Logotip, versiya, maxfiylik siyosati va shartlar, telefon modeli, shriftlar litsenziyasi |

Buvi va bobo (kuzatuvchi) hamma narsani ko'radi, lekin o'zgartiradigan tugmalar faqat ota-onada.

## Bola qismi

| Qism | Qanday ishlaydi |
|---|---|
| Ulash | 6 raqamli kod yoziladi yoki ota-onaning QR kodi telefonning o'z kamerasi bilan o'qiladi, keyin ota-ona tasdiqlaydi |
| Ruxsatlar | Har biri sababi va to'g'ri sozlama sahifasi bilan. Xiaomi, Tecno, Oppo, Vivo, Huawei uchun avtoishga tushirish. APK bilan o'rnatilganda "Cheklangan sozlama" yo'riqnomasi |
| Bloklash | Yopiq ilova ochilishi bilan to'siq oynasi chiqadi va ilova bosh ekranga chiqarib yuboriladi |
| Kunlik limit va qulf | Bugungi vaqt telefonda sanaladi. Limit tugasa yoki qulf bo'lsa, hamma ilova yopiladi; telefon, sozlamalar va "doim ochiq" ilovalar qoladi |
| Internetsiz | Qoidalar telefonda saqlanadi; topshiriq, joylashuv va SOS navbatga yoziladi va internet paydo bo'lishi bilan ketadi |
| Vaqtni aldash | Qoidalar server vaqti bilan tekshiriladi |
| "Tirikman" | Har 10 daqiqada, telefon uxlab yotganda ham |
| Vazifalar | Bosh ekranda kartalar; rasm bilan topshirish (rasm galereyaga tushmaydi, yuborilgach o'chadi) |
| Ball va sovg'alar | Bosh ekranda ball va eng yaqin sovg'a; alohida sahifada hammasi |
| SOS | Katta qizil tugma, joylashuv bilan |
| Joylashuv | Har 10 daqiqada va SOS'da; ruxsat ixtiyoriy |
| Himoya o'chirilsa | Bildirishnoma o'zgaradi, ota-onaga ogohlantirish ketadi |

## Ichida nima bor

| Joy | Nima |
|---|---|
| `StartActivity.kt` | Til va rol tanlash ekrani, `Role` (qayerda ochilishi), push bosilganda qaysi ekran ochilishi |
| `L.kt`, `assets/i18n/` | Tillar (0.12): `tr()`, `ru.tsv`, `en.tsv`; `tools/i18n/check.py` tekshiradi |
| `kinder/` | Bog'cha va maktab (0.12): `Kinder.kt` (umumiy qismlar), ota-ona: `KinderActivity`, `WriteActivity`, `ThreadActivity`; tarbiyachi: `TeacherActivity` (va `Teacher` menyusi), `GroupActivity`, `InboxActivity`, `TeacherProfileActivity` |
| `lib/` | Kutubxonaga tegadigan to'rt fayl: `Push.kt` (Firebase), `PoseKit.kt` (ML Kit), `Maps.kt` (MapLibre xaritasi, 0.12.1), `Gps.kt` (Google joylashuvi, 0.11). Qolgan kod ular orqali ishlaydi |
| `PushInbox.kt` | Push nimani bildiradi: kanallar, ota-ona tokeni, bola telefoniga signallar, ochiq ilovada bildirishnoma |
| `health/` | Sog'lom hayot: `Route.kt` (yo'l uzunligi, har kilometr vaqti, kaloriya; Android'siz), `RouteMap.kt` (`RouteSurface`: xarita yoki o'zimiz chizgan `RouteView`, `MapSlot`), `HistoryActivity` (kunlar tarixi, `Days`), `DayActivity` (bitta kun), `Exercises.kt` (mashqlar va sanagichlar, Android'siz), `PoseRules.kt` (kamera bilan sanash va xato qoidalari, Android'siz), `CameraFeed.kt` (camera2), `PoseView.kt` (tasvir va skelet), `CameraCountActivity` (kamera bilan sanash), `Sets.kt` (tugagan mashqni yuborish, ikkala sanash ekrani uchun), `Steps.kt`, `HealthSync.kt` (yuborish va navbat, kattaning soatlik qadam alarmi), `RunService.kt`, `HealthActivity`, `ExerciseActivity`, `CountActivity`, `RunActivity`, `Pictures.kt` (`res/drawable/ex_*.xml` rasmlari) |
| `child/Menu.kt` | Bola qismining pastki menyusi: Bugun, Sog'lom hayot, Sovg'alar |
| `Dev.kt` | Sinov rejimi: `Dev` (kimda yoqiq) va `DevActivity` (bo'limlar, bir tegishda ulash) |
| `Look.kt` | Ko'rinish tanlovi (`Look`), til (`Lang`, 0.12), ilova (`BirgaApp`: tarjimani yuklaydi) va hamma ekranlarning asosi `BaseActivity`: tanlangan rejim va tilni konfiguratsiyaga qo'yadi, tanlov o'zgarsa ekran qayta chiziladi |
| `store/icons.py` | Ilova ikonkalarining yagona manbai (0.8 uslubi: yumaloq chiziq + och to'ldirma). `python3 store/icons.py` `res/drawable/ic_*.xml` ni yozadi, `--preview` bilan `store/icons-preview.png` (cairosvg kerak). Ikonkani `.xml` da emas, shu yerda o'zgartiring |
| `Rows.kt` | Tanlov qatorining hisobi (qaysi tugma qaysi qatorga tushadi, eni qancha), Android'siz |
| `Ui.kt`, `Version.kt` | Ikkala bo'lim uchun bitta ko'rinish (shrift, karta, tugma, pastki menyu `Ui.menu`, juft qator `Ui.pair`, o'raladigan tanlov qatori `Flow`) va ilova versiyasi (`APP_VERSION`; `app/build.gradle.kts` dagi `versionName` bilan bir xil turadi) |
| `parent/` | Ota-ona qismi: `Api.kt`, `Session.kt`, `Screen.kt` (umumiy ekran qismlari), `Texts.kt` (xato matnlari, vaqt), `Qr.kt` (QR kutubxonasiz), har ekran o'z faylida |
| `child/` | Bola qismi: `GuardService.kt` (fon xizmati), `Rules.kt` (qoidalar, Android'siz), `UsageCounter.kt`, `BlockOverlay.kt`, `Sync.kt`, `Receivers.kt`, `Photos.kt`, `Places.kt`, `Queues.kt`, `Store.kt` va ekranlar |
| `res/` | Ranglar (dizayn v2; 0.7.1 da ikki yangi rang: `on_brand_soft` #DDE3FF, asosiy rang ustidagi ikkinchi darajali matn; `line` #DCE0F2, qorong'ida #262B52, ingichka chiziqlar; 0.8 da harf-belgi uchun yana ikki rang: `rose_tint` #FADADB → #4A2226, `violet_tint` #E4DCFA → #2E2552; 0.10 da `map_ground` #E9EDF7 → #1C2142, xaritasiz yo'l foni, va `saffron_text` #8A5A00 → #FFC24D, kaloriya matni), matnlar, ikonkalar (`ic_*`: `store/icons.py` yasaydi) |
| `assets/fonts`, `licenses/` | Onest shrifti va litsenziyasi |
| `store/icon.svg`, `store/icon-512.png` | Ikonkaning asl nusxasi va Google Play uchun 512×512 PNG |
| `checks/` | `RulesTest.kt`, `QrTest.kt`, `ExerciseTest.kt`, `RowsTest.kt`, `PoseTest.kt`, `RouteTest.kt` (0.10), `LTest.kt` (tarjimalar, 0.12); `checks/libs/`: Firebase, ML Kit, MapLibre (`maplibre/`, Java va Kotlin) va Google joylashuvining bo'sh o'rinbosarlari, butun ilovani Gradle'siz `-Werror` bilan tekshirish uchun (ilovaga kirmaydi) |
| `store/exercises.py` | Mashq rasmlarining yagona manbai |

Ikonka: ota-ona (oq) va bola (sariq) quchoqlashgan, ikkalasi birga yurak. `ic_launcher_background.xml` (ko'k fon), `ic_launcher_foreground.xml` (belgi), `ic_launcher_monochrome.xml` (Android 13+ mavzuli ikonka), `ic_notify.xml` (bildirishnoma), `ic_logo.xml` (kirish ekranidagi logotip). Telefon ikonkaning faqat o'rtadagi 72 dp qismini ko'rsatadi, shuning uchun belgi u yerda `store/icon.svg` dagidan kichikroq.

Server tomonida `backend/common/tests_parent_app.py` ota-ona qismi yuboradigan har so'rov va o'qiydigan har maydonni tekshiradi.

## 1. Yig'ish

Kompyuterda (PowerShell):

```powershell
$env:JAVA_HOME = [Environment]::GetEnvironmentVariable("JAVA_HOME", "User"); $env:ANDROID_HOME = [Environment]::GetEnvironmentVariable("ANDROID_HOME", "User"); cd $HOME\projects\famillyapp\android\birga; .\gradlew.bat assembleDebug
```

Oxirida `BUILD SUCCESSFUL` chiqadi. Xato chiqsa, qizil qatorlarni Claude'ga yuboring.

## 2. Telefonga o'rnatish

Kompyuterda (PowerShell):

```powershell
$apk = "$HOME\projects\famillyapp\android\birga\app\build\outputs\apk\debug"; $desk = [Environment]::GetFolderPath("Desktop")
Copy-Item "$apk\app-arm64-v8a-debug.apk" "$desk\birga-0.11.apk"; Copy-Item "$apk\app-armeabi-v7a-debug.apk" "$desk\birga-0.11-32bit.apk"
```

`birga-0.11.apk` ni Telegram'da Saved Messages'ga tashlang, telefonda ochib o'rnating. Ota-ona ham, bola telefoniga ham shu bitta APK. `birga-0.11-32bit.apk` faqat eski 32-bitli telefonlar uchun (2017 yilgacha chiqqan arzon modellar): asosiy APK "ilova o'rnatilmadi" desa, shuni o'rnating.

**Hajm (0.9.2 dan).** Hajmning deyarli hammasi kamera AI (ML Kit) ning mashina kodi: u 4 xil protsessor uchun keladi, telefonga bittasi kerak. Shuning uchun APK protsessor bo'yicha bo'linadi (`splits.abi`: arm64-v8a, armeabi-v7a; x86 faqat emulyator uchun) va sinov APK'sida bu kod siqilgan holda turadi. Google Play'ga App Bundle (`bundleRelease`) yuklanadi: Play har telefonga faqat uning qismini yuboradi; release'da R8 ishlatilmagan kod va resurslarni olib tashlaydi (`app/proguard-rules.pro`). Keyingi qadam (Play bosqichida): kamera AI ni talab bo'yicha yuklanadigan modulga ajratish, shunda u faqat "Kamera bilan (AI)" ni tanlagan telefonga tushadi.

0.3 dan o'tishda: eski ikki ilova ("Birga" va "Birga ota-ona") boshqa identifikatorda, shuning uchun yangi ilova ularning ustiga yozilmaydi. Ikkalasini telefondan o'chiring. Bola telefoni oilaga eski ilova bilan ulangan bo'lsa, ota-ona qismida bola sahifasida o'sha telefonni uzing va yangi ilova bilan qayta ulang.

## 3. Birinchi sinov

1. Ota-ona telefonida "Ota-onaniki", raqam, "Kod olish". Sinov raqami bo'lsa (`set-test-code.sh`), doimiy kodni yozing. Aks holda SMS (Eskiz) ulanmaguncha kod server jurnalida turadi: `ssh famserver "journalctl -u family-api --since '10 min ago' --no-pager | grep SMS"`. Kod 5 daqiqa ishlaydi.
2. Bosh ekranda oilangiz va bolangiz chiqadi.
3. Bola, "Telefon ulash". Bola telefonida "Bolaniki", keyin kamerani QR kodga tuting yoki kodni yozing va "Ulash"ni bosing. Ota-ona telefonida "Tasdiqlash".
4. Bola telefonida ruxsatlarni yoqing. Ota-ona qismida limit va qulfni sinang: bola telefoniga 2 daqiqa ichida yetadi.
5. "Vazifa berish", bola telefonida topshiring, bosh ekranda "Tekshirish kutmoqda" chiqadi.

`tools\parent.ps1` qoladi: kompyuterdan tez tekshirish uchun (`powershell -ExecutionPolicy Bypass -File tools\parent.ps1 help`).

### Sinov A va B (bola qismi)

- **A, bloklash tezligi:** `block youtube`, YouTube'ni 10 marta oching, keyin bola qismida **Jurnalni yuborish**: "0,3 soniya ichida" va "1 soniya ichida" qatorlari natija.
- **B, 24 soat:** telefonni bir sutka odatdagidek ishlating, bir marta o'chirib-yoqing, keyin **Jurnalni yuborish**. `parent.ps1 devices` dagi "oxirgi aloqa" 30 daqiqadan eskirmasligi kerak. Uch telefonda (Xiaomi, Samsung, Tecno) takrorlang: avval admin'da oilaga Premium bering, bolaga 3 tagacha telefon ulanadi.

## 4. Tekshiruvlar (ilovaga kirmaydi)

```powershell
cd $HOME\projects\famillyapp\android\birga
kotlinc app\src\main\java\uz\famillyapp\child\Rules.kt checks\RulesTest.kt -d out; kotlin -cp out RulesTestKt
kotlinc app\src\main\java\uz\famillyapp\parent\Qr.kt checks\QrTest.kt -d out; kotlin -cp out QrTestKt
kotlinc app\src\main\java\uz\famillyapp\L.kt app\src\main\java\uz\famillyapp\health\Exercises.kt checks\ExerciseTest.kt -d out; kotlin -cp out ExerciseTestKt
kotlinc app\src\main\java\uz\famillyapp\Rows.kt checks\RowsTest.kt -d out; kotlin -cp out RowsTestKt
kotlinc app\src\main\java\uz\famillyapp\L.kt app\src\main\java\uz\famillyapp\health\PoseRules.kt checks\PoseTest.kt -d out; kotlin -cp out PoseTestKt
kotlinc app\src\main\java\uz\famillyapp\health\Route.kt checks\RouteTest.kt -d out; kotlin -cp out RouteTestKt
kotlinc app\src\main\java\uz\famillyapp\L.kt checks\LTest.kt -d out; kotlin -cp out LTestKt
python tools\i18n\check.py . --check
```

## Ma'lum cheklovlar

- Push faqat `google-services.json` bilan yig'ilgan ilovada va server kaliti qo'yilganda ishlaydi; unga qadar qoida o'zgarishi bola telefoniga 2 daqiqa ichida yetadi, SOS va topshirilgan vazifa bosh ekranda ko'rinadi. Google Play xizmatlari yo'q telefonda push bo'lmaydi.
- Kamera bilan sanash: chegaralar yasalgan nuqtalarda sinalgan (`checks/PoseTest.kt`, 37 holat: yuzma-yuz o'tirib-turish, ML Kit kabi ikkala qo'lni "aniq" ko'rsatgan yon ko'rinish, shovqinli kadrlar ham), haqiqiy telefonda va bolalarda sozlanadi. Kam yorug'likda va kiyim tanaga o'xshash rangda bo'lsa, nuqtalar yo'qolishi mumkin; unda "Kameraga ko'rining" chiqadi. ML Kit ilova hajmini taxminan 10 MB ga oshiradi.
- Ilova yopiq paytda Android joylashuvni soatiga bir necha martagina beradi; ba'zi telefonlar eski nuqtani qaytaradi.
- Yo'l faqat yugurishda yoziladi; oddiy yurishning yo'li yozilmaydi (u qadam va bo'ydan masofa sifatida hisoblanadi). Kaloriya taxminiy.
- Xarita OpenFreeMap'ning ochiq serveriga bog'liq (bepul, kafolatsiz). Server to'xtasa, uslub manzilini boshqa bepul serverga (masalan, o'zimiz o'rnatgan OpenFreeMap) almashtirish kifoya: `lib/Maps.kt`, `STYLE`. MapLibre ilova hajmini har protsessor uchun bir necha MB ga oshiradi.
- Google Play'ga chiqarishda "Joylashuv: har doim" uchun alohida ariza va video kerak.
- Ekran o'chiq paytda xizmat ilovalarni tekshirmaydi (batareya uchun), lekin tirik turadi. Ikki oynali rejimda faqat oxirgi tanlangan ilova ko'riladi.
- Telefon, sozlamalar va bosh ekran hech qachon yopilmaydi.
- Ikonkani xira qilish va ilovani umuman ochtirmaslik 2-bosqichda (o'z bosh ekranimiz yoki Device Owner).
- To'lov hali yo'q: Premium admin panelda beriladi.
- Ruscha va inglizcha tarjimani ona tilida so'zlashuvchi ko'rib chiqishi kerak (ayniqsa mashq ko'rsatmalari). Telefonning o'z oynalari (ruxsat so'rash, sozlamalar) telefon tilida chiqadi.
- Bog'cha: SMS faqat Eskiz ulanganda va o'qituvchiga yuboriladigan matn shablonlari Eskiz'da tasdiqlanganda ketadi. Dori haqidagi xabar ko'rilmaguncha, shoshilinch ishda qo'ng'iroq qilish kerak (shartlarda yozilgan).
- Sog'lom hayot: ba'zi telefonlarda (masalan, yangi Xiaomi) yaqinlik sensori haqiqiy emas va qo'ng'iroqdan tashqari sezmaydi; unda adjimaniya doirani bosib sanaladi. Cho'ntakdagi sanash sozlamalari telefonda sinalmagan. Ovozli tushuntirish yo'q (ko'p telefonlarda o'zbekcha ovoz yo'q): faqat signal. Google Play'da qadam va joylashuv ruxsatlari uchun "Health apps" e'loni to'ldiriladi.

## Tarix

| Versiya | Nima |
|---|---|
| 0.12.1 | Haqiqiy xarita, bepul va kalitsiz: Google xaritasi o'rniga MapLibre + OpenFreeMap (OpenStreetMap). Yurishdan oldin "siz shu yerdasiz", yurish paytida yo'l va xarita orqangizdan, natija va kunlar xaritada; ota-ona bolaning oxirgi joyini va kun davomidagi izini ilovaning o'zida xaritada ko'radi (SOS qizil). Joy nomlari ilova tilida |
| 0.12 | Uch til: o'zbekcha, ruscha, inglizcha (hamma ekran, bildirishnoma, xato matnlari; birinchi ekranda va sozlamalarda tanlanadi, bola telefonida ham). Bog'cha va maktab: uchinchi rol "Tarbiyachi yoki o'qituvchiniki" (bugungi kun, davomat, xabarlar, menyu, oshpaz ro'yxati, e'lonlar, guruh kodi, ikkinchi tarbiyachi), ota-ona tomonida bosh ekran va bola sahifasidan "Bog'cha va maktab" (tez xabarlar, doimiy eslatma, yozishma, SMS o'qituvchi); "Bog'cha va maktab" bildirishnoma kanali va sozlamasi; tarif qatorlari to'liq gaplar bilan |
| 0.11 | Yurish va yugurish to'g'irlandi: bitta "Boshlash" joylashuv ruxsatini, aniq joylashuvni va telefonda joylashuvni yoqishni (Android oynasi) navbat bilan so'raydi, rad etilgan ruxsat uchun sozlamalarga yo'l; Google fused joylashuvi (`lib/Gps.kt`), GPS isinishi va signal sifati; "Yurish" rejimi (yo'li xaritada, kaloriya yarim). Mashqlar 5 tadan 13 taga: hamla, tizzani baland ko'tarish, qorin pressi, ko'prikcha, engashib oyoq uchiga tegish, devor yonida o'tirish, arqon sakrash, bir oyoqda turish; hammasini kamera sanaydi (yangi qoidalar va 29 sinov), kamerasiz: sensor, taymer yoki ekranga bosib; yangi rasmlar. Ota-ona: bola sahifasida "Hozir yangilash" (push bo'lmasa ham 2 daqiqada keladi) |
| 0.10 | Yurish va yugurish: yugurish yo'li xaritada (jonli va natijada), har kilometr vaqti, kaloriya; bosh qismda yurdi, yugurdi, sarfladi; "Bugungi yo'lim", "Bugun batafsil", "Kunlar tarixi" (hafta, oy, yil); ota-ona bolaning bugungi yo'li va tarixini ko'radi, vazn va bo'yni kiritadi; kattaning vazni va bo'yi Shaxsiy ma'lumotlarda; Google xaritasi (kalit bilan) yoki o'zimiz chizgan yo'l; yangi ikonka `ic_run`, ranglar `map_ground`, `saffron_text` |
| 0.9.3 | Kamera bilan sanash asosiy usul: mashq ekranida o'zi tanlangan, matnlar "kamera ko'rib sanaydi"; sensor zaxira ("Kamerasiz"). O'tirib-turish telefonga yuzma-yuz turganda ham sanaladi (tos balandligi bo'yicha, tizza burchagi emas); yon tomondan yaqin qo'l chuqurlik bo'yicha tanlanadi; bir-ikki shovqinli kadr takrorlashni o'chirmaydi; kamera kadr tezligi telefonning o'z ro'yxatidan; sanoq paytida ilovadan chiqilsa qaytadan "Kameraga ko'rining"; katta raqam, ovoz o'chiq bo'lsa eslatma |
| 0.9.2 | Hajm: APK protsessor bo'yicha bo'lindi (arm64-v8a va 32-bit), sinov APK'sida mashina kodi siqilgan; release'da R8 |
| 0.9.1 | Sinov oilasi va sinov rejimida hisob almashtirish (ota-ona, buvi, bola bitta telefonda); buvi "Tekshirish" ni tugmalarsiz ko'radi |
| 0.9 | Kamera bilan mashq sanash (ML Kit, camera2) va to'g'ri bajarish maslahati; push (Firebase): ota-onaga bildirishnomalar, bola telefoniga darhol signal; mashq rasmlari qayta chizildi (`store/exercises.py`); kamera ruxsati manifestga qo'shilgani uchun bola vazifa rasmidan oldin ham kamera ruxsatini bir marta beradi (aks holda Android telefon kamera ilovasini ochmaydi) |
| 0.8 | Profil bo'limi (pastki menyuda 4-joy): shaxsiy ma'lumotlar va harf-belgi rangi, bildirishnomalar va tinch vaqt, Telegram hisobot, ko'rinish (tizim/yorug'/qorong'i) va til, yordam, maxfiylik siyosati va shartlar, ilova haqida, chiqish va hisobni o'chirish; Telegram, chiqish va hisobni o'chirish "Oila" dan ko'chdi. Hamma ikonkalar yangi, o'zimiz chizgan bitta to'plam (`store/icons.py`) |
| 0.7.1 | Telefondagi birinchi ko'rikdan keyingi tuzatishlar: bosh ekrandagi "Nima qila olasiz" plitkalari ko'rinmas edi (balandligi 1 piksel); "Vazifa berish" da beshinchi mashq (planka) va toq sondagi oxirgi tayyor vazifa ham shunday yashiringan edi; takrorlanish tugmalari ikki qatorga sinib kesilar edi (endi sig'magani keyingi qatorga o'tadi); pastki menyu sahifa ustida suzib, kartalar bilan qo'shilib ketar edi (endi yaxlit panel); qorong'i rejimda Premium va ulash kodi kartalaridagi ikkinchi darajali matn o'qilmas edi |
| 0.7 | Sog'lom hayot: qadam, 5 mashq (sanash va o'rgatish), yugurish, oila reytingi; ertalabki mashq vazifasi; bola qismida pastki menyu |
| 0.6 | Bosh ekran to'ldirildi: "Boshlash" qadamlari, "Nima qila olasiz" (olti amal), "Tez orada"; yangi ikonkalar |
| 0.5 | Sinov rejimi (bitta telefonda ikkala bo'lim, bir tegishda ulash), bitta `Ui.kt`, versiya bitta joyda, `versionCode` 2 |
| 0.4 | Ikki ilova bittaga birlashdi, rol tanlash, yangi ikonka |
| Ota-ona 0.3 | Hamma bo'limlar: pastki menyu, yangi bosh ekran, Vazifalar, kun davomidagi yo'l, tariflar, yordam |
| Ota-ona 0.2.1, bola 0.3.1 | Kirish ekrani qadamlarga bo'lindi, xato sababi ekranda, ripple, maydonlar, status bar rangi |
| Ota-ona 0.2, bola 0.3 | QR bilan ulash (`/p/<kod>` havolasi, `LinkActivity`) |
| Bola 0.2 | Vazifalar va rasm, ball va sovg'alar, SOS, joylashuv, ekran vaqti ota-onaga |
| Ota-ona 0.1, bola 0.1 | Birinchi versiyalar |
