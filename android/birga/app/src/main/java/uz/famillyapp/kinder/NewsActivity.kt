package uz.famillyapp.kinder

import uz.famillyapp.R
import uz.famillyapp.Ui
import uz.famillyapp.parent.Screen
import uz.famillyapp.parent.Texts
import uz.famillyapp.tr

import android.os.Bundle
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import org.json.JSONObject

/**
 * The teacher's «Eʼlonlar»: a new announcement to every family of the group, with or without a
 * yes/no question (a trip, a meeting, money for the class), and the ones sent: how many families
 * saw each, how they answered, and which children's families have not answered yet.
 */
class NewsActivity : Screen() {
    private val group by lazy { intent.getStringExtra("group").orEmpty() }
    private var ask = false
    private var kept = ""
    private var field: EditText? = null
    private lateinit var send: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        loading(tr("Eʼlonlar"))
    }

    override fun onResume() {
        super.onResume()
        load()
    }

    private fun load() {
        call("GET", "kinder/groups/$group/announcements/") { reply ->
            if (!reply.ok) {
                trouble(tr("Eʼlonlar"), reply) { load() }
                return@call
            }
            draw(Kinder.list(reply.arr))
        }
    }

    private fun draw(items: List<JSONObject>) {
        kept = field?.text?.toString() ?: kept
        clear()
        title(tr("Eʼlonlar"))
        page.addView(text(tr("Eʼlon guruhdagi hamma ota-onaga boradi. Kim koʻrganini va nima javob berganini shu yerda koʻrasiz."), 15f, R.color.text_second))
        gap(14)

        val form = Ui.card(this, radiusDp = 20)
        form.addView(text(tr("Yangi eʼlon"), 15f, weight = 700))
        form.addView(Ui.gap(this, 6))
        field = longField(tr("Masalan: Juma kuni muzeyga sayohat. Bolangiz boradimi?"), kept)
        form.addView(field)
        form.addView(Ui.gap(this, 10))
        form.addView(row(switch(ask).apply { setOnCheckedChangeListener { _, on -> ask = on } },
            text(tr("Ota-onalardan «Ha» yoki «Yoʻq» javobini soʻrash"), 15f).apply {
                setPadding(Ui.dp(this@NewsActivity, 10), 0, 0, 0)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }))
        form.addView(Ui.gap(this, 12))
        send = Ui.button(this, tr("Yuborish")) { submit() }
        form.addView(send)
        page.addView(form)

        section(tr("Yuborilganlar"))
        if (items.isEmpty()) page.addView(text(tr("Hali eʼlon yubormagansiz."), 15f, R.color.text_second))
        for (item in items) {
            page.addView(card(item))
            gap(8)
        }
    }

    private fun card(item: JSONObject): LinearLayout {
        val box = Ui.card(this)
        box.addView(text(item.optString("text"), 16f))
        box.addView(text(listOf(Texts.ago(item.optString("created_at")), item.optString("author")).filter { it.isNotBlank() }.joinToString(" · "), 12f, R.color.text_second))
        val counts = item.optJSONObject("counts") ?: return box
        val total = counts.optInt("total")
        val waiting = Kinder.strings(item.optJSONArray("waiting"))
        box.addView(Ui.gap(this, 10))
        val pills = uz.famillyapp.Flow(this, 6)
        if (item.optBoolean("ask")) {
            pills.addView(Kinder.pill(this, tr("Ha: {0}", counts.optInt("yes")), R.color.teal_tint))
            pills.addView(Kinder.pill(this, tr("Yoʻq: {0}", counts.optInt("no")), R.color.rose_tint))
            pills.addView(Kinder.pill(this, tr("Javob bermagan: {0}", waiting.size), R.color.saffron_tint, R.color.saffron_text))
        } else {
            pills.addView(Kinder.pill(this, tr("Koʻrdi: {0} / {1}", counts.optInt("seen"), total), R.color.brand_tint))
        }
        box.addView(pills)
        when {
            total == 0 -> {}
            waiting.isEmpty() -> box.addView(text(if (item.optBoolean("ask")) tr("Hamma javob berdi") else tr("Hamma koʻrdi"), 14f, R.color.text_second).apply {
                setPadding(0, Ui.dp(this@NewsActivity, 8), 0, 0)
            })
            else -> box.addView(text(
                (if (item.optBoolean("ask")) tr("Javob kutilmoqda: {0}", waiting.joinToString(", ")) else tr("Hali koʻrmagan: {0}", waiting.joinToString(", "))),
                14f, R.color.text_second,
            ).apply { setPadding(0, Ui.dp(this@NewsActivity, 8), 0, 0) })
        }
        return box
    }

    private fun submit() {
        val value = field?.text?.toString()?.trim().orEmpty()
        if (value.isEmpty()) {
            notice(tr("Eʼlon matnini yozing."), error = true)
            return
        }
        Ui.busy(send, true, tr("Yuborilmoqda…"))
        call("POST", "kinder/groups/$group/announcements/", JSONObject().put("text", value.take(1000)).put("ask", ask)) { reply ->
            Ui.busy(send, false, tr("Yuborish"))
            if (failed(reply)) return@call
            field?.setText("")
            kept = ""
            ask = false
            notice(tr("Eʼlon yuborildi"))
            load()
        }
    }
}
