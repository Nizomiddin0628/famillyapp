package uz.famillyapp.parent

import uz.famillyapp.tr

import uz.famillyapp.R
import uz.famillyapp.Ui

import android.os.Build
import android.os.Bundle
import android.widget.EditText
import android.widget.LinearLayout
import org.json.JSONObject

/** A message to the team: a question, something that does not work, or an idea. It reaches the team's chat. */
class SupportActivity : Screen() {
    private val family by lazy { intent.getStringExtra("family").orEmpty() }
    private var kind = "question"
    private lateinit var kinds: LinearLayout
    private lateinit var message: EditText
    private lateinit var contact: EditText
    private lateinit var send: android.widget.TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        kind = intent.getStringExtra("kind") ?: "question"
        title(tr("Yordam va fikr"))
        page.addView(text(tr("Savolingiz, ishlamayotgan narsa yoki gʻoyangizni yozing. Jamoa oʻqiydi va javob beradi."), 15f, R.color.text_second))
        gap(14)
        val card = Ui.card(this, radiusDp = 28)
        card.addView(text(tr("Nima haqida"), 13f, R.color.text_second, 600))
        card.addView(Ui.gap(this, 6))
        kinds = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        card.addView(kinds)
        drawKinds()
        card.addView(Ui.gap(this, 14))
        card.addView(text(tr("Xabar"), 13f, R.color.text_second, 600))
        card.addView(Ui.gap(this, 6))
        message = longField(tr("Masalan: bola telefonida bloklash kech ishlayapti"), intent.getStringExtra("message").orEmpty())
        card.addView(message)
        card.addView(Ui.gap(this, 14))
        card.addView(text(tr("Qanday bogʻlanaylik (ixtiyoriy)"), 13f, R.color.text_second, 600))
        card.addView(Ui.gap(this, 6))
        contact = field(tr("Telegram yoki boshqa telefon raqami"))
        card.addView(contact)
        card.addView(Ui.gap(this, 6))
        card.addView(text(tr("Boʻsh qoldirsangiz, hisobingizdagi raqamga javob beramiz."), 12f, R.color.text_second))
        page.addView(card)
        gap(14)
        send = Ui.button(this, tr("Yuborish")) { submit() }
        page.addView(send)
    }

    private fun drawKinds() {
        kinds.removeAllViews()
        kinds.addView(choices(listOf("question" to tr("Savol"), "problem" to tr("Muammo"), "idea" to tr("Gʻoya")), kind) {
            kind = it
            drawKinds()
        })
    }

    private fun submit() {
        val text = message.text.toString().trim()
        if (text.length < 5) {
            notice(tr("Xabarni yozing"), error = true)
            return
        }
        val body = JSONObject()
            .put("kind", kind)
            .put("message", text.take(2000))
            .put("contact", contact.text.toString().trim().take(100))
            .put("app_version", "ota-ona ${Config.APP_VERSION}")  // for the team, not translated
            .put("phone_model", "${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE}".take(80))
        if (family.isNotEmpty()) body.put("family", family)
        Ui.busy(send, true, tr("Yuborilmoqda…"))
        call("POST", "support/", body) { reply ->
            Ui.busy(send, false, tr("Yuborish"))
            if (!failed(reply)) finishWith(tr("Rahmat! Xabaringiz jamoaga yetdi."))
        }
    }
}
