package uz.famillyapp.parent

import uz.famillyapp.BaseActivity
import uz.famillyapp.R
import uz.famillyapp.Ui
import uz.famillyapp.tr

import android.app.AlertDialog
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/**
 * The lock screen of the adults' part (AppLock): four dots and a keypad, as on a phone's own lock
 * screen. Three ways it is opened ([EXTRA_MODE]):
 * - [OPEN]: the app came to the front locked: the code, or the fingerprint. Back leaves the app.
 * - [MAKE]: no code on this phone yet (the first time after a sign-in): the new code, twice.
 * - [CHANGE]: from Profil: the old code, then the new one twice.
 * "Kodni unutdingizmi?" signs out: a new sign-in by SMS, then a new code.
 */
class PinActivity : BaseActivity() {
    companion object {
        const val EXTRA_MODE = "mode"
        const val OPEN = "open"
        const val MAKE = "make"
        const val CHANGE = "change"

        /** When the lock was last asked for: two screens resuming at once open it once. */
        private var askedAt = 0L

        /**
         * The lock in front of [activity]. A lock screen already in the app's task (sent to the
         * background with Back) is brought to the front, never left behind a screen.
         */
        fun ask(activity: android.app.Activity) {
            val now = android.os.SystemClock.elapsedRealtime()
            if (now - askedAt < 700) return
            askedAt = now
            val mode = if (AppLock.isSet(activity)) OPEN else MAKE
            activity.startActivity(
                Intent(activity, PinActivity::class.java).putExtra(EXTRA_MODE, mode).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT),
            )
            @Suppress("DEPRECATION")
            activity.overridePendingTransition(0, 0)
        }
    }

    private val handler = Handler(Looper.getMainLooper())
    private var mode = OPEN

    /** Where the screen is: the old code (CHANGE), the new one, the new one again. */
    private var step = 0
    private var typed = ""
    private var first = ""

    private lateinit var heading: TextView
    private lateinit var line: TextView
    private lateinit var dots: List<View>

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        mode = intent.getStringExtra(EXTRA_MODE) ?: OPEN
        step = if (mode == CHANGE) 0 else 1
        draw()
        if (Build.VERSION.SDK_INT >= 33) {
            onBackInvokedDispatcher.registerOnBackInvokedCallback(android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT) { back() }
        }
    }

    /** The fingerprint window opens by itself once per lock screen; after that, from its key. */
    private var fingerprintAsked = false

    override fun onResume() {
        super.onResume()
        if (mode == OPEN && !fingerprintAsked) {
            fingerprintAsked = true
            handler.postDelayed({ fingerprint() }, 250)
        }
        tick()
    }

    override fun onPause() {
        handler.removeCallbacksAndMessages(null)
        super.onPause()
    }

    @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
    override fun onBackPressed() = back()

    /** Locked: Back leaves the app (the screens behind stay locked). Making or changing: Back cancels. */
    private fun back() {
        when (mode) {
            CHANGE -> finish()
            else -> moveTaskToBack(true)
        }
    }

    private fun draw() {
        val page = Ui.page(this)
        page.gravity = Gravity.CENTER_HORIZONTAL
        page.addView(Ui.gap(this, 36))
        page.addView(ImageView(this).apply {
            setImageResource(R.drawable.ic_lock)
            imageTintList = ColorStateList.valueOf(getColor(R.color.brand_text))
            val inset = Ui.dp(this@PinActivity, 14)
            setPadding(inset, inset, inset, inset)
            background = Ui.rounded(this@PinActivity, R.color.brand_tint, 20)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }, LinearLayout.LayoutParams(Ui.dp(this, 64), Ui.dp(this, 64)))
        page.addView(Ui.gap(this, 18))
        heading = Ui.label(this, "", 22f, heading = true).apply { gravity = Gravity.CENTER }
        page.addView(heading)
        page.addView(Ui.gap(this, 6))
        line = Ui.label(this, "", 15f, R.color.text_second).apply {
            gravity = Gravity.CENTER
            minLines = 2
        }
        page.addView(line)
        page.addView(Ui.gap(this, 22))

        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        dots = (0 until AppLock.LENGTH).map {
            View(this).also { dot ->
                row.addView(dot, LinearLayout.LayoutParams(Ui.dp(this, 16), Ui.dp(this, 16)).apply {
                    leftMargin = Ui.dp(this@PinActivity, 10)
                    rightMargin = Ui.dp(this@PinActivity, 10)
                })
            }
        }
        page.addView(row)
        page.addView(Ui.gap(this, 30))

        // The keypad: 1–9, then the fingerprint (or nothing), 0 and the delete key.
        val keys = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "finger", "0", "back")
        for (chunk in keys.chunked(3)) {
            val keyRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
            }
            for (key in chunk) keyRow.addView(key(key), LinearLayout.LayoutParams(Ui.dp(this, 72), Ui.dp(this, 72)).apply {
                leftMargin = Ui.dp(this@PinActivity, 14)
                rightMargin = Ui.dp(this@PinActivity, 14)
            })
            page.addView(keyRow, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 72)).apply {
                bottomMargin = Ui.dp(this@PinActivity, 14)
            })
        }
        if (mode == OPEN) {
            page.addView(Ui.gap(this, 12))
            page.addView(Ui.label(this, tr("Kodni unutdingizmi?"), 15f, R.color.brand_text, weight = 600).apply {
                gravity = Gravity.CENTER
                minHeight = Ui.dp(this@PinActivity, 44)
                setPadding(Ui.dp(this@PinActivity, 16), 0, Ui.dp(this@PinActivity, 16), 0)
                Ui.tap(this, 12) { forgot() }
            }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        }
        words()
        drawDots()
    }

    private fun key(key: String): View {
        val round = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(getColor(R.color.card))
        }
        return when (key) {
            "finger", "back" -> ImageView(this).apply {
                val shown = key == "back" || canUseFingerprint()
                setImageResource(if (key == "back") R.drawable.ic_back else R.drawable.ic_finger)
                imageTintList = ColorStateList.valueOf(getColor(R.color.text))
                scaleType = ImageView.ScaleType.CENTER
                visibility = if (shown) View.VISIBLE else View.INVISIBLE
                contentDescription = if (key == "back") tr("Oxirgi raqamni oʻchirish") else tr("Barmoq izi bilan ochish")
                if (shown) Ui.tap(this, 38) { if (key == "back") erase() else fingerprint() }
            }
            // The round key is a frame with the digit in its middle: the circle keeps its shape
            // whatever the font's line height is.
            else -> android.widget.FrameLayout(this).apply {
                background = round
                contentDescription = key
                addView(Ui.label(this@PinActivity, key, 28f, heading = true).apply {
                    gravity = Gravity.CENTER
                    includeFontPadding = false
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                }, android.widget.FrameLayout.LayoutParams(
                    android.widget.FrameLayout.LayoutParams.WRAP_CONTENT,
                    android.widget.FrameLayout.LayoutParams.WRAP_CONTENT,
                    Gravity.CENTER,
                ))
                Ui.tap(this, 38) { digit(key) }
            }
        }
    }

    private fun words() {
        heading.text = when {
            mode == CHANGE && step == 0 -> tr("Hozirgi kodni kiriting")
            step == 1 && mode == OPEN -> tr("Birga kodini kiriting")
            step == 1 -> tr("Ilova uchun kod oʻylab toping")
            else -> tr("Kodni yana bir bor kiriting")
        }
        line.setTextColor(getColor(R.color.text_second))
        line.text = when {
            mode == OPEN -> tr("Bola sizning telefoningizdan qoidalarni oʻzgartira olmasligi uchun.")
            step == 1 -> tr("4 raqam. Ilova har ochilganda soʻraladi, bolangiz bilmasin.")
            step == 2 -> tr("Adashmaslik uchun.")
            else -> ""
        }
    }

    private fun drawDots() {
        for ((i, dot) in dots.withIndex()) {
            dot.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                if (i < typed.length) setColor(getColor(R.color.brand)) else setStroke(Ui.dp(this@PinActivity, 2), getColor(R.color.text_second))
            }
        }
    }

    private fun problem(text: String) {
        line.setTextColor(getColor(R.color.danger))
        line.text = text
        window.decorView.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
    }

    /** After too many wrong codes the keypad waits; the line counts the seconds down. */
    private fun tick() {
        if (mode == MAKE || (mode == CHANGE && step > 0)) return
        val wait = AppLock.waitMs(this)
        if (wait <= 0) return
        problem(tr("Koʻp marta notoʻgʻri. {0} soniyadan keyin qayta urining.", (wait + 999) / 1000))
        handler.postDelayed({ if (AppLock.waitMs(this) > 0) tick() else words() }, 1000)
    }

    private fun digit(key: String) {
        if (typed.length >= AppLock.LENGTH) return
        if ((mode == OPEN || step == 0) && AppLock.waitMs(this) > 0) {
            tick()
            return
        }
        typed += key
        drawDots()
        if (typed.length == AppLock.LENGTH) handler.postDelayed({ done() }, 120)
    }

    private fun erase() {
        if (typed.isEmpty()) return
        typed = typed.dropLast(1)
        drawDots()
    }

    private fun done() {
        val code = typed
        typed = ""
        when {
            mode == OPEN || (mode == CHANGE && step == 0) -> {
                if (AppLock.check(this, code)) {
                    if (mode == OPEN) unlocked() else {
                        step = 1
                        words()
                    }
                } else {
                    problem(if (AppLock.waitMs(this) > 0) tr("Koʻp marta notoʻgʻri.") else tr("Kod notoʻgʻri. Qayta urining."))
                    tick()
                }
            }
            step == 1 -> {
                if (code.toSet().size == 1 || code == "1234" || code == "0123" || code == "4321") {
                    problem(tr("Bu kodni topish oson ({0}). Boshqasini tanlang.", code))
                } else {
                    first = code
                    step = 2
                    words()
                }
            }
            else -> {
                if (code == first) {
                    AppLock.set(this, code)
                    android.widget.Toast.makeText(this, tr("Kod saqlandi"), android.widget.Toast.LENGTH_SHORT).show()
                    unlocked()
                } else {
                    first = ""
                    step = 1
                    words()
                    problem(tr("Kodlar mos kelmadi. Boshidan kiriting."))
                }
            }
        }
        drawDots()
    }

    private fun unlocked() {
        AppLock.opened()
        uz.famillyapp.Dev.markParentUnlocked(this)
        finish()
        @Suppress("DEPRECATION")
        overridePendingTransition(0, android.R.anim.fade_out)
    }

    private fun canUseFingerprint(): Boolean {
        if (mode != OPEN || Build.VERSION.SDK_INT < 30 || !AppLock.biometric(this)) return false
        val manager = getSystemService(android.hardware.biometrics.BiometricManager::class.java) ?: return false
        return manager.canAuthenticate(android.hardware.biometrics.BiometricManager.Authenticators.BIOMETRIC_WEAK) ==
            android.hardware.biometrics.BiometricManager.BIOMETRIC_SUCCESS
    }

    /** The phone's own fingerprint (or face) window; the code stays as the other way. */
    private fun fingerprint() {
        if (!canUseFingerprint() || AppLock.waitMs(this) > 0 || isFinishing) return
        if (Build.VERSION.SDK_INT < 30) return
        val prompt = android.hardware.biometrics.BiometricPrompt.Builder(this)
            .setTitle(tr("Birga'ni ochish"))
            .setAllowedAuthenticators(android.hardware.biometrics.BiometricManager.Authenticators.BIOMETRIC_WEAK)
            .setNegativeButton(tr("Kod bilan"), mainExecutor) { _, _ -> }
            .build()
        prompt.authenticate(android.os.CancellationSignal(), mainExecutor, object : android.hardware.biometrics.BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: android.hardware.biometrics.BiometricPrompt.AuthenticationResult) {
                unlocked()
            }
        })
    }

    /** A forgotten code: out of this account on this phone; a sign-in by SMS, then a new code. */
    private fun forgot() {
        uz.famillyapp.Ask(this)
            .setMessage(tr("Kodni tiklash uchun telefon raqamingiz bilan SMS orqali qayta kirasiz, keyin yangi kod oʻylab topasiz."))
            .setPositiveButton(tr("Qayta kirish")) { _, _ ->
                // This sign-in ends on the server first (its pushes stop coming to this phone),
                // then on the phone.
                val app = applicationContext
                Thread {
                    Api.call(app, "POST", "auth/logout/")
                    runOnUiThread {
                        AppLock.forget(app)
                        Session.signOut(app)
                        startActivity(Intent(app, LoginActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
                        finish()
                    }
                }.start()
            }
            .setNegativeButton(tr("Bekor qilish"), null)
            .show()
    }
}
