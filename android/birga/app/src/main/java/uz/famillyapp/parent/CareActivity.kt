package uz.famillyapp.parent

import uz.famillyapp.tr

import uz.famillyapp.R
import uz.famillyapp.Ui

import android.app.AlertDialog
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.os.Bundle
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.LocalTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * A child's medicines, doctor's visits and vaccines (Dori, shifokor va emlash): today's doses and
 * who marked them, the medicines with their times, the visits to come, and the last two weeks.
 * The child's phone reminds the child at each time; the parents are told when a dose was not
 * marked half an hour later, and the day and the hour before a visit. Grandparents may look and
 * mark a dose given; changes are for parents.
 */
class CareActivity : Screen() {
    private val child by lazy { intent.getStringExtra("child").orEmpty() }
    private val name by lazy { intent.getStringExtra("name").orEmpty() }
    private val parent by lazy { intent.getStringExtra("parent") != "0" }
    private var care = JSONObject()
    private var loaded = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        loading(tr("Dori, shifokor va emlash"))
    }

    override fun onResume() {
        super.onResume()
        load() // a reminder may have been answered on the child's phone meanwhile
    }

    private fun load() {
        call("GET", "children/$child/care/") { reply ->
            if (!reply.ok) {
                if (!loaded) trouble(tr("Dori, shifokor va emlash"), reply) { load() } else failed(reply)
                return@call
            }
            loaded = true
            care = reply.obj ?: JSONObject()
            draw()
        }
    }

    private fun objects(key: String): List<JSONObject> {
        val array = care.optJSONArray(key) ?: JSONArray()
        return (0 until array.length()).map { array.getJSONObject(it) }
    }

    private fun draw() {
        clear()
        title(tr("Dori, shifokor va emlash"))
        page.addView(text(tr("{0} telefoni har bir dori vaqtida eslatadi. Belgilanmasa, yarim soatdan keyin sizga xabar keladi.", name), 14f, R.color.text_second))
        gap(16)
        today()
        medicines()
        visits()
        history()
    }

    // --- Today ---

    private fun today() {
        groupTitle(tr("Bugun"))
        val doses = objects("doses")
        if (doses.isEmpty()) {
            page.addView(text(tr("Bugun dori yoʻq."), 15f, R.color.text_second))
            gap(18)
            return
        }
        val group = group()
        doses.forEachIndexed { index, dose ->
            val state = dose.optString("state")
            val (hint, tint) = when (state) {
                "taken" -> (if (dose.optString("by") == "parent") tr("Berildi, {0}", Texts.clock(dose.optString("taken_at")))
                    else tr("Ichdi, {0} · telefonda belgiladi", Texts.clock(dose.optString("taken_at")))) to R.color.teal_tint
                "late" -> tr("Hali ichilmagan. Bergan boʻlsangiz, bosib belgilang.") to R.color.rose_tint
                else -> tr("Vaqti kelmagan") to R.color.bg
            }
            val what = listOf(dose.optString("name"), dose.optString("dose")).filter { it.isNotBlank() }.joinToString(", ")
            group.addView(line(R.drawable.ic_pill, tint, "${dose.optString("time")}  $what", hint = hint,
                end = if (state == "taken") iconBox(R.drawable.ic_check, R.color.teal_tint, 28) else null,
                last = index == doses.lastIndex,
                onTap = if (state == "taken") null else ({ give(dose) })))
        }
        page.addView(group)
        gap(18)
    }

    private fun give(dose: JSONObject) {
        confirm(tr("{0}, soat {1}: berildi deb belgilansinmi?", dose.optString("name"), dose.optString("time")), tr("Berildi")) {
            val body = JSONObject().put("medicine", dose.optString("medicine")).put("date", dose.optString("date")).put("time", dose.optString("time"))
            call("POST", "children/$child/doses/", body) { reply ->
                if (failed(reply)) return@call
                toast(tr("Belgilandi"))
                load()
            }
        }
    }

    // --- Medicines ---

    private fun medicines() {
        groupTitle(tr("Dorilar"))
        val group = group()
        val medicines = objects("medicines")
        if (medicines.isEmpty()) {
            group.addView(line(R.drawable.ic_pill, R.color.bg, tr("Hali dori yoʻq"),
                hint = tr("Dori, uning miqdori va ichish vaqtlarini qoʻshing. Bola telefoni har vaqtda eslatadi."), chevron = false, last = !parent))
        }
        medicines.forEachIndexed { index, medicine ->
            val active = medicine.optBoolean("active")
            val times = (0 until (medicine.optJSONArray("times")?.length() ?: 0)).map { medicine.getJSONArray("times").optString(it) }
            val end = medicine.optString("end_date").takeIf { it.isNotEmpty() && it != "null" }
            val parts = listOf(
                medicine.optString("dose"),
                times.joinToString(", "),
                when {
                    !medicine.isNull("stopped_at") -> tr("toʻxtatilgan")
                    !active -> tr("tugagan")
                    end != null -> tr("{0} gacha", Texts.day(end))
                    else -> tr("muddatsiz")
                },
            ).filter { it.isNotBlank() }
            group.addView(line(R.drawable.ic_pill, if (active) R.color.rose_tint else R.color.bg, medicine.optString("name"),
                hint = parts.joinToString(" · "), last = index == medicines.lastIndex && !parent,
                onTap = if (parent) ({ medicineMenu(medicine) }) else null))
        }
        if (parent) {
            group.addView(line(R.drawable.ic_edit, R.color.brand_tint, tr("Dori qoʻshish"), last = true) { medicineForm(null) })
        }
        page.addView(group)
        gap(18)
    }

    private fun medicineMenu(medicine: JSONObject) {
        val id = medicine.optString("id")
        val stopped = !medicine.isNull("stopped_at")
        val options = listOf(
            tr("Oʻzgartirish"),
            if (stopped) tr("Yana boshlash") else tr("Toʻxtatish"),
            tr("Oʻchirish"),
        )
        AlertDialog.Builder(this)
            .setTitle(medicine.optString("name"))
            .setItems(options.toTypedArray()) { _, which ->
                when (which) {
                    0 -> medicineForm(medicine)
                    1 -> patch("medicines/$id/", JSONObject().put("stopped", !stopped))
                    2 -> confirm(tr("{0} va uning tarixi oʻchirilsinmi? Tarixni saqlash uchun «Toʻxtatish»ni tanlang.", medicine.optString("name")), tr("Oʻchirish")) {
                        call("DELETE", "children/$child/medicines/$id/") { reply -> if (!failed(reply)) load() }
                    }
                }
            }
            .setNegativeButton(tr("Bekor qilish"), null)
            .show()
    }

    /** Name, how much, the times of the day, how many days, a note. [medicine] null = a new one. */
    private fun medicineForm(medicine: JSONObject?) {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dp(this@CareActivity, 20), Ui.dp(this@CareActivity, 8), Ui.dp(this@CareActivity, 20), 0)
        }
        fun add(view: View) {
            box.addView(view, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = Ui.dp(this@CareActivity, 10)
            })
        }
        val nameField = field(tr("Dori nomi"), medicine?.optString("name").orEmpty(), max = 80)
        val doseField = field(tr("Miqdori, masalan 1 tabletka yoki 5 ml"), medicine?.optString("dose").orEmpty(), max = 60)
        // A new medicine: how many days. One that is being taken: how many more from today (a course
        // made longer by the doctor; until 0.12.1 that took deleting the medicine with its history).
        val daysField = field(
            if (medicine == null) tr("Necha kun? Boʻsh qolsa, toʻxtatguningizcha") else tr("Bugundan yana necha kun? Boʻsh qolsa, muddat oʻzgarmaydi"),
            "", Kind.NUMBER,
        )
        val noteField = field(tr("Izoh, masalan ovqatdan keyin"), medicine?.optString("note").orEmpty())
        val times = (0 until (medicine?.optJSONArray("times")?.length() ?: 0)).map { medicine!!.getJSONArray("times").optString(it) }.toMutableList()
        if (times.isEmpty()) times += "08:00"
        val timesRow = uz.famillyapp.Flow(this, 6)
        fun drawTimes() {
            timesRow.removeAllViews()
            for (time in times.sorted()) {
                val chip = Ui.label(this, "$time  ×", 15f, R.color.brand_text, weight = 600).apply {
                    minHeight = Ui.dp(this@CareActivity, 44)
                    gravity = android.view.Gravity.CENTER
                    setPadding(Ui.dp(this@CareActivity, 14), 0, Ui.dp(this@CareActivity, 14), 0)
                    background = Ui.rounded(this@CareActivity, R.color.brand_tint, 12)
                    contentDescription = tr("{0} ni olib tashlash", time)
                }
                Ui.tap(chip, 12) { if (times.size > 1) { times.remove(time); drawTimes() } }
                timesRow.addView(chip)
            }
            if (times.size < 8) {
                val plus = Ui.label(this, tr("+ vaqt"), 15f, R.color.on_brand, weight = 600).apply {
                    minHeight = Ui.dp(this@CareActivity, 44)
                    gravity = android.view.Gravity.CENTER
                    setPadding(Ui.dp(this@CareActivity, 14), 0, Ui.dp(this@CareActivity, 14), 0)
                    background = Ui.rounded(this@CareActivity, R.color.brand, 12)
                }
                Ui.tap(plus, 12, onDark = true) {
                    TimePickerDialog(this, { _, hour, minute ->
                        val time = "%02d:%02d".format(hour, minute)
                        if (time !in times) times += time
                        drawTimes()
                    }, 20, 0, true).show()
                }
                timesRow.addView(plus)
            }
        }
        drawTimes()
        add(nameField)
        add(doseField)
        add(text(tr("Ichish vaqtlari"), 14f, R.color.text_second, weight = 600))
        add(timesRow)
        add(daysField)
        add(noteField)
        val dialog = AlertDialog.Builder(this)
            .setTitle(if (medicine == null) tr("Yangi dori") else tr("Dorini oʻzgartirish"))
            .setView(android.widget.ScrollView(this).apply { addView(box) })
            .setPositiveButton(tr("Saqlash"), null)
            .setNegativeButton(tr("Bekor qilish"), null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val name = nameField.text.toString().trim()
                if (name.isEmpty()) {
                    nameField.error = tr("Dori nomini yozing")
                    return@setOnClickListener
                }
                val body = JSONObject()
                    .put("name", name)
                    .put("dose", doseField.text.toString().trim())
                    .put("note", noteField.text.toString().trim())
                    .put("times", JSONArray(times.sorted()))
                val today = LocalDate.now()
                if (medicine == null) body.put("start_date", today.toString())
                val days = daysField.text.toString().toIntOrNull()
                if (days != null && days > 0) body.put("end_date", today.plusDays(days - 1L).toString())
                dialog.dismiss()
                if (medicine == null) {
                    call("POST", "children/$child/medicines/", body) { reply ->
                        if (failed(reply)) return@call
                        toast(tr("Dori qoʻshildi. {0} telefoniga bir necha daqiqada yetadi.", this.name))
                        load()
                    }
                } else {
                    patch("medicines/${medicine.optString("id")}/", body)
                }
            }
        }
        dialog.show()
    }

    // --- Visits and vaccines ---

    private fun visits() {
        groupTitle(tr("Shifokor qabuli va emlash"))
        val group = group()
        val visits = objects("appointments")
        if (visits.isEmpty()) {
            group.addView(line(R.drawable.ic_heart, R.color.bg, tr("Rejada qabul yoʻq"),
                hint = tr("Qoʻshsangiz, bir kun va bir soat oldin sizga, kechqurun va bir soat oldin bolaga eslatiladi."),
                chevron = false, last = !parent))
        }
        visits.forEachIndexed { index, visit ->
            val vaccine = visit.optString("kind") == "vaccine"
            val past = moment(visit)?.isBefore(OffsetDateTime.now()) == true
            val hint = listOf(when_(visit), visit.optString("place")).filter { it.isNotBlank() }.joinToString(" · ") +
                if (past) "\n" + tr("Boʻldimi? Bosib belgilang.") else ""
            group.addView(line(if (vaccine) R.drawable.ic_shield else R.drawable.ic_heart, if (vaccine) R.color.teal_tint else R.color.rose_tint,
                if (vaccine) tr("Emlash: {0}", visit.optString("title")) else visit.optString("title"),
                hint = hint, last = index == visits.lastIndex && !parent,
                onTap = if (parent) ({ visitMenu(visit) }) else null))
        }
        if (parent) {
            group.addView(line(R.drawable.ic_heart, R.color.brand_tint, tr("Shifokor qabulini qoʻshish"), last = false) { visitForm("doctor") })
            group.addView(line(R.drawable.ic_shield, R.color.brand_tint, tr("Emlash qoʻshish"), last = true) { visitForm("vaccine") })
        }
        page.addView(group)
        gap(18)
    }

    private fun moment(visit: JSONObject): OffsetDateTime? = try {
        OffsetDateTime.parse(visit.optString("at"))
    } catch (e: Exception) {
        null
    }

    private fun when_(visit: JSONObject): String {
        val at = moment(visit)?.atZoneSameInstant(ZoneId.systemDefault()) ?: return ""
        return tr("{0}, soat {1}", Texts.date(at.toLocalDate()), "%02d:%02d".format(at.hour, at.minute))
    }

    private fun visitMenu(visit: JSONObject) {
        val id = visit.optString("id")
        val options = listOf(tr("Boʻldi deb belgilash"), tr("Vaqtini oʻzgartirish"), tr("Oʻchirish"))
        AlertDialog.Builder(this)
            .setTitle(visit.optString("title"))
            .setItems(options.toTypedArray()) { _, which ->
                when (which) {
                    0 -> patch("appointments/$id/", JSONObject().put("done", true))
                    1 -> pickMoment(moment(visit)?.atZoneSameInstant(ZoneId.systemDefault())) { at ->
                        patch("appointments/$id/", JSONObject().put("at", at.toOffsetDateTime().toString()))
                    }
                    2 -> confirm(tr("{0} oʻchirilsinmi?", visit.optString("title")), tr("Oʻchirish")) {
                        call("DELETE", "children/$child/appointments/$id/") { reply -> if (!failed(reply)) load() }
                    }
                }
            }
            .setNegativeButton(tr("Bekor qilish"), null)
            .show()
    }

    /** What and where, then the day and the hour. */
    private fun visitForm(kind: String) {
        val vaccine = kind == "vaccine"
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dp(this@CareActivity, 20), Ui.dp(this@CareActivity, 8), Ui.dp(this@CareActivity, 20), 0)
        }
        val titleField: EditText = field(if (vaccine) tr("Qanday emlash, masalan qizamiq") else tr("Qaysi shifokor, masalan tish shifokori"), max = 100)
        val placeField: EditText = field(tr("Qayerda, masalan 3-poliklinika"))
        for (view in listOf(titleField, placeField)) {
            box.addView(view, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = Ui.dp(this@CareActivity, 10)
            })
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle(if (vaccine) tr("Emlash") else tr("Shifokor qabuli"))
            .setView(box)
            .setPositiveButton(tr("Kuni va vaqti"), null)
            .setNegativeButton(tr("Bekor qilish"), null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val title = titleField.text.toString().trim()
                if (title.isEmpty()) {
                    titleField.error = tr("Nomini yozing")
                    return@setOnClickListener
                }
                dialog.dismiss()
                pickMoment(null) { at ->
                    val body = JSONObject()
                        .put("kind", kind)
                        .put("title", title)
                        .put("place", placeField.text.toString().trim())
                        .put("at", at.toOffsetDateTime().toString())
                    call("POST", "children/$child/appointments/", body) { reply ->
                        if (failed(reply)) return@call
                        toast(tr("Qoʻshildi. Eslatmalar oʻz vaqtida keladi."))
                        load()
                    }
                }
            }
        }
        dialog.show()
    }

    private fun pickMoment(start: ZonedDateTime?, done: (ZonedDateTime) -> Unit) {
        val first = start ?: ZonedDateTime.now().plusDays(1).withHour(9).withMinute(0)
        DatePickerDialog(this, { _, year, month, day ->
            TimePickerDialog(this, { _, hour, minute ->
                done(ZonedDateTime.of(LocalDate.of(year, month + 1, day), LocalTime.of(hour, minute), ZoneId.systemDefault()))
            }, first.hour, first.minute, true).show()
        }, first.year, first.monthValue - 1, first.dayOfMonth).apply {
            datePicker.minDate = System.currentTimeMillis() - 24 * 60 * 60_000L
        }.show()
    }

    // --- The last two weeks ---

    private fun history() {
        val doses = objects("history")
        val done = objects("done")
        if (doses.isEmpty() && done.isEmpty()) return
        groupTitle(tr("Tarix"))
        val group = group()
        val days = doses.groupBy { it.optString("date") }.entries.toList()
        val rows = days.size + done.size
        var row = 0
        for ((day, list) in days) {
            row++
            val taken = list.count { it.optString("state") == "taken" }
            val missed = list.filter { it.optString("state") != "taken" }
                .sortedBy { it.optString("time") }
                .joinToString(", ") { "${it.optString("time")} ${it.optString("name")}" }
            val hint = tr("{0} tadan {1} tasi ichildi", list.size, taken) + if (missed.isNotEmpty()) "\n" + tr("Ichilmagan: {0}", missed) else ""
            group.addView(line(R.drawable.ic_pill, if (missed.isEmpty()) R.color.teal_tint else R.color.rose_tint, Texts.day(day),
                hint = hint, chevron = false, last = row == rows))
        }
        for (visit in done) {
            row++
            val vaccine = visit.optString("kind") == "vaccine"
            group.addView(line(if (vaccine) R.drawable.ic_shield else R.drawable.ic_heart, R.color.bg,
                if (vaccine) tr("Emlash: {0}", visit.optString("title")) else visit.optString("title"),
                hint = listOf(when_(visit), visit.optString("place")).filter { it.isNotBlank() }.joinToString(" · "),
                chevron = false, last = row == rows))
        }
        page.addView(group)
        gap(18)
    }

    private fun patch(path: String, body: JSONObject) {
        call("PATCH", "children/$child/$path", body) { reply ->
            if (failed(reply)) return@call
            load()
        }
    }
}
