package uz.famillyapp.child

import uz.famillyapp.tr

import uz.famillyapp.BaseActivity
import uz.famillyapp.R
import uz.famillyapp.Ui

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputFilter
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import org.json.JSONObject
import java.util.concurrent.Executors

/**
 * Connecting the phone to a family: the parent types the 6-digit code from the parent app (or the
 * phone's camera reads it from the QR code there, see LinkActivity), then approves the phone
 * there. Until that approval the phone knows nothing about the family.
 */
class PairActivity : BaseActivity() {

    companion object {
        /** Six digits that came with a pairing link. */
        const val EXTRA_CODE = "code"
    }

    private val handler = Handler(Looper.getMainLooper())
    private val network = Executors.newSingleThreadExecutor()
    private lateinit var codeBox: LinearLayout
    private lateinit var waitBox: LinearLayout
    private lateinit var codeField: EditText
    private lateinit var connect: TextView
    private lateinit var message: TextView
    private lateinit var scanned: TextView
    private var busy = false
    private var alive = false

    private val askApproval = Runnable { checkApproval() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val page = Ui.page(this)

        // --- Step 1: the code ---
        codeBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        codeBox.addView(ImageView(this).apply {
            setImageResource(R.drawable.ic_logo)
            contentDescription = tr("Birga")
        }, LinearLayout.LayoutParams(Ui.dp(this, 64), Ui.dp(this, 64)))
        codeBox.addView(Ui.gap(this, 16))
        codeBox.addView(Ui.label(this, tr("Oilaga ulash"), 24f, heading = true))
        codeBox.addView(Ui.gap(this, 10))
        codeBox.addView(Ui.label(this, tr("Ota-onaning telefonida Birga ilovasini oching, bolani tanlab «Telefon ulash»ni bosing. Chiqqan QR kodni shu telefonning kamerasi bilan oʻqing yoki 6 raqamli kodni shu yerga yozing."), 16f, R.color.text_second))
        codeBox.addView(Ui.gap(this, 20))
        val card = Ui.card(this, radiusDp = 20)
        codeField = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            filters = arrayOf(InputFilter.LengthFilter(6))
            hint = tr("000000")
            gravity = Gravity.CENTER
            textSize = 32f
            letterSpacing = 0.3f
            typeface = Ui.typeface(this@PairActivity, true, 600)
            setTextColor(getColor(R.color.text))
            setHintTextColor(getColor(R.color.text_second))
            background = null
            imeOptions = EditorInfo.IME_ACTION_DONE
            setOnEditorActionListener { _, action, _ ->
                if (action == EditorInfo.IME_ACTION_DONE) {
                    sendCode()
                    true
                } else {
                    false
                }
            }
        }
        card.addView(codeField)
        codeBox.addView(card)
        codeBox.addView(Ui.gap(this, 12))
        scanned = Ui.label(this, tr("Kod QR koddan olindi. Ota-onaning telefonidagi kod bilan bir xil boʻlsa, «Ulash»ni bosing."), 15f, weight = 600).apply { visibility = View.GONE }
        codeBox.addView(scanned)
        message = Ui.label(this, "", 14f, R.color.danger)
        codeBox.addView(message)
        codeBox.addView(Ui.gap(this, 12))
        connect = Ui.button(this, tr("Ulash")) { sendCode() }
        codeBox.addView(connect)
        codeBox.addView(Ui.gap(this, 10))
        // Or the parent's QR code read here, in the app: the code is written into the field, and
        // sent only with «Ulash», as with a link.
        codeBox.addView(Ui.button(this, tr("QR kodni skanerlash"), primary = false) {
            uz.famillyapp.lib.Scan.qr(this, done = { text ->
                val code = text.trim().trimEnd('/').substringAfterLast('/')
                if (code.length == 6 && code.all { it in '0'..'9' }) {
                    codeField.setText(code)
                    codeField.setSelection(code.length)
                    message.text = ""
                    scanned.visibility = View.VISIBLE
                } else {
                    message.text = tr("Bu QR kod ulash kodi emas")
                }
            }, failed = { message.text = tr("Skaner ochilmadi. Kodni qoʻlda yozing.") })
        })
        codeBox.addView(Ui.gap(this, 12))
        // Chosen "Bolaniki" by mistake on a parent's phone: back to the parent part. Only here,
        // before the phone is connected; a connected phone is let go by a parent only.
        codeBox.addView(Ui.label(this, tr("Bu ota-onaning telefonimi? Ota-ona sifatida kirish"), 14f, R.color.brand_text, weight = 600).apply {
            gravity = Gravity.CENTER
            minHeight = Ui.dp(this@PairActivity, 44)
            Ui.tap(this, 12) { uz.famillyapp.Role.switchTo(this@PairActivity, uz.famillyapp.Role.PARENT) }
        })
        page.addView(codeBox)

        // --- Step 2: waiting for the parent ---
        waitBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        waitBox.addView(Ui.label(this, tr("Tasdiq kutilmoqda"), 24f, heading = true))
        waitBox.addView(Ui.gap(this, 10))
        val waitCard = Ui.card(this, R.color.brand_tint, radiusDp = 20)
        waitCard.addView(Ui.label(this, tr("Ota-onaning telefonida «{0} ulanmoqchi» degan xabar chiqadi. Uni tasdiqlang, shunda bu telefon ulanadi.", deviceName()), 16f))
        waitCard.addView(Ui.gap(this, 8))
        waitCard.addView(Ui.label(this, tr("Tasdiqlash uchun 15 daqiqa vaqt bor."), 14f, R.color.text_second))
        waitBox.addView(waitCard)
        waitBox.addView(Ui.gap(this, 16))
        waitBox.addView(Ui.button(this, tr("Bekor qilish"), primary = false) { cancelWaiting("") })
        page.addView(waitBox)
        takeCode(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        takeCode(intent)
    }

    /**
     * A code that came with a link is written into the field and nothing more: it is sent only
     * when «Ulash» is tapped, because a link can come from anywhere.
     */
    private fun takeCode(from: Intent?) {
        val code = from?.getStringExtra(EXTRA_CODE) ?: return
        from.removeExtra(EXTRA_CODE)
        if (Store.status(this) != Store.NONE) return
        codeField.setText(code)
        codeField.setSelection(codeField.text.length)
        message.text = ""
        scanned.visibility = View.VISIBLE
    }

    override fun onResume() {
        super.onResume()
        alive = true
        when (Store.status(this)) {
            Store.ACTIVE -> next()
            Store.PENDING -> {
                show(waiting = true)
                handler.post(askApproval)
            }
            else -> show(waiting = false)
        }
    }

    override fun onPause() {
        alive = false
        handler.removeCallbacks(askApproval)
        super.onPause()
    }

    override fun onDestroy() {
        network.shutdown()
        super.onDestroy()
    }

    private fun show(waiting: Boolean) {
        codeBox.visibility = if (waiting) View.GONE else View.VISIBLE
        waitBox.visibility = if (waiting) View.VISIBLE else View.GONE
    }

    private fun deviceName(): String = "${Build.MANUFACTURER} ${Build.MODEL}".trim()

    private fun sendCode() {
        if (busy) return
        val code = codeField.text.toString().trim()
        if (code.length != 6) {
            message.text = tr("Kod 6 ta raqamdan iborat")
            return
        }
        busy = true
        message.text = ""
        connect.text = tr("Tekshirilmoqda…")
        val body = JSONObject()
            .put("code", code)
            .put("platform", "android")
            .put("manufacturer", Build.MANUFACTURER.orEmpty().take(40))
            .put("model", Build.MODEL.orEmpty().take(60))
            .put("os_version", (Build.VERSION.RELEASE ?: "").take(20))
            .put("app_version", Config.APP_VERSION)
        network.execute {
            val reply = Api.call("POST", "pair/", body = body)
            runOnUiThread {
                busy = false
                connect.text = tr("Ulash")
                val token = reply.json?.optString("device_token").orEmpty()
                when {
                    reply.status == 201 && token.isNotEmpty() -> {
                        Store.setPending(this, token)
                        Journal.add(this, "PAIR", "code accepted, waiting for a parent")
                        codeField.setText("")
                        scanned.visibility = View.GONE
                        if (alive) {
                            show(waiting = true)
                            handler.post(askApproval)
                        }
                    }
                    reply.offline -> message.text = tr("Internetga ulanib boʻlmadi. Aloqani tekshirib, qayta urinib koʻring.")
                    reply.status == 429 -> message.text = tr("Juda koʻp urinish. Bir daqiqadan keyin qayta urinib koʻring.")
                    reply.status == 400 -> message.text = tr("Kod notoʻgʻri yoki muddati oʻtgan. Ota-onaning telefonidan yangi kod oling.")
                    else -> message.text = tr("Server javob bermadi ({0}). Birozdan keyin urinib koʻring.", reply.status)
                }
            }
        }
    }

    /** Ask the server every few seconds whether a parent approved this phone. */
    private fun checkApproval() {
        val token = Store.token(this)
        if (token == null) {
            cancelWaiting("")
            return
        }
        network.execute {
            val reply = Api.call("GET", "device/me/", token)
            runOnUiThread {
                if (!alive || Store.status(this) != Store.PENDING) return@runOnUiThread
                val json = reply.json
                when {
                    reply.status == 200 && json != null && json.optString("status") == Store.ACTIVE -> {
                        val child = json.optJSONObject("child")
                        val family = json.optJSONObject("family")
                        Store.setActive(
                            this,
                            child?.optString("name").orEmpty(),
                            family?.optString("name").orEmpty(),
                            family?.optString("timezone").orEmpty(),
                        )
                        Journal.add(this, "PAIR", "approved")
                        next()
                    }
                    // 401: the parent refused, or 15 minutes passed without an approval.
                    reply.status == 401 -> cancelWaiting(tr("Tasdiqlanmadi yoki rad etildi. Yangi kod bilan qayta ulang."))
                    else -> handler.postDelayed(askApproval, Config.APPROVAL_POLL_MS)
                }
            }
        }
    }

    private fun cancelWaiting(reason: String) {
        handler.removeCallbacks(askApproval)
        Store.clearPairing(this)
        message.text = reason
        show(waiting = false)
    }

    /** Connected: start telling the server the phone is alive, then go on to the permissions. */
    private fun next() {
        HeartbeatReceiver.schedule(this)
        Sync.all(this)
        // A phone connected with this version has seen every permission of it.
        startActivity(Intent(this, SetupActivity::class.java).putExtra(SetupActivity.EXTRA_VERSION, 2L))
        finish()
    }
}
