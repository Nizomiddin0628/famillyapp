package uz.famillyapp.kinder

import uz.famillyapp.R
import uz.famillyapp.Ui
import uz.famillyapp.parent.Kind
import uz.famillyapp.parent.Screen
import uz.famillyapp.tr

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.os.Bundle
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

/**
 * «Tarbiyachiga yozish» (design: Kinder-Write): what kind of note (Ovqat, Dori, Olib ketish,
 * Kelmaydi, Boshqa), its own fields (the day's menu to pick from, the medicine and its time, who
 * picks up and when, until when absent), how long it holds (today, a few days, always: an
 * always-note becomes a standing note), and for a teacher with the app an SMS if not seen in 15
 * minutes.
 */
class WriteActivity : Screen() {
    private val enrollment by lazy { intent.getStringExtra("enrollment").orEmpty() }
    private val childName by lazy { intent.getStringExtra("child").orEmpty() }
    private val teacher by lazy { intent.getStringExtra("teacher").orEmpty() }
    private val bySms by lazy { intent.getStringExtra("sms") == "1" }
    private val menu by lazy {
        try {
            Kinder.strings(JSONArray(intent.getStringExtra("menu") ?: "[]"))
        } catch (e: Exception) {
            emptyList()
        }
    }

    private var kind = Kinder.OTHER
    private var span = "today"
    private var until: LocalDate? = null
    private var time = ""
    private val picked = LinkedHashSet<String>()
    private var smsWanted = false

    private lateinit var form: LinearLayout
    private var textField: EditText? = null
    private var medicineField: EditText? = null
    private var doseField: EditText? = null
    private var personField: EditText? = null
    private lateinit var send: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        kind = intent.getStringExtra("kind")?.takeIf { it in Kinder.KINDS } ?: Kinder.OTHER
        draw()
    }

    private fun draw() {
        // What was typed survives a redraw (another kind or span picked).
        val kept = textField?.text?.toString().orEmpty()
        clear()
        title(tr("Tarbiyachiga yozish"))
        page.addView(text(tr("{0} · {1} haqida", teacher, childName), 15f, R.color.text_second))
        gap(14)
        page.addView(Kinder.chips(this, Kinder.KINDS.map { it to Kinder.kindName(it) }, setOf(kind)) {
            kind = it
            if (kind == Kinder.PICKUP || kind == Kinder.ABSENT) span = if (span == "always") "today" else span
            draw()
        })
        gap(14)
        form = Ui.card(this, radiusDp = 20)
        page.addView(form)
        when (kind) {
            Kinder.FOOD -> food()
            Kinder.MEDICINE -> medicine()
            Kinder.PICKUP -> pickup()
            Kinder.ABSENT -> absent()
        }
        val hint = when (kind) {
            Kinder.FOOD, Kinder.MEDICINE, Kinder.PICKUP -> tr("Izoh, ixtiyoriy")
            Kinder.ABSENT -> tr("Sababi, ixtiyoriy")
            else -> tr("Xabar")
        }
        form.addView(text(hint, 14f, R.color.text_second, 600))
        form.addView(Ui.gap(this, 6))
        textField = longField(hint, kept)
        form.addView(textField)
        if (kind != Kinder.PICKUP) spans()
        if (!bySms) {
            gap(12)
            page.addView(text(tr("{0} ilovada: xabar darhol boradi, koʻrganini koʻrasiz.", teacher), 14f, R.color.text_second))
            gap(6)
            val sms = row(switch(smsWanted).apply { setOnCheckedChangeListener { _, on -> smsWanted = on } },
                text(tr("15 daqiqada koʻrmasa, SMS ham yuborilsin"), 15f).apply {
                    setPadding(Ui.dp(this@WriteActivity, 10), 0, 0, 0)
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                })
            page.addView(sms)
        } else {
            gap(12)
            page.addView(text(tr("{0}ning ilovasi yoʻq: xabar SMS boʻlib boradi, javobni u havola orqali yozadi.", teacher), 14f, R.color.text_second))
        }
        gap(16)
        send = Ui.button(this, tr("Yuborish")) { submit() }
        page.addView(send)
    }

    private fun food() {
        form.addView(text(tr("Bugun nimani bermasin?"), 15f, weight = 700))
        if (menu.isNotEmpty()) {
            form.addView(text(tr("Bugungi menyu: tarbiyachi ertalab qoʻygan"), 13f, R.color.text_second))
            form.addView(Ui.gap(this, 8))
            form.addView(Kinder.chips(this, menu.map { it to it }, picked) { item ->
                if (!picked.remove(item)) picked.add(item)
                draw()
            })
        } else {
            form.addView(text(tr("Tarbiyachi bugungi menyuni hali qoʻymagan: ovqat nomini izohga yozing."), 13f, R.color.text_second))
        }
        form.addView(Ui.gap(this, 12))
    }

    private fun medicine() {
        form.addView(text(tr("Dori"), 15f, weight = 700))
        form.addView(Ui.gap(this, 6))
        medicineField = field(tr("Dori nomi, masalan: yoʻtal siropi"), medicineField?.text?.toString().orEmpty(), Kind.TEXT)
        form.addView(medicineField)
        form.addView(Ui.gap(this, 8))
        doseField = field(tr("Miqdori, masalan: 5 ml, ovqatdan keyin"), doseField?.text?.toString().orEmpty(), Kind.TEXT, max = 60)
        form.addView(doseField)
        form.addView(Ui.gap(this, 8))
        timeButton(tr("Qachon berilsin"))
        form.addView(Ui.gap(this, 12))
    }

    private fun pickup() {
        form.addView(text(tr("Kim olib ketadi?"), 15f, weight = 700))
        form.addView(Ui.gap(this, 6))
        personField = field(tr("Masalan: bobosi, Abdulla aka"), personField?.text?.toString().orEmpty(), Kind.NAME, max = 80)
        form.addView(personField)
        form.addView(Ui.gap(this, 8))
        timeButton(tr("Soat nechada"))
        form.addView(Ui.gap(this, 12))
    }

    private fun absent() {
        form.addView(text(tr("{0} bugun kelmaydi. Bir necha kun boʻlsa, pastda oxirgi kunni tanlang.", childName), 15f))
        form.addView(Ui.gap(this, 12))
    }

    private fun timeButton(label: String) {
        val button = Ui.button(this, if (time.isEmpty()) label else tr("{0}: {1}", label, time), primary = false) {
            val now = java.time.LocalTime.now()
            TimePickerDialog(this, { _, hour, minute ->
                time = "%02d:%02d".format(hour, minute)
                draw()
            }, now.hour, now.minute, true).show()
        }
        form.addView(button)
    }

    private fun spans() {
        gap(14)
        page.addView(text(tr("Qancha vaqtga"), 15f, weight = 700))
        gap(6)
        val options = mutableListOf("today" to tr("Faqat bugun"), "days" to tr("Bir necha kun"))
        if (kind != Kinder.ABSENT) options.add("always" to tr("Doim"))
        page.addView(Kinder.chips(this, options, setOf(span)) { code ->
            span = code
            if (code == "days") {
                val start = until ?: LocalDate.now().plusDays(2)
                DatePickerDialog(this, { _, year, month, day ->
                    until = LocalDate.of(year, month + 1, day)
                    draw()
                }, start.year, start.monthValue - 1, start.dayOfMonth).apply { datePicker.minDate = System.currentTimeMillis() }.show()
            } else {
                draw()
            }
        })
        gap(6)
        val note = when {
            span == "days" && until != null -> tr("{0} gacha.", uz.famillyapp.parent.Texts.date(until!!))
            span == "always" -> tr("«Doim» allergiya kabi doimiy eslatmaga aylanadi.")
            else -> ""
        }
        if (note.isNotEmpty()) page.addView(text(note, 13f, R.color.text_second))
    }

    private fun submit() {
        val body = JSONObject().put("kind", kind).put("text", textField?.text?.toString()?.trim().orEmpty())
        when (kind) {
            Kinder.FOOD -> {
                if (picked.isEmpty() && body.optString("text").isBlank()) return problem(tr("Menyudan tanlang yoki ovqat nomini yozing."))
                body.put("items", JSONArray(picked.toList()))
            }
            Kinder.MEDICINE -> {
                val name = medicineField?.text?.toString()?.trim().orEmpty()
                if (name.isEmpty()) return problem(tr("Dori nomini yozing."))
                body.put("medicine", name).put("dose", doseField?.text?.toString()?.trim().orEmpty())
            }
            Kinder.PICKUP -> {
                val person = personField?.text?.toString()?.trim().orEmpty()
                if (person.isEmpty()) return problem(tr("Kim olib ketishini yozing."))
                body.put("person", person)
            }
            Kinder.OTHER -> if (body.optString("text").isBlank()) return problem(tr("Xabarni yozing."))
        }
        if (time.isNotEmpty()) body.put("at_time", time)
        body.put("span", if (kind == Kinder.PICKUP) "today" else span)
        if (span == "days") {
            val last = until ?: return problem(tr("Oxirgi kunni tanlang."))
            body.put("until", last.toString())
        }
        body.put("sms_wanted", smsWanted && !bySms)
        Ui.busy(send, true, tr("Yuborilmoqda…"))
        call("POST", "kinder/enrollments/$enrollment/notes/", body) { reply ->
            Ui.busy(send, false, tr("Yuborish"))
            if (failed(reply)) return@call
            finishWith(if (bySms) tr("Yuborildi: SMS boʻlib boradi") else tr("Yuborildi"))
        }
    }

    private fun problem(text: String) {
        notice(text, error = true)
    }
}
