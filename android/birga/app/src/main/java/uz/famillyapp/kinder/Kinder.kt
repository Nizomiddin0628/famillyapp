package uz.famillyapp.kinder

import uz.famillyapp.R
import uz.famillyapp.Ui
import uz.famillyapp.parent.Texts
import uz.famillyapp.tr

import android.app.Activity
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import org.json.JSONArray
import org.json.JSONObject

/**
 * Bogʻcha va maktab (0.12): what the parents' and the teacher's screens share. The server is
 * kinder/ (backend): a group with a 6-letter code, a child's enrollment in it (or a teacher by
 * SMS), the parents' notes (food, medicine, pick-up, absent, other), the replies, attendance.
 */
object Kinder {
    const val FOOD = "food"
    const val MEDICINE = "medicine"
    const val PICKUP = "pickup"
    const val ABSENT = "absent"
    const val OTHER = "other"
    val KINDS = listOf(FOOD, MEDICINE, PICKUP, ABSENT, OTHER)

    fun kindName(kind: String): String = when (kind) {
        FOOD -> tr("Ovqat")
        MEDICINE -> tr("Dori")
        PICKUP -> tr("Olib ketish")
        ABSENT -> tr("Kelmaydi")
        "allergy" -> tr("Allergiya")
        else -> tr("Boshqa")
    }

    /** The tint of a kind's mark. */
    fun kindTint(kind: String): Int = when (kind) {
        FOOD -> R.color.saffron_tint
        MEDICINE -> R.color.rose_tint
        PICKUP -> R.color.teal_tint
        ABSENT -> R.color.violet_tint
        else -> R.color.brand_tint
    }

    fun groupKind(kind: String): String = if (kind == "school") tr("maktab") else tr("bogʻcha")

    /** A note in one line, as the teacher reads it ("Sutli guruch boʻtqa bermang · bugun"). */
    fun noteLine(note: JSONObject): String {
        val parts = ArrayList<String>()
        val items = note.optJSONArray("items")?.let { list -> (0 until list.length()).map { list.optString(it) } }.orEmpty()
        val time = note.optString("at_time").take(5)
        when (note.optString("kind")) {
            FOOD -> if (items.isNotEmpty()) parts.add(tr("{0} bermang", items.joinToString(", ")))
            MEDICINE -> parts.add(listOf(note.optString("medicine"), note.optString("dose")).filter { it.isNotBlank() }.joinToString(", ") +
                if (time.isNotEmpty()) tr(", soat {0}", time) else "")
            PICKUP -> parts.add(note.optString("person") + if (time.isNotEmpty()) tr(", soat {0}", time) else "")
            ABSENT -> parts.add(if (note.isNull("until")) tr("bugun kelmaydi") else tr("{0} gacha kelmaydi", Texts.day(note.optString("until"))))
        }
        note.optString("text").takeIf { it.isNotBlank() }?.let { parts.add(it) }
        return parts.filter { it.isNotBlank() }.joinToString(". ")
    }

    fun spanName(note: JSONObject): String = when (note.optString("span")) {
        "always" -> tr("doim")
        "days" -> if (note.isNull("until")) tr("bir necha kun") else tr("{0} gacha", Texts.day(note.optString("until")))
        else -> tr("faqat bugun")
    }

    /** What happened to a note, for the parent: delivered, seen, given, answered. */
    fun noteStatus(note: JSONObject, bySms: Boolean, answered: Boolean): String {
        val parts = ArrayList<String>()
        when {
            !note.isNull("done_at") -> parts.add(tr("Bajarildi {0}", Texts.clock(note.optString("done_at"))))
            !note.isNull("seen_at") -> parts.add(tr("Koʻrdi {0}", Texts.clock(note.optString("seen_at"))))
            bySms && !note.isNull("sms_sent_at") -> parts.add(tr("SMS yuborildi {0}", Texts.clock(note.optString("sms_sent_at"))))
            bySms -> parts.add(tr("SMS yuborilmoqda"))
            else -> parts.add(tr("Yetkazildi {0}", Texts.clock(note.optString("created_at"))))
        }
        if (answered) parts.add(tr("javob berdi"))
        return parts.joinToString(" · ")
    }

    fun list(array: JSONArray?): List<JSONObject> =
        if (array == null) emptyList() else (0 until array.length()).mapNotNull { array.optJSONObject(it) }

    fun strings(array: JSONArray?): List<String> =
        if (array == null) emptyList() else (0 until array.length()).map { array.optString(it) }

    /** A small coloured label: a kind, a count. */
    fun pill(activity: Activity, text: String, tint: Int, ink: Int = R.color.text): TextView =
        Ui.label(activity, text, 12f, ink, weight = 700).apply {
            background = Ui.rounded(activity, tint, 10)
            setPadding(Ui.dp(activity, 10), Ui.dp(activity, 4), Ui.dp(activity, 10), Ui.dp(activity, 4))
        }

    /** A choice among a few: the picked one filled, a tap picks. */
    fun chips(activity: Activity, options: List<Pair<String, String>>, picked: Set<String>, onTap: (String) -> Unit): View {
        val row = uz.famillyapp.Flow(activity, 6)
        for ((code, name) in options) {
            val on = code in picked
            row.addView(Ui.label(activity, name, 14f, if (on) R.color.on_brand else R.color.brand_text, weight = 600).apply {
                gravity = Gravity.CENTER
                minHeight = Ui.dp(activity, 44)
                setPadding(Ui.dp(activity, 14), 0, Ui.dp(activity, 14), 0)
                background = Ui.rounded(activity, if (on) R.color.brand else R.color.brand_tint, 12)
                contentDescription = name + if (on) tr(", tanlangan") else ""
                Ui.tap(this, 12, onDark = on) { onTap(code) }
            })
        }
        return row
    }

    /** A note as a card: kind and time, the text, its status; [actions] under it (the teacher's buttons). */
    fun noteCard(activity: Activity, note: JSONObject, status: String, child: String = "", actions: List<Pair<String, () -> Unit>> = emptyList()): LinearLayout {
        val card = Ui.card(activity)
        val head = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val kind = note.optString("kind")
        head.addView(pill(activity, kindName(kind) + " · " + spanName(note), kindTint(kind)))
        head.addView(View(activity), LinearLayout.LayoutParams(0, 1, 1f))
        head.addView(Ui.label(activity, Texts.clock(note.optString("created_at")), 13f, R.color.text_second))
        card.addView(head)
        card.addView(Ui.gap(activity, 8))
        if (child.isNotEmpty()) card.addView(Ui.label(activity, child, 16f, weight = 700))
        card.addView(Ui.label(activity, noteLine(note), 15f))
        if (status.isNotEmpty()) {
            card.addView(Ui.gap(activity, 6))
            card.addView(Ui.label(activity, status, 13f, R.color.text_second))
        }
        if (actions.isNotEmpty()) {
            card.addView(Ui.gap(activity, 10))
            val buttons = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
            for ((index, action) in actions.withIndex()) {
                val (name, onTap) = action
                buttons.addView(Ui.button(activity, name, primary = index == 0) { onTap() },
                    LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { if (index > 0) leftMargin = Ui.dp(activity, 8) })
            }
            card.addView(buttons)
        }
        card.contentDescription = "${kindName(kind)}. ${noteLine(note)}. $status"
        return card
    }

    /** A message (or the teacher's mark) as a bubble: mine on the right in the brand tint. */
    fun bubble(activity: Activity, reply: JSONObject, mine: Boolean): View {
        val box = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.rounded(activity, if (mine) R.color.brand_tint else R.color.card, 14)
            setPadding(Ui.dp(activity, 14), Ui.dp(activity, 10), Ui.dp(activity, 14), Ui.dp(activity, 10))
        }
        val kind = reply.optString("kind")
        if (kind != "text") box.addView(Ui.label(activity, markName(kind), 12f, R.color.brand_text, weight = 700))
        box.addView(Ui.label(activity, reply.optString("text"), 15f))
        val who = reply.optString("author")
        box.addView(Ui.label(activity, listOf(who, Texts.clock(reply.optString("created_at"))).filter { it.isNotBlank() }.joinToString(" · "), 12f, R.color.text_second))
        val line = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = if (mine) Gravity.END else Gravity.START
        }
        line.addView(box, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            if (mine) leftMargin = Ui.dp(activity, 48) else rightMargin = Ui.dp(activity, 48)
        })
        return line
    }

    fun markName(kind: String): String = when (kind) {
        "meal" -> tr("Ovqatlanish")
        "sleep" -> tr("Uyqu")
        "mood" -> tr("Kayfiyat")
        else -> tr("Xabar")
    }

    /** The teacher's quick marks of a child's day. */
    fun marks(): List<Pair<String, String>> = listOf(
        "meal" to tr("Tushlikni toʻliq yedi"),
        "meal" to tr("Tushlikni kam yedi"),
        "meal" to tr("Tushlikni yemadi"),
        "sleep" to tr("Yaxshi uxladi"),
        "sleep" to tr("Uxlamadi"),
        "mood" to tr("Kayfiyati yaxshi"),
        "mood" to tr("Bugun xafa boʻldi"),
    )

    fun attendanceLine(attendance: JSONObject?): String {
        if (attendance == null) return tr("Hali belgilanmagan")
        return when (attendance.optString("status")) {
            "present" -> tr("Keldi {0}", Texts.clock(attendance.optString("arrived_at")))
            "left" -> tr("Olib ketildi {0}", Texts.clock(attendance.optString("left_at"))) +
                attendance.optString("picked_by").takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty()
            "absent" -> tr("Kelmadi")
            else -> ""
        }
    }
}
