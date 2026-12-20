package uz.famillyapp.child

import uz.famillyapp.tr

import uz.famillyapp.BaseActivity
import uz.famillyapp.R
import uz.famillyapp.Ui

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.Toast

/**
 * The permissions the protection needs, each with the reason for it and a button that opens the
 * right settings page. Required ones first; the phone maker's own "autostart" settings last.
 */
class SetupActivity : BaseActivity() {

    companion object {
        /** Opened from the home screen to look the permissions over, not as a step of the first start. */
        const val EXTRA_REVIEW = "review"

        /** Which version of this screen the child went through (see MainActivity.SETUP_VERSION). */
        const val EXTRA_VERSION = "version"

        private const val ASK_NOTIFICATIONS = 1
        private const val ASK_LOCATION = 2
        private const val ASK_LOCATION_ALWAYS = 3
        private const val ASK_STEPS = 4
    }

    private lateinit var rows: LinearLayout
    private var askedForNotifications = false
    private var askedForLocation = false
    private var askedForLocationAlways = false
    private var askedForSteps = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val page = Ui.page(this)
        page.addView(Ui.label(this, tr("Ruxsatlar"), 24f, heading = true))
        page.addView(Ui.gap(this, 10))
        page.addView(Ui.label(this, tr("Himoya ishlashi uchun quyidagi ruxsatlar kerak. Har birini yoqib, shu ekranga qayting."), 16f, R.color.text_second))
        page.addView(Ui.gap(this, 16))

        if (Permissions.installedFromFile(this)) {
            val hint = Ui.card(this, R.color.saffron_tint)
            hint.addView(Ui.label(this, tr("«Cheklangan sozlama» degan oyna chiqsa"), 16f, weight = 600))
            hint.addView(Ui.gap(this, 6))
            hint.addView(Ui.label(this, tr("Ilova Play Marketdan oʻrnatilmagani uchun telefon bu ruxsatlarni toʻsishi mumkin. Ilova sahifasini oching, yuqori oʻngdagi uch nuqtani bosing va «Cheklangan sozlamalarga ruxsat berish»ni tanlang. Keyin ruxsatni qayta yoqing."), 14f))
            hint.addView(Ui.gap(this, 12))
            hint.addView(Ui.button(this, tr("Ilova sahifasini ochish"), primary = false) {
                open(Permissions.appDetailsScreen(this))
            })
            page.addView(hint)
            page.addView(Ui.gap(this, 12))
        }

        rows = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        page.addView(rows)
        page.addView(Ui.gap(this, 8))
        page.addView(Ui.button(this, tr("Davom etish")) { onContinue() })
        if (uz.famillyapp.Dev.on(this)) {
            // The home screen of the child part opens only with the required permissions on: a
            // developer who is not giving them now must still be able to leave this part.
            page.addView(Ui.gap(this, 10))
            page.addView(Ui.button(this, tr("Sinov rejimi: kim boʻlib koʻrish"), primary = false) { uz.famillyapp.Dev.open(this) })
        }
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        refresh()
    }

    private fun refresh() {
        rows.removeAllViews()
        row(tr("Foydalanish maʼlumoti"), tr("Qaysi ilova ochiqligini bilish va ekran vaqtini sanash uchun."), Permissions.hasUsageAccess(this), required = true) {
            open(Permissions.usageAccessScreen())
        }
        row(tr("Boshqa ilovalar ustida koʻrsatish"), tr("Yopiq ilova ustidan toʻsiq oynasini chiqarish uchun."), Permissions.hasOverlay(this), required = true) {
            open(Permissions.overlayScreen(this))
        }
        row(tr("Bildirishnomalar"), tr("Himoya yoqilgani doim koʻrinib turishi uchun."), Permissions.hasNotifications(this), required = true) {
            // Android shows its own question once or twice; after that only the settings page can turn them on.
            if (Build.VERSION.SDK_INT >= 33 && !askedForNotifications) {
                askedForNotifications = true
                requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), ASK_NOTIFICATIONS)
            } else {
                open(Permissions.notificationScreen(this))
            }
        }
        // Location: first "while using the app", then (Android 10 and newer) "all the time", which Android
        // only lets an app ask for once the first one is given.
        val located = Places.allowed(this)
        val locationWhy = if (located && !Places.switchedOn(this)) tr("Telefonda joylashuv (GPS) oʻchiq. Uni tezkor sozlamalardan yoqing.") else tr("Ota-onang qayerdaligingni koʻrishi va SOS bosganingda seni topishi uchun.")
        row(tr("Joylashuv"), locationWhy, located, required = false) {
            if (!askedForLocation) {
                askedForLocation = true
                requestPermissions(
                    arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION),
                    ASK_LOCATION,
                )
            } else {
                open(Permissions.appDetailsScreen(this))
            }
        }
        if (Build.VERSION.SDK_INT >= 29) {
            row(tr("Joylashuv: har doim"), tr("Ilova yopiq paytda ham har 10 daqiqada joylashuv yuborilishi uchun. Ochilgan sahifada «Har doim ruxsat berish»ni tanlang."), Places.allowedAlways(this), required = false) {
                when {
                    !located -> Toast.makeText(this, tr("Avval yuqoridagi «Joylashuv»ni yoqing"), Toast.LENGTH_LONG).show()
                    !askedForLocationAlways -> {
                        askedForLocationAlways = true
                        requestPermissions(arrayOf(Manifest.permission.ACCESS_BACKGROUND_LOCATION), ASK_LOCATION_ALWAYS)
                    }
                    else -> open(Permissions.appDetailsScreen(this))
                }
            }
        }
        // Sogʻlom hayot: Android 10 and newer ask before an app may read the step counter.
        if (Build.VERSION.SDK_INT >= 29 && uz.famillyapp.health.Steps.available(this)) {
            row(tr("Qadamlarni sanash"), tr("Sogʻlom hayot uchun: telefon bugun necha qadam yurganingni sanaydi, ota-onang va oilang koʻradi."), uz.famillyapp.health.Steps.allowed(this), required = false) {
                if (!askedForSteps) {
                    askedForSteps = true
                    requestPermissions(arrayOf(Manifest.permission.ACTIVITY_RECOGNITION), ASK_STEPS)
                } else {
                    open(Permissions.appDetailsScreen(this))
                }
            }
        }
        row(tr("Batareya cheklovisiz ishlash"), tr("Telefon ilovani fonda oʻchirib qoʻymasligi uchun. Ochilgan roʻyxatda Birga'ni toping va «Cheklanmasin» (yoki «Optimallashtirilmasin»)ni tanlang."), Permissions.ignoresBatteryLimits(this), required = false) {
            open(Permissions.batteryScreen(this))
        }
        row(tr("Avtoishga tushirish"), tr("Telefon qayta yoqilganda himoya oʻzi ishga tushishi uchun. Xiaomi, Tecno, Oppo, Vivo va Huawei telefonlarida kerak."), null, required = false) {
            open(Permissions.autostartScreen(this))
        }
        if (Permissions.isXiaomi()) {
            row(tr("Fonda oyna ochish (Xiaomi)"), tr("«Boshqa ruxsatlar» ichida «Fonda ishlayotganda qalqib chiquvchi oynalarni koʻrsatish»ni yoqing."), null, required = false) {
                open(Permissions.xiaomiOtherPermissions(this))
            }
        }
        // The service can run as soon as the two it cannot do without are on.
        if (Store.status(this) == Store.ACTIVE && Permissions.ready(this) && !GuardService.isRunning) {
            GuardService.start(this, "permissions granted")
        }
    }

    /** [granted] null = the phone cannot tell us, so the row only offers to open the page. */
    private fun row(title: String, why: String, granted: Boolean?, required: Boolean, onOpen: () -> Unit) {
        val card = Ui.card(this)
        val state = when {
            granted == true -> tr("Yoqilgan")
            required -> tr("Shart")
            else -> tr("Tavsiya etiladi")
        }
        val stateColor = when {
            granted == true -> R.color.teal
            required -> R.color.danger
            else -> R.color.text_second
        }
        card.addView(Ui.label(this, state, 12f, stateColor, weight = 600))
        card.addView(Ui.label(this, title, 17f, weight = 600))
        card.addView(Ui.label(this, why, 14f, R.color.text_second))
        if (granted != true) {
            card.addView(Ui.gap(this, 12))
            val label = if (granted == null) tr("Ochish") else tr("Yoqish")
            card.addView(Ui.button(this, label, primary = granted == false && required) { onOpen() })
        }
        rows.addView(card)
        rows.addView(Ui.gap(this, 10))
    }

    private fun onContinue() {
        if (!Permissions.complete(this)) {
            Toast.makeText(this, tr("Avval «Shart» deb belgilangan ruxsatlarni yoqing"), Toast.LENGTH_LONG).apply {
                setGravity(Gravity.CENTER, 0, 0)
            }.show()
            return
        }
        Store.setFlag(this, Store.SETUP_SEEN, true)
        val version = intent.getLongExtra(EXTRA_VERSION, 0L)
        if (version > Store.getLong(this, Store.SETUP_VERSION)) Store.setLong(this, Store.SETUP_VERSION, version)
        if (!intent.getBooleanExtra(EXTRA_REVIEW, false)) startActivity(Intent(this, MainActivity::class.java))
        finish()
    }

    private fun open(intent: Intent) {
        try {
            startActivity(intent)
        } catch (e: Exception) {
            try {
                startActivity(Permissions.appDetailsScreen(this))
            } catch (ignored: Exception) {
                Toast.makeText(this, tr("Bu telefonda bunday sozlama topilmadi"), Toast.LENGTH_LONG).show()
            }
        }
    }
}
