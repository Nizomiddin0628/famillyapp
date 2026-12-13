package uz.famillyapp.kinder

import uz.famillyapp.R
import uz.famillyapp.Ui
import uz.famillyapp.parent.Kind
import uz.famillyapp.parent.Screen
import uz.famillyapp.parent.Texts
import uz.famillyapp.tr

import android.app.DatePickerDialog
import android.os.Bundle
import android.view.Gravity
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import org.json.JSONObject
import java.time.LocalDate

/**
 * The teacher's «Sinf vazifasi»: homework for the whole class. It goes into every child's
 * «Kundalik» (the child ticks it off there, the family gets a push), and here the teacher sees
 * how many have done it. Taking it back removes it from the children's Kundalik too.
 */
class ClassHomeworkActivity : Screen() {
    private val group by lazy { intent.getStringExtra("group").orEmpty() }
    private var due: LocalDate = LocalDate.now().plusDays(1)
    private var subjectField: EditText? = null
    private var textField: EditText? = null
    private var keptSubject = ""
    private var keptText = ""
    private var items: List<JSONObject> = emptyList()
    private lateinit var send: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        loading(tr("Sinf vazifasi"))
    }

    override fun onResume() {
        super.onResume()
        load()
    }

    private fun load() {
        call("GET", "kinder/groups/$group/homework/") { reply ->
            if (!reply.ok) {
                trouble(tr("Sinf vazifasi"), reply) { load() }
                return@call
            }
            items = Kinder.list(reply.arr)
            draw()
        }
    }

    private fun draw() {
        keptSubject = subjectField?.text?.toString() ?: keptSubject
        keptText = textField?.text?.toString() ?: keptText
        clear()
        title(tr("Sinf vazifasi"))
        page.addView(text(tr("Vazifa har bir bolaning «Kundalik»iga tushadi, ota-onasiga xabar boradi. Bajarganlar sonini shu yerda koʻrasiz."), 15f, R.color.text_second))
        gap(14)

        val form = Ui.card(this, radiusDp = 20)
        form.addView(text(tr("Fan"), 14f, R.color.text_second, 600))
        form.addView(Ui.gap(this, 6))
        subjectField = field(tr("Masalan: Matematika"), keptSubject, Kind.TEXT).apply { filters = arrayOf(android.text.InputFilter.LengthFilter(60)) }
        form.addView(subjectField)
        // The subjects given before, one tap away.
        val known = items.map { it.optString("subject") }.filter { it.isNotBlank() }.distinctBy { it.lowercase() }.take(6)
        if (known.isNotEmpty()) {
            form.addView(Ui.gap(this, 8))
            form.addView(Kinder.chips(this, known.map { it to it }, emptySet()) { name ->
                subjectField?.setText(name)
                subjectField?.setSelection(name.length)
            })
        }
        form.addView(Ui.gap(this, 12))
        form.addView(text(tr("Vazifa"), 14f, R.color.text_second, 600))
        form.addView(Ui.gap(this, 6))
        textField = longField(tr("Masalan: 45-bet, 3-mashq"), keptText).apply { filters = arrayOf(android.text.InputFilter.LengthFilter(500)) }
        form.addView(textField)
        form.addView(Ui.gap(this, 12))
        form.addView(text(tr("Qachonga"), 14f, R.color.text_second, 600))
        form.addView(Ui.gap(this, 6))
        val today = LocalDate.now()
        val options = listOf(
            today.plusDays(1).toString() to tr("Ertaga"),
            today.plusDays(2).toString() to tr("Indinga"),
            "pick" to if (due.isAfter(today.plusDays(2)) || due == today) Texts.date(due) else tr("Boshqa kun"),
        )
        val chosen = if (due == today.plusDays(1) || due == today.plusDays(2)) due.toString() else "pick"
        form.addView(Kinder.chips(this, options, setOf(chosen)) { code ->
            if (code == "pick") {
                DatePickerDialog(this, { _, year, month, day ->
                    due = LocalDate.of(year, month + 1, day)
                    draw()
                }, due.year, due.monthValue - 1, due.dayOfMonth).apply {
                    datePicker.minDate = System.currentTimeMillis() - 1000
                    datePicker.maxDate = System.currentTimeMillis() + 60L * 24 * 3600 * 1000
                }.show()
            } else {
                due = LocalDate.parse(code)
                draw()
            }
        })
        form.addView(Ui.gap(this, 14))
        send = Ui.button(this, tr("Sinfga berish")) { submit() }
        form.addView(send)
        page.addView(form)

        section(tr("Berilgan vazifalar"))
        if (items.isEmpty()) page.addView(text(tr("Hali vazifa bermagansiz."), 15f, R.color.text_second))
        for (item in items) {
            page.addView(card(item))
            gap(8)
        }
    }

    private fun card(item: JSONObject): LinearLayout {
        val box = Ui.card(this)
        val total = item.optInt("total")
        val done = item.optInt("done")
        box.addView(row(
            text(item.optString("subject"), 16f, weight = 700).apply { layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f) },
            Kinder.pill(this, tr("Bajardi: {0} / {1}", done, total), if (total > 0 && done == total) R.color.teal_tint else R.color.brand_tint),
        ))
        box.addView(text(item.optString("text"), 15f))
        box.addView(text(tr("{0} ga", Texts.day(item.optString("due_date"))), 13f, R.color.text_second))
        box.addView(text(tr("Qaytarib olish"), 14f, R.color.danger, 600).apply {
            gravity = Gravity.CENTER_VERTICAL
            minHeight = Ui.dp(this@ClassHomeworkActivity, 44)
            Ui.tap(this, 10) {
                confirm(tr("Vazifa qaytarib olinsinmi? U bolalarning Kundaligidan ham oʻchadi."), tr("Qaytarib olish")) {
                    call("DELETE", "kinder/groups/$group/homework/${item.optString("id")}/") { reply -> if (!failed(reply)) load() }
                }
            }
        })
        return box
    }

    private fun submit() {
        val subject = subjectField?.text?.toString()?.trim().orEmpty()
        val text = textField?.text?.toString()?.trim().orEmpty()
        if (subject.isEmpty()) return notice(tr("Fanni yozing."), error = true)
        if (text.isEmpty()) return notice(tr("Vazifani yozing."), error = true)
        Ui.busy(send, true, tr("Yuborilmoqda…"))
        val body = JSONObject().put("subject", subject).put("text", text).put("due_date", due.toString())
        call("POST", "kinder/groups/$group/homework/", body) { reply ->
            Ui.busy(send, false, tr("Sinfga berish"))
            if (failed(reply)) return@call
            subjectField = null
            textField = null
            keptSubject = ""
            keptText = ""
            notice(tr("Vazifa berildi"))
            load()
        }
    }
}
