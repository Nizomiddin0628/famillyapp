package uz.famillyapp.parent

import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import org.json.JSONObject

/** Sign-in with the phone number and the SMS code. The first sign-in makes the account. */
class LoginActivity : Screen() {
    private lateinit var phone: EditText
    private lateinit var name: EditText
    private lateinit var code: EditText
    private lateinit var codeBox: LinearLayout
    private lateinit var send: TextView
    private lateinit var enter: TextView
    private var busy = false

    /** The number the last code went to: the code is checked against it, whatever the field says by then. */
    private var sentTo = ""

    override fun needsSignIn() = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        page.addView(Ui.label(this, "Birga", 34f, R.color.brand, heading = true, weight = 800))
        gap(6)
        page.addView(text("Ota-ona va bola uchun: vazifalar, sovgʻalar, ekran vaqti va joylashuv.", 16f, R.color.text_second))
        gap(28)

        val card = Ui.card(this, radiusDp = 28)
        card.addView(text("Telefon raqamingiz", 14f, R.color.text_second, 600))
        card.addView(Ui.gap(this, 6))
        // +998 stands beside the field, not inside it: nothing to delete by mistake or to type in front of.
        val prefix = Ui.label(this, "+998", 17f, R.color.text, weight = 600).apply {
            gravity = Gravity.CENTER
            background = Ui.rounded(this@LoginActivity, R.color.bg, 14)
            setPadding(Ui.dp(this@LoginActivity, 14), 0, Ui.dp(this@LoginActivity, 14), 0)
        }
        phone = field("90 123 45 67", phone = true).apply {
            background = Ui.rounded(this@LoginActivity, R.color.bg, 14)
            contentDescription = "Telefon raqami, +998 dan keyingi 9 ta raqam"
        }
        val number = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        number.addView(prefix, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.MATCH_PARENT))
        number.addView(View(this), LinearLayout.LayoutParams(Ui.dp(this, 8), 1))
        number.addView(phone, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        card.addView(number)
        card.addView(Ui.gap(this, 12))
        card.addView(text("Ismingiz (birinchi kirishda)", 14f, R.color.text_second, 600))
        card.addView(Ui.gap(this, 6))
        name = field("Masalan, Dilnoza").apply { background = Ui.rounded(this@LoginActivity, R.color.bg, 14) }
        card.addView(name)
        card.addView(Ui.gap(this, 16))
        send = Ui.button(this, "Kod olish") { requestCode() }
        card.addView(send)
        page.addView(card)
        gap(14)

        codeBox = Ui.card(this, R.color.brand_tint, radiusDp = 28).apply { visibility = View.GONE }
        codeBox.addView(text("SMS dagi 6 raqamli kod", 14f, R.color.text, 600))
        codeBox.addView(Ui.gap(this, 6))
        code = field("000000", number = true).apply {
            textSize = 26f
            letterSpacing = 0.25f
        }
        codeBox.addView(code)
        codeBox.addView(Ui.gap(this, 12))
        enter = Ui.button(this, "Kirish") { verify() }
        codeBox.addView(enter)
        page.addView(codeBox)
    }

    /**
     * The number as the server takes it, or null while it is not complete. The field holds the
     * nine digits after +998; a whole number pasted with its 998 works too.
     */
    private fun number(): String? {
        var digits = phone.text.toString().filter { it in '0'..'9' }
        if (digits.length == 12 && digits.startsWith("998")) digits = digits.drop(3)
        return if (digits.length == 9) "+998$digits" else null
    }

    private fun requestCode() {
        if (busy) return
        val number = number()
        if (number == null) {
            toast("+998 dan keyin 9 ta raqam yozing, masalan 90 123 45 67")
            return
        }
        busy = true
        send.text = "Yuborilmoqda…"
        work({ Api.call(this, "POST", "auth/code/", JSONObject().put("phone", number), auth = false) }) { reply ->
            busy = false
            send.text = "Kodni qayta olish"
            if (failed(reply)) return@work
            sentTo = number
            codeBox.visibility = View.VISIBLE
            code.requestFocus()
            toast("Kod $number raqamiga SMS bilan yuborildi")
        }
    }

    private fun verify() {
        if (busy) return
        val digits = code.text.toString().trim()
        if (digits.length != 6) {
            toast("Kod 6 ta raqamdan iborat")
            return
        }
        busy = true
        enter.text = "Tekshirilmoqda…"
        val body = JSONObject()
            .put("phone", sentTo)
            .put("code", digits)
            .put("full_name", name.text.toString().trim().take(120))
            .put("language", "uz")
        work({ Api.call(this, "POST", "auth/verify/", body, auth = false) }) { reply ->
            busy = false
            enter.text = "Kirish"
            if (failed(reply)) return@work
            val json = reply.obj ?: return@work
            Session.signIn(this, json.optString("access"), json.optString("refresh"))
            startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP))
            finish()
        }
    }
}
