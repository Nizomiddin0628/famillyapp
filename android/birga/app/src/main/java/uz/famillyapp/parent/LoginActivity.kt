package uz.famillyapp.parent

import uz.famillyapp.tr

import uz.famillyapp.R
import uz.famillyapp.Ui

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import org.json.JSONObject

/**
 * Sign-in in three steps on one screen: the phone number, the 6-digit code, and (for a new
 * account only) the name. Every problem is written under the step it belongs to, with the reason.
 */
class LoginActivity : Screen() {
    companion object {
        /** A number to show in the first step already (+998 and nine digits). */
        const val EXTRA_PHONE = "phone"
    }

    private val handler = Handler(Looper.getMainLooper())

    private lateinit var phoneCard: LinearLayout
    private lateinit var phone: EditText
    private lateinit var phoneProblem: Problem
    private lateinit var send: TextView

    private lateinit var codeCard: LinearLayout
    private lateinit var sentLine: TextView
    private lateinit var code: EditText
    private lateinit var codeProblem: Problem
    private lateinit var enter: TextView
    private lateinit var resend: TextView

    private lateinit var nameCard: LinearLayout
    private lateinit var name: EditText
    private lateinit var nameProblem: Problem
    private lateinit var save: TextView

    private var busy = false
    private var formatting = false

    /** The number the last code went to: the code is checked against it. */
    private var sentTo = ""

    /** When another code may be asked for (SystemClock.elapsedRealtime). */
    private var resendAt = 0L

    private val ticker = object : Runnable {
        override fun run() {
            drawResend()
            if (resendAt > SystemClock.elapsedRealtime()) handler.postDelayed(this, 1_000L)
        }
    }

    /** A problem under a step: what happened in words, and the technical reason in small print. */
    private class Problem(val box: LinearLayout, val words: TextView, val detail: TextView) {
        fun show(text: String, technical: String = "") {
            words.text = text
            detail.text = technical
            detail.visibility = if (technical.isEmpty()) View.GONE else View.VISIBLE
            box.visibility = View.VISIBLE
        }

        fun hide() {
            box.visibility = View.GONE
        }
    }

    override fun needsSignIn() = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        gap(12)
        page.addView(ImageView(this).apply {
            setImageResource(R.drawable.ic_logo)
            contentDescription = tr("Birga")
        }, LinearLayout.LayoutParams(Ui.dp(this, 72), Ui.dp(this, 72)))
        gap(16)
        page.addView(Ui.label(this, tr("Xush kelibsiz!"), 26f, heading = true, weight = 700))
        gap(6)
        page.addView(text(tr("Telefon raqamingiz bilan kiring: SMS orqali kod keladi, parol kerak emas."), 16f, R.color.text_second))
        gap(24)

        // --- Step 1: the phone number ---
        phoneCard = Ui.card(this, radiusDp = 20)
        phoneCard.addView(text(tr("Telefon raqami"), 14f, R.color.text_second, 600))
        phoneCard.addView(Ui.gap(this, 6))
        // +998 stands beside the field, not inside it: nothing to delete by mistake or to type in front of.
        val prefix = Ui.label(this, "+998", 17f, R.color.text, weight = 600).apply {
            gravity = Gravity.CENTER
            background = Ui.rounded(this@LoginActivity, R.color.bg, 14)
            setPadding(Ui.dp(this@LoginActivity, 14), 0, Ui.dp(this@LoginActivity, 14), 0)
        }
        phone = field("90 123 45 67", kind = Kind.PHONE).apply {
            contentDescription = tr("Telefon raqami, +998 dan keyingi 9 ta raqam")
            imeOptions = EditorInfo.IME_ACTION_DONE
            setOnEditorActionListener { _, action, _ -> if (action == EditorInfo.IME_ACTION_DONE) requestCode().let { true } else false }
            addTextChangedListener(phoneFormatter())
        }
        val number = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        number.addView(prefix, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.MATCH_PARENT))
        number.addView(View(this), LinearLayout.LayoutParams(Ui.dp(this, 8), 1))
        number.addView(phone, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        phoneCard.addView(number)
        phoneProblem = problem(phoneCard)
        phoneCard.addView(Ui.gap(this, 16))
        send = Ui.button(this, tr("Kod olish")) { requestCode() }
        phoneCard.addView(send)
        phoneCard.addView(Ui.gap(this, 8))
        // Chosen "Ota-onaniki" on the child's phone by mistake: to the child part.
        phoneCard.addView(text(tr("Bu bolaning telefonimi? Bola sifatida ulash"), 14f, R.color.brand_text, 600).apply {
            gravity = Gravity.CENTER
            minHeight = Ui.dp(this@LoginActivity, 44)
            Ui.tap(this, 12) { uz.famillyapp.Role.switchTo(this@LoginActivity, uz.famillyapp.Role.CHILD) }
        })
        page.addView(phoneCard)
        gap(14)

        // --- Step 2: the code ---
        codeCard = Ui.card(this, radiusDp = 20).apply { visibility = View.GONE }
        codeCard.addView(Ui.label(this, tr("Kodni yozing"), 20f, heading = true))
        codeCard.addView(Ui.gap(this, 4))
        sentLine = text("", 14f, R.color.text_second)
        codeCard.addView(sentLine)
        codeCard.addView(Ui.gap(this, 4))
        codeCard.addView(text(tr("Raqamni oʻzgartirish"), 14f, R.color.brand_text, 600).apply {
            minHeight = Ui.dp(this@LoginActivity, 40)
            gravity = Gravity.CENTER_VERTICAL
            Ui.tap(this, 8) { backToPhone() }
        })
        codeCard.addView(Ui.gap(this, 8))
        code = field("000000", kind = Kind.CODE).apply {
            textSize = 28f
            letterSpacing = 0.35f
            gravity = Gravity.CENTER
            typeface = Ui.typeface(this@LoginActivity, true, 600)
            contentDescription = tr("SMS dagi 6 raqamli kod")
            imeOptions = EditorInfo.IME_ACTION_DONE
            setOnEditorActionListener { _, action, _ -> if (action == EditorInfo.IME_ACTION_DONE) verify().let { true } else false }
            // All six digits typed (or filled in from the SMS): checked at once, no extra tap.
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                override fun afterTextChanged(s: Editable) {
                    codeProblem.hide()
                    if (s.length == 6 && s.all { it in '0'..'9' }) verify()
                }
            })
        }
        codeCard.addView(code)
        codeProblem = problem(codeCard)
        codeCard.addView(Ui.gap(this, 16))
        enter = Ui.button(this, tr("Kirish")) { verify() }
        codeCard.addView(enter)
        codeCard.addView(Ui.gap(this, 8))
        resend = text("", 15f, R.color.brand_text, 600).apply {
            gravity = Gravity.CENTER
            minHeight = Ui.dp(this@LoginActivity, 44)
            Ui.tap(this, 12) { requestCode() }
        }
        codeCard.addView(resend)
        codeCard.addView(text(tr("Kod 5 daqiqa amal qiladi."), 13f, R.color.text_second).apply { gravity = Gravity.CENTER })
        if (uz.famillyapp.Dev.debugBuild(this)) {
            // Until the SMS service is connected no SMS comes: say so instead of leaving the developer waiting.
            codeCard.addView(Ui.gap(this, 8))
            codeCard.addView(text(tr("Sinov uchun yigʻilgan ilova: SMS xizmati ulanmaguncha kod kelmaydi. Sinov raqamining doimiy kodini yozing (serverda set-test-code.sh bilan qoʻyiladi)."), 12f, R.color.text_second).apply {
                gravity = Gravity.CENTER
            })
        }
        page.addView(codeCard)

        // --- Step 3: the name, for a new account ---
        nameCard = Ui.card(this, radiusDp = 20).apply { visibility = View.GONE }
        nameCard.addView(Ui.label(this, tr("Sizni qanday chaqiraylik?"), 20f, heading = true))
        nameCard.addView(Ui.gap(this, 4))
        nameCard.addView(text(tr("Ismingizni oilangizdagi boshqa kattalar va bolangiz koʻradi."), 14f, R.color.text_second))
        nameCard.addView(Ui.gap(this, 14))
        name = field(tr("Masalan, Dilnoza"), kind = Kind.NAME).apply {
            imeOptions = EditorInfo.IME_ACTION_DONE
            setOnEditorActionListener { _, action, _ -> if (action == EditorInfo.IME_ACTION_DONE) saveName().let { true } else false }
        }
        nameCard.addView(name)
        nameProblem = problem(nameCard)
        nameCard.addView(Ui.gap(this, 16))
        save = Ui.button(this, tr("Davom etish")) { saveName() }
        nameCard.addView(save)
        nameCard.addView(text(tr("Keyinroq"), 15f, R.color.brand_text, 600).apply {
            gravity = Gravity.CENTER
            minHeight = Ui.dp(this@LoginActivity, 44)
            Ui.tap(this, 12) { home() }
        })
        page.addView(nameCard)

        // The developer's account switch (Dev.kt) opens this screen with the number already in.
        intent.getStringExtra(EXTRA_PHONE)?.let { phone.setText(digits(it)) }
        phone.requestFocus()
    }

    override fun onDestroy() {
        handler.removeCallbacks(ticker)
        super.onDestroy()
    }

    private fun problem(card: LinearLayout): Problem {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            setPadding(0, Ui.dp(this@LoginActivity, 10), 0, 0)
        }
        val words = text("", 14f, R.color.danger, 600).apply { accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE }
        val detail = text("", 12f, R.color.text_second)
        box.addView(words)
        box.addView(detail)
        card.addView(box)
        return Problem(box, words, detail)
    }

    // --- The phone number ---------------------------------------------------------------------

    /** The nine digits after +998, from whatever was typed or pasted (with or without 998, spaces, dashes). */
    private fun digits(text: String): String {
        var digits = text.filter { it in '0'..'9' }
        if (digits.length >= 12 && digits.startsWith("998")) digits = digits.drop(3)
        return digits.take(9)
    }

    /** 901234567 as "90 123 45 67", the way Uzbek numbers are written. */
    private fun grouped(digits: String): String = buildString {
        for ((i, c) in digits.withIndex()) {
            if (i == 2 || i == 5 || i == 7) append(' ')
            append(c)
        }
    }

    private fun phoneFormatter() = object : TextWatcher {
        override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
        override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
        override fun afterTextChanged(s: Editable) {
            if (formatting) return
            phoneProblem.hide()
            val shown = grouped(digits(s.toString()))
            if (shown == s.toString()) return
            formatting = true
            s.replace(0, s.length, shown)
            formatting = false
            phone.setSelection(phone.text.length)
        }
    }

    private fun number(): String? {
        val digits = digits(phone.text.toString())
        return if (digits.length == 9) "+998$digits" else null
    }

    private fun requestCode() {
        if (busy) return
        val number = number()
        if (number == null) {
            backToPhone()
            phoneProblem.show(tr("Raqamni toʻliq yozing: +998 dan keyin 9 ta raqam, masalan 90 123 45 67."))
            return
        }
        // The same number while its code is still fresh: back to that code, no new SMS.
        if (number == sentTo && resendAt > SystemClock.elapsedRealtime()) {
            showCodeStep()
            return
        }
        busy = true
        phoneProblem.hide()
        codeProblem.hide()
        Ui.busy(send, true, tr("Yuborilmoqda…"))
        resend.text = tr("Yuborilmoqda…")
        work({ Api.call(this, "POST", "auth/code/", JSONObject().put("phone", number), auth = false) }) { reply ->
            busy = false
            Ui.busy(send, false, tr("Kod olish"))
            if (!reply.ok) {
                val shown = codeCard.visibility == View.VISIBLE && number == sentTo
                if (reply.code == "code_requested_too_soon" && shown) {
                    waitForResend(reply.obj?.optInt("retry_after") ?: 60)
                    return@work
                }
                drawResend()
                (if (shown) codeProblem else phoneProblem).show(Texts.problem(reply), Texts.detail(reply))
                return@work
            }
            sentTo = number
            showCodeStep()
            waitForResend(reply.obj?.optInt("resend_in") ?: 60)
        }
    }

    private fun showCodeStep() {
        phone.isEnabled = false
        phone.alpha = 0.6f
        send.visibility = View.GONE
        sentLine.text = tr("Kod {0} raqamiga SMS bilan yuborildi.", grouped(sentTo.removePrefix("+998")).let { "+998 $it" })
        code.setText("")
        codeCard.visibility = View.VISIBLE
        focus(code)
        codeCard.post { (page.parent as? ScrollView)?.smoothScrollTo(0, codeCard.top) }
    }

    private fun backToPhone() {
        handler.removeCallbacks(ticker)
        codeCard.visibility = View.GONE
        nameCard.visibility = View.GONE
        phoneCard.visibility = View.VISIBLE
        phone.isEnabled = true
        phone.alpha = 1f
        send.visibility = View.VISIBLE
        focus(phone)
    }

    private fun waitForResend(seconds: Int) {
        resendAt = SystemClock.elapsedRealtime() + seconds.coerceAtLeast(1) * 1_000L
        handler.removeCallbacks(ticker)
        handler.post(ticker)
    }

    private fun drawResend() {
        val left = ((resendAt - SystemClock.elapsedRealtime() + 999) / 1_000).coerceAtLeast(0)
        if (left > 0) {
            resend.text = tr("Kodni qayta olish: {0}:{1}", left / 60, "%02d".format(left % 60))
            resend.setTextColor(getColor(R.color.text_second))
            resend.isEnabled = false
        } else {
            resend.text = tr("Kodni qayta olish")
            resend.setTextColor(getColor(R.color.brand_text))
            resend.isEnabled = true
        }
    }

    // --- The code -----------------------------------------------------------------------------

    private fun verify() {
        if (busy) return
        val digits = code.text.toString().filter { it in '0'..'9' }
        if (digits.length != 6) {
            codeProblem.show(tr("Kod 6 ta raqamdan iborat."))
            return
        }
        busy = true
        codeProblem.hide()
        Ui.busy(enter, true, tr("Tekshirilmoqda…"))
        // A new account is made in the language of this phone (push, SMS and Telegram come in it).
        val language = uz.famillyapp.Lang.chosen(this)
        val body = JSONObject().put("phone", sentTo).put("code", digits).put("language", language)
        work({ Api.call(this, "POST", "auth/verify/", body, auth = false) }) { reply ->
            busy = false
            Ui.busy(enter, false, tr("Kirish"))
            if (!reply.ok) {
                codeProblem.show(Texts.problem(reply), Texts.detail(reply))
                // A dead code cannot be fixed by typing: offer a new one at once.
                if (reply.code == "code_expired" || reply.code == "too_many_attempts") {
                    resendAt = 0L
                    drawResend()
                }
                code.selectAll()
                return@work
            }
            val json = reply.obj ?: return@work
            Session.signIn(this, json.optString("access"), json.optString("refresh"))
            Session.setStaff(this, json.optJSONObject("user")?.optBoolean("is_staff") == true)
            // An account that already exists keeps its own language, unless another one was chosen
            // on this phone's first screen: then the account follows the phone.
            val theirs = json.optJSONObject("user")?.optString("language").orEmpty()
            if (uz.famillyapp.Lang.picked(this) && theirs.isNotEmpty() && theirs != language) {
                val app = applicationContext
                Thread { Api.call(app, "PATCH", "me/", JSONObject().put("language", language)) }.start()
            }
            val known = json.optJSONObject("user")?.optString("full_name").orEmpty()
            if (known.isBlank()) showNameStep() else home()
        }
    }

    // --- The name -----------------------------------------------------------------------------

    private fun showNameStep() {
        handler.removeCallbacks(ticker)
        phoneCard.visibility = View.GONE
        codeCard.visibility = View.GONE
        nameCard.visibility = View.VISIBLE
        focus(name)
    }

    private fun saveName() {
        val value = name.text.toString().trim()
        if (value.length < 2) {
            nameProblem.show(tr("Ismingizni yozing."))
            return
        }
        nameProblem.hide()
        Ui.busy(save, true, tr("Saqlanmoqda…"))
        call("PATCH", "me/", JSONObject().put("full_name", value.take(120))) { reply ->
            Ui.busy(save, false, tr("Davom etish"))
            if (!reply.ok) {
                nameProblem.show(Texts.problem(reply), Texts.detail(reply))
                return@call
            }
            home()
        }
    }

    private fun home() {
        // The part chosen on the first screen: the parent's, or the teacher's (0.12).
        val target = uz.famillyapp.Role.screen(this) ?: MainActivity::class.java
        startActivity(Intent(this, target).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        finish()
    }

    /** The field gets the cursor and the keyboard comes up for it. */
    private fun focus(field: EditText) {
        field.requestFocus()
        field.post {
            (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager).showSoftInput(field, InputMethodManager.SHOW_IMPLICIT)
        }
    }
}
