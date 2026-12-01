# Ota-ona ilovasi (0.1)

Ota-ona telefonidagi ilova: oila, bolalar, telefon ulash, ekran vaqti va qoidalar, vazifalar va tekshirish, ball va sovg'alar, joylashuv, ogohlantirishlar. `tools\parent.ps1` qiladigan hamma narsa endi telefonda, tugmalar bilan.

Bola ilovasi kabi tashqi kutubxonasiz: faqat Android'ning o'zi (Kotlin, `HttpURLConnection`, `org.json`). Ilova nomi ("Birga ota-ona") va identifikatori (`uz.famillyapp.parent`) vaqtincha: Google Play'ga birinchi yuklashdan oldin yakuniysi qo'yiladi. Ranglar va shriftlar bola ilovasi bilan bir xil (dizayn v2).

## Ekranlar

| Ekran | Nima bor |
|---|---|
| Kirish | Telefon raqami va SMS kod. Birinchi kirishda ism so'raladi. Faqat +998 raqamlar |
| Bosh ekran | Oila va tarif, bolalar (telefon oxirgi aloqasi, ball), "Tekshirish kutmoqda" va yangi ogohlantirishlar kartasi. Har 30 soniyada yangilanadi. Bir nechta oilada bo'lsangiz (masalan buvi), tepada oilani almashtirish |
| Oila yo'q bo'lsa | Oila yaratish (birinchi bola bilan birga) yoki taklif kodi bilan qo'shilish. Bitta ota-ona bitta oila yaratadi |
| Bola | Telefon (model, oxirgi aloqa, uzish), bugungi ekran vaqti va eng ko'p ishlatilgan ilovalar, kunlik limit (-15/+15 daqiqa, cheklovsiz), "hozir qulflash" (30 daqiqa, 1 soat, 2 soat) va qulfni ochish, oxirgi joylashuv va "Xaritada ochish", bugungi vazifalar va holati, bolani o'chirish |
| Telefon ulash | 6 raqamli kod va qolgan vaqt. Bola telefoni kodni yozishi bilan shu yerda model chiqadi: "Tasdiqlash" yoki "Rad etish" |
| Vazifa berish | Tayyor vazifalar (bir bosishda) yoki o'zingiz yozasiz: ball, bonus daqiqa, takrorlanish (bir marta, har kuni, du-ju, haftada), rasm bilan yoki rasmsiz |
| Tekshirish | Topshirilgan vazifalar rasmi bilan. "Tasdiqlash" ball va bonus daqiqa beradi; "Qaytarish" izoh bilan, bola izohni ko'radi |
| Ball va sovg'alar | Hisob, sovg'alar va har birining chizig'i, "Berish", sovg'a qo'shish, qo'lda +5/+10/-5 yoki istalgan ball, ball tarixi |
| Ilovalar | Bola telefonidagi ilovalar: oddiy (limitga kiradi), yopiq, doim ochiq (limitga kirmaydi) |
| Ogohlantirishlar | SOS, jim qolgan telefon, o'chirilgan ruxsat, ilovani o'chirishga urinish. Ochilganda "ko'rildi" bo'ladi |
| Oila | Tarif chegaralari, kattalar va ularning roli, taklif kodi (ikkinchi ota-ona yoki buvi-bobo) va uni Telegram/SMS orqali yuborish, Telegram haftalik hisobot, chiqish, oiladan chiqish, hisobni o'chirish |

Buvi va bobo (kuzatuvchi) hamma narsani ko'radi, lekin tugmalar faqat ota-onada: limit, qulf, vazifa, ball, ilovalar va o'chirish ularga ko'rinmaydi.

## Ichida nima bor

| Fayl | Nima qiladi |
|---|---|
| `Api.kt` | Server bilan aloqa. Kirish tokeni 30 daqiqa yashaydi: eskirsa, o'zi yangisini oladi. Server rad etsagina (boshqa joyda chiqilgan, hisob o'chirilgan) kirish unutiladi; internet yo'qligida unutilmaydi |
| `Session.kt` | Kirish va tanlangan oila (ilovaning yopiq papkasida, zaxira nusxaga kirmaydi) |
| `Screen.kt` | Hamma ekranlar uchun umumiy: sarlavha va orqaga tugmasi, tarmoq ishi fon oqimida, "Yuklanmoqda", xato va "Qayta urinish", tanlov tugmalari, so'rov oynalari |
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
Copy-Item "$HOME\projects\famillyapp\android\parent\app\build\outputs\apk\debug\app-debug.apk" (Join-Path ([Environment]::GetFolderPath("Desktop")) "birga-ota-ona-0.1.apk")
```

APK ni Telegram'da Saved Messages'ga tashlang va o'z telefoningizda (ota-ona telefoni) ochib o'rnating. Bu ilovaga maxsus ruxsat kerak emas: faqat internet.

## 3. Birinchi sinov

1. Kirish: raqamingiz. SMS (Eskiz) ulanmaguncha kod server jurnalida turadi: `parent.ps1 login` dagi kabi ko'rasiz.
2. Bosh ekranda oilangiz va Amir chiqadi (oldin `parent.ps1` bilan yaratilgan).
3. Amir, keyin "Telefon ulash". Kodni **avval** bola telefonidagi ilovaga yozing va "Ulash"ni bosing. Bir necha soniyada shu ekranda telefon modeli chiqadi: "Tasdiqlash".
4. Bola ekranida limit va qulfni sinang: bola telefoniga 2 daqiqa ichida yetadi (bola ilovasi ochilsa, darhol).
5. "Vazifa berish", telefonda topshiring, bosh ekranda "Tekshirish kutmoqda" chiqadi.

`tools\parent.ps1` qoladi: kompyuterdan tez tekshirish uchun qulay.

## Ma'lum cheklovlar

- Push (Firebase) hali ulanmagan: SOS va topshirilgan vazifa haqida bildirishnoma kelmaydi. Ilovani ochganda bosh ekranda ko'rinadi va ochiq turganda har 30 soniyada yangilanadi. Telegram'ga hozircha faqat haftalik hisobot keladi.
- Xarita ilovaning ichida emas: "Xaritada ochish" telefondagi xarita ilovasini (Google Maps, Yandex) ochadi. Kun davomidagi yo'l (`locations`) keyingi versiyada.
- To'lov (Premium sotib olish) hali yo'q: hozircha admin panelda beriladi.
- Faqat yorug' rejim dizayni chizilgan; telefon qorong'i rejimda bo'lsa, bola ilovasidagi qorong'i ranglar ishlatiladi.
- Til hozircha faqat o'zbekcha.
