package uz.famillyapp.kinder

import uz.famillyapp.R
import uz.famillyapp.Ui
import uz.famillyapp.parent.Api
import uz.famillyapp.parent.Screen
import uz.famillyapp.tr

import android.app.AlertDialog
import android.os.Bundle
import android.widget.LinearLayout
import org.json.JSONObject

/**
 * «Xabar va javob» (design: Kinder-Thread): one child's notes and messages of the last week, both
 * sides alike; opening it marks the other side's messages seen. The parent writes a message here
 * (the notes themselves come from «Tarbiyachiga yozish»); the teacher marks a note «Koʻrdim» or
 * «Berdim» (a medicine), answers it, and marks the child's day (ate, slept, mood).
 */
class ThreadActivity : Screen() {
    private val enrollment by lazy { intent.getStringExtra("enrollment").orEmpty() }
    private val heading by lazy { intent.getStringExtra("title").orEmpty() }
    private val teacher by lazy { intent.getStringExtra("role") == "teacher" }
    private val bySms by lazy { intent.getStringExtra("sms") == "1" }
    private val canWrite by lazy { intent.getStringExtra("write") != "0" }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        loading(heading.ifBlank { tr("Xabar va javob") })
    }

    override fun onResume() {
        super.onResume()
        load()
    }

    private fun load() {
        work({ Api.call(this, "GET", "kinder/enrollments/$enrollment/thread/?days=7") }) { reply ->
            if (!reply.ok) {
                trouble(heading.ifBlank { tr("Xabar va javob") }, reply) { load() }
                return@work
            }
            draw(Kinder.list(reply.arr))
        }
    }

    private fun draw(items: List<JSONObject>) {
        clear()
        title(heading.ifBlank { tr("Xabar va javob") })
        page.addView(text(if (teacher) tr("Ota-onaning xabarlari va sizning javoblaringiz, oxirgi 7 kun") else tr("Tarbiyachi bilan yozishma, oxirgi 7 kun"), 14f, R.color.text_second))
        gap(12)
        if (items.isEmpty()) page.addView(text(tr("Hali xabar yoʻq."), 15f, R.color.text_second))
        val answered = items.mapNotNull { it.optJSONObject("reply") }.filter { it.optBoolean("by_teacher") }.map { it.optString("note") }.toSet()
        var day = ""
        for (item in items) {
            val note = item.optJSONObject("note")
            val reply = item.optJSONObject("reply")
            val created = (note ?: reply)?.optString("created_at").orEmpty()
            val label = uz.famillyapp.parent.Texts.day(created)
            if (label != day) {
                day = label
                section(label)
            }
            if (note != null) {
                val id = note.optString("id")
                val actions = ArrayList<Pair<String, () -> Unit>>()
                if (teacher) {
                    if (note.optString("kind") == Kinder.MEDICINE && note.isNull("done_at")) actions.add(tr("Berdim") to { act("kinder/notes/$id/done/") })
                    if (note.isNull("seen_at")) actions.add(tr("Koʻrdim") to { act("kinder/notes/$id/seen/") })
                    actions.add(tr("Javob") to { answer(id) })
                }
                val status = if (teacher) {
                    if (note.isNull("seen_at")) tr("Koʻrilmagan") else Kinder.noteStatus(note, false, id in answered)
                } else {
                    Kinder.noteStatus(note, bySms, id in answered)
                }
                page.addView(Kinder.noteCard(this, note, status, actions = actions))
            } else if (reply != null) {
                page.addView(Kinder.bubble(this, reply, mine = reply.optBoolean("by_teacher") == teacher))
            }
            gap(8)
        }
        if (!canWrite) return
        gap(10)
        val box = Ui.card(this, radiusDp = 28)
        val message = longField(tr("Xabar"))
        box.addView(message)
        box.addView(Ui.gap(this, 10))
        val buttons = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        buttons.addView(Ui.button(this, tr("Yuborish")) {
            val value = message.text.toString().trim()
            if (value.isEmpty()) return@button
            send(JSONObject().put("text", value.take(500)))
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        if (teacher) {
            buttons.addView(Ui.button(this, tr("Kunini belgilash"), primary = false) { markDay() },
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { leftMargin = Ui.dp(this@ThreadActivity, 8) })
        }
        box.addView(buttons)
        page.addView(box)
        if (bySms) {
            gap(8)
            page.addView(text(tr("Tarbiyachining ilovasi yoʻq: xabaringiz SMS boʻlib boradi."), 13f, R.color.text_second))
        }
    }

    private fun act(path: String) {
        call("POST", path) { reply -> if (!failed(reply)) load() }
    }

    private fun send(body: JSONObject) {
        call("POST", "kinder/enrollments/$enrollment/replies/", body) { reply -> if (!failed(reply)) load() }
    }

    private fun answer(noteId: String) {
        ask(tr("Javob"), tr("Masalan: Tushundim, bugun mastava beraman."), tr("Yuborish")) { value ->
            send(JSONObject().put("text", value.take(500)).put("note", noteId))
        }
    }

    /** The teacher's quick marks: ate, slept, mood. */
    private fun markDay() {
        val marks = Kinder.marks()
        AlertDialog.Builder(this)
            .setTitle(tr("Kunini belgilash"))
            .setItems(marks.map { it.second }.toTypedArray()) { _, which ->
                val (kind, text) = marks[which]
                send(JSONObject().put("kind", kind).put("text", text))
            }
            .setNegativeButton(tr("Bekor qilish"), null)
            .show()
    }
}
