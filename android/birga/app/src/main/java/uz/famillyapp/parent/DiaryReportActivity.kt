package uz.famillyapp.parent

import uz.famillyapp.tr

import uz.famillyapp.R
import uz.famillyapp.Ui
import uz.famillyapp.child.Diary
import uz.famillyapp.child.DiaryLesson

import android.app.AlertDialog
import android.os.Bundle
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

/**
 * A child's Kundalik for the parents: each subject's average, the week's timetable, homework and the
 * latest marks. Parents fill it in (subjects, the week, homework, marks); the child adds homework and
 * marks from the phone, and a mark the child adds comes as a notification. Grandparents may look.
 */
class DiaryReportActivity : Screen() {
    private val child by lazy { intent.getStringExtra("child").orEmpty() }
    private val name by lazy { intent.getStringExtra("name").orEmpty() }
    private val parent by lazy { intent.getStringExtra("parent") != "0" }
    private var data = JSONObject()
    private var loaded = false
    private var weekday = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        weekday = savedInstanceState?.getInt("weekday") ?: 0
        loading(tr("Kundalik"))
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt("weekday", weekday)
    }

    override fun onResume() {
        super.onResume()
        load()
    }

    private fun load() {
        call("GET", "children/$child/diary/") { reply ->
            if (!reply.ok) {
                if (!loaded) trouble(tr("Kundalik"), reply) { load() } else failed(reply)
                return@call
            }
            loaded = true
            data = reply.obj ?: JSONObject()
            draw()
        }
    }

    /** Every change answers with the whole diary. */
    private fun send(method: String, path: String, body: JSONObject? = null, done: String = tr("Saqlandi")) {
        call(method, "children/$child/diary/$path", body) { reply ->
            if (failed(reply)) return@call
            data = reply.obj ?: data
            toast(done)
            draw()
        }
    }

    private fun objects(key: String): List<JSONObject> {
        val array = data.optJSONArray(key) ?: JSONArray()
        return (0 until array.length()).map { array.getJSONObject(it) }
    }

    private fun subjects() = objects("subjects")
    private fun subjectName(id: String) = subjects().firstOrNull { it.optString("id") == id }?.optString("name").orEmpty()
    private fun timetable() = objects("timetable").map { DiaryLesson(it.optInt("weekday"), it.optInt("position"), it.optString("subject")) }
    private fun todayDate() = data.optString("today").ifEmpty { LocalDate.now().toString() }

    private fun dayName(day: Int): String = when (day) {
        1 -> tr("Dushanba")
        2 -> tr("Seshanba")
        3 -> tr("Chorshanba")
        4 -> tr("Payshanba")
        5 -> tr("Juma")
        else -> tr("Shanba")
    }

    private fun shortDay(day: Int): String = when (day) {
        1 -> tr("Du")
        2 -> tr("Se")
        3 -> tr("Ch")
        4 -> tr("Pa")
        5 -> tr("Ju")
        else -> tr("Sh")
    }

    /** "Bugun", "Ertaga", "Kecha", else "15-dekabr, seshanba". */
    private fun dayText(date: String): String {
        val today = LocalDate.parse(todayDate())
        return when (date) {
            today.toString() -> tr("Bugun")
            today.plusDays(1).toString() -> tr("Ertaga")
            today.minusDays(1).toString() -> tr("Kecha")
            else -> Texts.day(date)
        }
    }

    private fun toneTint(value: Double): Int = when (Diary.tone(value)) {
        2 -> R.color.teal_tint
        1 -> R.color.saffron_tint
        else -> R.color.rose_tint
    }

    private fun pick(question: String, items: List<String>, onPick: (Int) -> Unit) {
        AlertDialog.Builder(this)
            .setTitle(question)
            .setItems(items.toTypedArray()) { _, which -> onPick(which) }
            .setNegativeButton(tr("Bekor qilish"), null)
            .show()
    }

    /** Asks for a subject first; without subjects, asks to add one. */
    private fun pickSubject(question: String, onPick: (String) -> Unit) {
        val all = subjects()
        if (all.isEmpty()) {
            notice(tr("Avval fan qoʻshing"), error = true)
            return
        }
        pick(question, all.map { it.optString("name") }) { onPick(all[it].optString("id")) }
    }

    private fun saveWeek(week: List<DiaryLesson>) {
        val lessons = JSONArray()
        for (lesson in week) lessons.put(JSONObject().put("weekday", lesson.weekday).put("position", lesson.position).put("subject", lesson.subject))
        send("PUT", "timetable/", JSONObject().put("lessons", lessons))
    }

    private fun draw() {
        clear()
        title(tr("Kundalik"))
        page.addView(text(tr("{0}ning maktab kundaligi: fanlar, dars jadvali, uy vazifasi va baholar. Bola uy vazifasi va bahoni oʻz telefonidan ham yozadi, yangi baho sizga bildirishnoma boʻlib keladi.", name), 14f, R.color.text_second))
        gap(16)
        val subjects = subjects()
        if (subjects.isEmpty()) {
            val box = group()
            box.addView(line(R.drawable.ic_school, R.color.teal_tint, tr("Kundalikni boshlash"),
                hint = if (parent) tr("Avval maktabdagi fanlarni qoʻshing: Matematika, Ona tili...") else tr("Ota-onasi hali fanlarni kiritmagan"),
                last = true, onTap = if (parent) ({ addSubject() }) else null))
            page.addView(box)
            gap(12)
            page.addView(text(tr("Bu Birga ichidagi kundalik. Kundalik.com saytidagi baholarni oʻzi olib kelishi keyingi bosqichda."), 13f, R.color.text_second))
            return
        }

        // --- Averages ---
        groupTitle(tr("Oʻrtacha baho (soʻnggi 90 kun)"))
        val averages = group()
        for ((i, subject) in subjects.withIndex()) {
            val count = subject.optInt("grades")
            val average = if (subject.isNull("average")) null else subject.optDouble("average")
            averages.addView(line(R.drawable.ic_star, average?.let { toneTint(it) } ?: R.color.bg, subject.optString("name"),
                hint = if (count == 0) tr("Hali baho yoʻq") else tr("{0} ta baho", count),
                value = Diary.averageText(average), chevron = false, last = i == subjects.lastIndex))
        }
        page.addView(averages)
        gap(18)

        // --- The week ---
        val week = timetable()
        val school = Diary.schoolDay(todayDate())
        if (weekday !in 1..Diary.DAYS) weekday = Diary.weekday(school)
        groupTitle(tr("Dars jadvali"))
        page.addView(choices((1..Diary.DAYS).map { it.toString() to shortDay(it) }, weekday.toString()) { picked ->
            weekday = picked.toInt()
            draw()
        })
        gap(8)
        val day = Diary.lessons(week, weekday)
        val dayBox = group()
        if (day.isEmpty()) dayBox.addView(text(tr("{0} kuni dars kiritilmagan", dayName(weekday)), 15f, R.color.text_second))
        for ((i, lesson) in day.withIndex()) {
            dayBox.addView(line(R.drawable.ic_book, R.color.bg, "${lesson.position}. ${subjectName(lesson.subject)}",
                last = i == day.lastIndex && !parent,
                onTap = if (parent) ({ changeLesson(week, lesson) }) else null))
        }
        if (parent) {
            val next = Diary.nextPosition(week, weekday)
            if (next != null) {
                dayBox.addView(line(R.drawable.ic_edit, R.color.brand_tint, tr("Dars qoʻshish"), hint = tr("{0}-dars", next), last = true) {
                    pickSubject(tr("{0}, {1}-dars", dayName(weekday), next)) { subject -> saveWeek(Diary.place(week, weekday, next, subject)) }
                })
            }
        }
        page.addView(dayBox)
        gap(18)

        // --- Homework ---
        val today = todayDate()
        val homework = objects("homework")
        val open = homework.filter { !it.optBoolean("done") && it.optString("due_date") >= today }
        val rest = homework.filter { it !in open }.sortedByDescending { it.optString("due_date") }
        groupTitle(tr("Uy vazifasi"))
        val homeworkBox = group()
        if (homework.isEmpty()) homeworkBox.addView(text(tr("Hozircha uy vazifasi yoʻq"), 15f, R.color.text_second))
        val shown = open + rest
        for ((i, item) in shown.withIndex()) {
            val done = item.optBoolean("done")
            val late = !done && item.optString("due_date") < today
            val hint = listOfNotNull(
                dayText(item.optString("due_date")),
                when {
                    done -> tr("bajarildi")
                    late -> tr("bajarilmagan")
                    else -> null
                },
                if (item.optBoolean("by_child")) tr("bola yozgan") else null,
                item.optString("from_class").takeIf { it.isNotEmpty() }?.let { tr("oʻqituvchidan: {0}", it) },
            ).joinToString(" · ")
            homeworkBox.addView(line(if (done) R.drawable.ic_check else R.drawable.ic_tasks,
                when {
                    done -> R.color.teal_tint
                    late -> R.color.rose_tint
                    else -> R.color.saffron_tint
                },
                "${subjectName(item.optString("subject"))}: ${item.optString("text")}", hint = hint,
                last = i == shown.lastIndex, onTap = if (parent) ({ changeHomework(item) }) else null))
        }
        page.addView(homeworkBox)
        if (parent) {
            gap(10)
            page.addView(Ui.button(this, tr("Uy vazifasi qoʻshish"), primary = false) { addHomework() })
        }
        gap(18)

        // --- Marks ---
        val grades = objects("grades")
        groupTitle(tr("Soʻnggi baholar (30 kun)"))
        val gradeBox = group()
        if (grades.isEmpty()) gradeBox.addView(text(tr("Hali baho yoʻq"), 15f, R.color.text_second))
        for ((i, grade) in grades.withIndex()) {
            val value = grade.optInt("value")
            val hint = listOf(dayText(grade.optString("date")), grade.optString("note"), if (grade.optBoolean("by_child")) tr("bola qoʻshgan") else "")
                .filter { it.isNotEmpty() }.joinToString(" · ")
            gradeBox.addView(line(R.drawable.ic_star, toneTint(value.toDouble()), subjectName(grade.optString("subject")), hint = hint,
                value = value.toString(), last = i == grades.lastIndex,
                onTap = if (parent) ({ confirm(tr("Bu bahoni oʻchirasizmi?"), tr("Oʻchirish")) { send("DELETE", "grades/${grade.optString("id")}/", done = tr("Oʻchirildi")) } }) else null))
        }
        page.addView(gradeBox)
        if (parent) {
            gap(10)
            page.addView(Ui.button(this, tr("Baho qoʻshish"), primary = false) { addGrade() })
        }
        gap(18)

        // --- Subjects ---
        if (parent) {
            groupTitle(tr("Fanlar"))
            val subjectBox = group()
            for (subject in subjects) {
                subjectBox.addView(line(R.drawable.ic_school, R.color.bg, subject.optString("name")) { changeSubject(subject) })
            }
            subjectBox.addView(line(R.drawable.ic_edit, R.color.brand_tint, tr("Fan qoʻshish"), last = true) { addSubject() })
            page.addView(subjectBox)
            gap(12)
        }
        page.addView(text(tr("Bu Birga ichidagi kundalik. Kundalik.com saytidagi baholarni oʻzi olib kelishi keyingi bosqichda."), 13f, R.color.text_second))
    }

    private fun addSubject() {
        ask(tr("Yangi fan"), tr("Masalan: Matematika"), tr("Qoʻshish")) { value ->
            if (value.isNotEmpty()) send("POST", "subjects/", JSONObject().put("name", value), done = tr("Qoʻshildi"))
        }
    }

    private fun changeSubject(subject: JSONObject) {
        val id = subject.optString("id")
        pick(subject.optString("name"), listOf(tr("Nomini oʻzgartirish"), tr("Oʻchirish"))) { which ->
            if (which == 0) {
                ask(tr("Fan nomi"), tr("Masalan: Matematika"), tr("Saqlash"), value = subject.optString("name")) { value ->
                    if (value.isNotEmpty()) send("PATCH", "subjects/$id/", JSONObject().put("name", value))
                }
            } else {
                confirm(tr("{0} oʻchirilsinmi? Uning darslari, uy vazifalari va baholari ham oʻchadi.", subject.optString("name")), tr("Oʻchirish")) {
                    send("DELETE", "subjects/$id/", done = tr("Oʻchirildi"))
                }
            }
        }
    }

    private fun changeLesson(week: List<DiaryLesson>, lesson: DiaryLesson) {
        val all = subjects()
        val items = all.map { it.optString("name") } + tr("Darsni olib tashlash")
        pick(tr("{0}, {1}-dars", dayName(lesson.weekday), lesson.position), items) { which ->
            val subject = if (which < all.size) all[which].optString("id") else null
            saveWeek(Diary.place(week, lesson.weekday, lesson.position, subject))
        }
    }

    private fun changeHomework(item: JSONObject) {
        val id = item.optString("id")
        val done = item.optBoolean("done")
        pick(item.optString("text"), listOf(if (done) tr("Bajarilmagan deb belgilash") else tr("Bajarildi deb belgilash"), tr("Oʻchirish"))) { which ->
            if (which == 0) {
                send("PATCH", "homework/$id/", JSONObject().put("done", !done))
            } else {
                confirm(tr("Bu uy vazifasini oʻchirasizmi?"), tr("Oʻchirish")) { send("DELETE", "homework/$id/", done = tr("Oʻchirildi")) }
            }
        }
    }

    private fun addHomework() {
        pickSubject(tr("Qaysi fandan?")) { subject ->
            val days = Diary.schoolDaysAfter(todayDate(), 6)
            pick(tr("Qaysi kunga?"), days.map { dayText(it) }) { which ->
                ask(tr("Uy vazifasi"), tr("Masalan: 45-betdagi 3-mashq"), tr("Qoʻshish")) { text ->
                    if (text.isNotEmpty()) {
                        send("POST", "homework/", JSONObject().put("subject", subject).put("due_date", days[which]).put("text", text), done = tr("Qoʻshildi"))
                    }
                }
            }
        }
    }

    private fun addGrade() {
        pickSubject(tr("Qaysi fandan?")) { subject ->
            pick(tr("Baho"), Diary.VALUES.map { it.toString() }) { which ->
                val value = Diary.VALUES[which]
                val days = (0..6).map { LocalDate.parse(todayDate()).minusDays(it.toLong()).toString() }
                pick(tr("Qachon?"), days.map { dayText(it) }) { day ->
                    val body = JSONObject().put("subject", subject).put("value", value).put("date", days[day]).put("note", "")
                    send("POST", "grades/", body, done = tr("Qoʻshildi"))
                }
            }
        }
    }
}
