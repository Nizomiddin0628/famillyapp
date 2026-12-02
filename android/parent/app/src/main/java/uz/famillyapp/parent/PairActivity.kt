package uz.famillyapp.parent

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import org.json.JSONObject

/**
 * Connecting the child's phone: a 6-digit code to type on it, then the phone appears here and the
 * parent approves it. Without that approval a guessed code gives nobody access to the family.
 */
class PairActivity : Screen() {
    private val child by lazy { intent.getStringExtra("child").orEmpty() }
    private val name by lazy { intent.getStringExtra("name").orEmpty() }
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var codeView: TextView
    private lateinit var leftView: TextView
    private lateinit var waiting: LinearLayout
    private var code = ""
    private var expiresAt = 0L
    private var known = setOf<String>()
    private var checking = false

    private val poll = object : Runnable {
        override fun run() {
            tick()
            handler.postDelayed(this, Config.PAIR_POLL_MS)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        title("Telefon ulash")
        page.addView(text("$name uchun", 15f, R.color.text_second))
        gap(12)
        val card = Ui.card(this, R.color.brand, 28)
        card.addView(Ui.label(this, "Ulash kodi", 14f, R.color.brand_tint, weight = 600))
        codeView = Ui.label(this, "······", 44f, R.color.on_brand, heading = true).apply { letterSpacing = 0.12f }
        card.addView(codeView)
        leftView = Ui.label(this, "", 14f, R.color.brand_tint, weight = 600)
        card.addView(leftView)
        page.addView(card)
        gap(12)
        val steps = Ui.card(this)
        steps.addView(text("1. Bola telefoniga Birga bola ilovasini oʻrnating", 15f))
        steps.addView(text("2. Ilovada shu kodni yozing va «Ulash»ni bosing", 15f))
        steps.addView(text("3. Telefon shu yerda chiqadi: tasdiqlang", 15f, weight = 600))
        page.addView(steps)
        gap(12)
        waiting = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        page.addView(waiting)
        gap(8)
        page.addView(Ui.button(this, "Yangi kod olish", primary = false) { newCode() })
        // A new code switches the one before it off. When Android builds this screen again (dark
        // mode switched on, the app brought back from the background) the code already typed into
        // the child's phone must stay the same.
        val saved = savedInstanceState?.getString("code").orEmpty()
        if (saved.isEmpty()) {
            newCode()
        } else {
            expiresAt = savedInstanceState?.getLong("expires") ?: 0L
            showCode(saved)
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("code", code)
        outState.putLong("expires", expiresAt)
    }

    private fun showCode(value: String) {
        code = value
        codeView.text = value.take(3) + " " + value.drop(3)
        codeView.contentDescription = "Ulash kodi: " + value.toList().joinToString(" ")
    }

    override fun onResume() {
        super.onResume()
        handler.post(poll)
    }

    override fun onPause() {
        handler.removeCallbacks(poll)
        super.onPause()
    }

    private fun newCode() {
        call("POST", "children/$child/pairing-code/") { reply ->
            if (failed(reply)) return@call
            val json = reply.obj ?: return@call
            expiresAt = SystemClock.elapsedRealtime() + json.optInt("expires_in") * 1000L
            showCode(json.optString("code"))
        }
    }

    /** Every few seconds: the time left, and whether a phone used the code. */
    private fun tick() {
        val left = ((expiresAt - SystemClock.elapsedRealtime()) / 1000).coerceAtLeast(0)
        leftView.text = if (expiresAt == 0L) "" else if (left > 0) "Kod yana ${left / 60}:${"%02d".format(left % 60)} ishlaydi" else "Kod eskirdi. Yangi kod oling."
        // One question at a time: on a slow network the 3-second checks must not queue up.
        if (checking) return
        checking = true
        work({ Api.call(this, "GET", "children/$child/devices/") }) { reply ->
            checking = false
            if (!reply.ok) return@work
            val pending = (0 until reply.arr.length()).map { reply.arr.getJSONObject(it) }.filter { it.optString("status") == "pending" }
            val ids = pending.map { it.optString("id") }.toSet()
            if (ids == known) return@work
            known = ids
            waiting.removeAllViews()
            for (device in pending) waiting.addView(pendingCard(device))
        }
    }

    private fun pendingCard(device: JSONObject): View {
        val model = "${device.optString("manufacturer")} ${device.optString("model")}".trim().ifEmpty { "Android telefon" }
        val card = Ui.card(this, R.color.saffron_tint, 22)
        card.addView(text("$model ulanmoqchi", 18f, weight = 700))
        card.addView(text("Android ${device.optString("os_version")} · ${Texts.ago(device.optString("created_at"))}", 14f, R.color.text_second))
        card.addView(text("Bu $name ning telefonimi? Tasdiqlamaguningizcha telefon oila haqida hech narsa koʻrmaydi.", 14f))
        card.addView(Ui.gap(this, 12))
        val id = device.optString("id")
        val approve = Ui.button(this, "Tasdiqlash") {
            call("POST", "devices/$id/approve/") { reply ->
                if (failed(reply)) return@call
                toast("$model endi $name ning telefoni")
                finish()
            }
        }
        val refuse = Ui.button(this, "Rad etish", primary = false) {
            call("DELETE", "devices/$id/") { reply ->
                if (failed(reply)) return@call
                // Taken off the screen here: the next check finds no waiting phone, the same as
                // before this one came, and would leave the card where it is.
                waiting.removeView(card)
                known = known - id
            }
        }
        val buttons = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        buttons.addView(approve, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        buttons.addView(View(this), LinearLayout.LayoutParams(Ui.dp(this, 10), 1))
        buttons.addView(refuse, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        card.addView(buttons)
        return card
    }
}
