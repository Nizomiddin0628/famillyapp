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

    /** The child's age (from the year of birth), for the subjects offered to add; null = not given. */
    private var age: Int? = null

    private fun load() {
        call("GET", "children/$child/") { reply ->
            val year = reply.obj?.optInt("birth_year") ?: 0
            age = if (year > 0) java.util.Calendar.getInstance().get(java.util.Calendar.YEAR) - year else null
        }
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
                hint = if (parent) tr("Bolaning yoshiga mos fanlar roʻyxatidan belgilang yoki oʻzingiz yozing") else tr("Ota-onasi hali fanlarni kiritmagan"),
                last = true, onTap = if (parent) ({ addSubjects() }) else null))
            page.addView(box)
            if (parent) {
                gap(12)
                page.addView(Ui.button(this, tr("Fanlarni tanlash")) { addSubjects() })
            }
            gap(12)
            page.addView(text(tr("Bu Birga ichidagi kundalik. Kundalik.com saytidagi baholarni oʻzi olib kelishi keyingi bosqichda."), 13f, R.color.text_second))
            return
        }

        // --- How the child does: the marks, the parents' own mark, and the video lessons it gives ---
        groupTitle(tr("Fanlar va baholar"))
        page.addView(text(if (parent) tr("Fanni bosing va baho qoʻying: zaif fanlar boʻyicha video darslar va oʻyinlar koʻproq chiqadi.") else tr("Ota-onasi qoʻygan baholar va kundalikdagi oʻrtacha baho."), 13f, R.color.text_second))
        gap(8)
        val averages = group()
        for ((i, subject) in subjects.withIndex()) {
            val count = subject.optInt("grades")
            val average = if (subject.isNull("average")) null else subject.optDouble("average")
            val mark = if (subject.isNull("mark") || !subject.has("mark")) null else subject.optInt("mark")
            val level = subject.optDouble("level", average ?: 4.5)
            // One short line under the name; the mark itself stands at the right, whole (3, not 3.0).
            val hint = listOfNotNull(
                if (mark != null) tr("sizning bahoyingiz") else null,
                if (count > 0) tr("kundalikda {0} ({1} ta)", Diary.averageText(average), count) else null,
                if (subject.optBoolean("low_interest")) tr("qiziqishi past") else null,
                tr("videolarning {0}%", subject.optInt("share")),
            ).joinToString(" · ")
            val rated = mark != null || average != null || subject.optBoolean("low_interest")
            val shown = when {
                mark != null -> mark.toString()
                average != null -> Diary.averageText(average)
                parent -> tr("baho qoʻyish")
                else -> "–"
            }
            averages.addView(line(R.drawable.ic_star, if (rated) toneTint(level) else R.color.bg,
                subject.optString("name"), hint = hint, value = shown, chevron = parent,
                last = i == subjects.lastIndex, onTap = if (parent) ({ assess(subject) }) else null))
        }
        page.addView(averages)
        gap(10)
        if (parent) {
            // Adding and marking, right under the subjects: until 0.13 «Fan qoʻshish» was at the very
            // bottom of the page and the parent could not find it.
            page.addView(Ui.pair(this,
                Ui.button(this, tr("+ Fan qoʻshish")) { addSubjects() },
                Ui.button(this, tr("Baholash"), primary = false) { rateAll() },
                10))
            gap(10)
        }
        page.addView(Ui.button(this, tr("Video darslarni koʻrish"), primary = false) {
            startActivity(android.content.Intent(this, LessonVideosActivity::class.java).putExtra("child", child).putExtra("name", name).putExtra("parent", if (parent) "1" else "0"))
        })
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

        page.addView(text(tr("Bu Birga ichidagi kundalik. Kundalik.com saytidagi baholarni oʻzi olib kelishi keyingi bosqichda."), 13f, R.color.text_second))
    }

    /** The parent's own subject, by name (a club, a tutor, a subject not on the list). */
    private fun addSubject() {
        ask(tr("Oʻz faningiz"), tr("Masalan: Shaxmat yoki Arab tili"), tr("Qoʻshish"), max = 60) { value ->
            if (value.isNotEmpty()) send("POST", "subjects/", JSONObject().put("name", value.take(60)), done = tr("Qoʻshildi"))
        }
    }

    /** The parents' marks, best first, with their words. */
    private val MARKS = listOf(5, 4, 3, 2)

    private fun markName(mark: Int): String = when (mark) {
        5 -> tr("5 — aʼlo")
        4 -> tr("4 — yaxshi")
        3 -> tr("3 — oʻrta")
        else -> tr("2 — qoniqarsiz")
    }

    /**
     * One subject: the marks first (one tap gives the mark), then "not interested", what the
     * subject is about, its name and removing it.
     */
    private fun assess(subject: JSONObject) {
        val id = subject.optString("id")
        val name = subject.optString("name")
        val low = subject.optBoolean("low_interest")
        val options = MARKS.map { markName(it) } + listOf(
            tr("Kundalikdagi baholardan olinsin"),
            if (low) tr("Qiziqishi bor deb belgilash") else tr("Qiziqishi past deb belgilash"),
            tr("Fan turi: {0}", topicName(subject.optString("topic"))),
            tr("Nomini oʻzgartirish"),
            tr("Fanni oʻchirish"),
        )
        pick(tr("{0}dan qanday oʻqiydi?", name), options) { which ->
            when (which - MARKS.size) {
                in Int.MIN_VALUE..-1 -> send("PATCH", "subjects/$id/", JSONObject().put("mark", MARKS[which]), done = tr("{0}: {1} qoʻyildi", name, MARKS[which]))
                0 -> send("PATCH", "subjects/$id/", JSONObject().put("mark", JSONObject.NULL))
                1 -> send("PATCH", "subjects/$id/", JSONObject().put("low_interest", !low))
                2 -> pick(tr("Bu fan nima haqida?"), TOPICS.map { topicName(it) }) { pickTopic ->
                    send("PATCH", "subjects/$id/", JSONObject().put("topic", TOPICS[pickTopic]))
                }
                3 -> ask(tr("Fan nomi"), tr("Masalan: Matematika"), tr("Saqlash"), value = name, max = 60) { value ->
                    if (value.isNotEmpty()) send("PATCH", "subjects/$id/", JSONObject().put("name", value.take(60)))
                }
                else -> confirm(tr("{0} oʻchirilsinmi? Uning darslari, uy vazifalari va baholari ham oʻchadi.", name), tr("Oʻchirish")) {
                    send("DELETE", "subjects/$id/", done = tr("Oʻchirildi"))
                }
            }
        }
    }

    /**
     * Baho qoʻyish: every subject one after another, those without the parents' mark first; each
     * mark is saved at once, «Oʻtkazib yuborish» goes to the next, Bekor qilish stops.
     */
    private fun rateAll() {
        val all = subjects()
        if (all.isEmpty()) {
            addSubjects()
            return
        }
        val order = all.sortedBy { if (it.isNull("mark") || !it.has("mark")) 0 else 1 }.map { it.optString("id") }
        rateNext(order, 0)
    }

    private fun rateNext(order: List<String>, index: Int) {
        if (index >= order.size) {
            toast(tr("Hamma fanga baho qoʻyildi"))
            return
        }
        val subject = subjects().firstOrNull { it.optString("id") == order[index] } ?: return rateNext(order, index + 1)
        val name = subject.optString("name")
        val now = if (subject.isNull("mark") || !subject.has("mark")) null else subject.optInt("mark")
        val title = tr("{0} ({1}/{2})", name, index + 1, order.size) + if (now != null) tr(" · hozir {0}", now) else ""
        pick(title, MARKS.map { markName(it) } + tr("Oʻtkazib yuborish")) { which ->
            if (which >= MARKS.size) {
                rateNext(order, index + 1)
            } else {
                call("PATCH", "children/$child/diary/subjects/${subject.optString("id")}/", JSONObject().put("mark", MARKS[which])) { reply ->
                    if (failed(reply)) return@call
                    data = reply.obj ?: data
                    draw()
                    rateNext(order, index + 1)
                }
            }
        }
    }

    /** The subjects taught at [stage] (Diary.stage), in this order on the list to tick. */
    private fun catalogue(stage: Int): List<String> = when (stage) {
        0 -> listOf(tr("Sanash va matematika"), tr("Harflar va oʻqish"), tr("Atrof-olam"), tr("Ingliz tili"), tr("Rasm chizish"),
            tr("Musiqa"), tr("Jismoniy tarbiya"))
        1 -> listOf(tr("Matematika"), tr("Ona tili"), tr("Oʻqish"), tr("Tabiatshunoslik"), tr("Ingliz tili"), tr("Rus tili"),
            tr("Tasviriy sanʼat"), tr("Musiqa"), tr("Jismoniy tarbiya"), tr("Texnologiya"), tr("Tarbiya"))
        2 -> listOf(tr("Matematika"), tr("Ona tili"), tr("Adabiyot"), tr("Ingliz tili"), tr("Rus tili"), tr("Tabiatshunoslik"),
            tr("Biologiya"), tr("Geografiya"), tr("Tarix"), tr("Informatika"), tr("Tasviriy sanʼat"), tr("Musiqa"),
            tr("Jismoniy tarbiya"), tr("Texnologiya"), tr("Tarbiya"))
        3 -> listOf(tr("Algebra"), tr("Geometriya"), tr("Fizika"), tr("Kimyo"), tr("Biologiya"), tr("Geografiya"), tr("Ona tili"),
            tr("Adabiyot"), tr("Ingliz tili"), tr("Rus tili"), tr("Oʻzbekiston tarixi"), tr("Jahon tarixi"), tr("Informatika"),
            tr("Huquq"), tr("Chizmachilik"), tr("Jismoniy tarbiya"), tr("Tarbiya"))
        else -> listOf(tr("Algebra"), tr("Geometriya"), tr("Fizika"), tr("Kimyo"), tr("Biologiya"), tr("Geografiya"), tr("Ona tili"),
            tr("Adabiyot"), tr("Ingliz tili"), tr("Rus tili"), tr("Oʻzbekiston tarixi"), tr("Jahon tarixi"), tr("Informatika"),
            tr("Huquq"), tr("Iqtisodiyot asoslari"), tr("Jismoniy tarbiya"))
    }

    private fun stageName(stage: Int): String = when (stage) {
        0 -> tr("Bogʻcha (3–6 yosh)")
        1 -> tr("1–4-sinf")
        2 -> tr("5–6-sinf")
        3 -> tr("7–9-sinf")
        else -> tr("10–11-sinf")
    }

    /**
     * Fan qoʻshish: the subjects of the child's school years, ticked on one list (all of them on a
     * new Kundalik), and the parent's own subject with «Oʻzim yozaman». The age (Bola haqida)
     * gives the school years; without it the parent picks them first.
     */
    private fun addSubjects() {
        val stage = Diary.stage(age)
        if (stage < 0) {
            pick(tr("{0} qayerda oʻqiydi?", name), (0..4).map { stageName(it) }) { picked -> chooseSubjects(picked) }
        } else {
            chooseSubjects(stage)
        }
    }

    private fun chooseSubjects(stage: Int) {
        val have = subjects().map { it.optString("name") }
        val offered = Diary.notYet(catalogue(stage), have)
        if (offered.isEmpty()) {
            addSubject()
            return
        }
        val ticked = BooleanArray(offered.size) { have.isEmpty() }
        val year = Diary.schoolYear(age)
        val heading = when {
            year != null && stage == Diary.stage(age) -> tr("{0}-sinf fanlari ({1} yosh)", year, age ?: 0)
            else -> stageName(stage)
        }
        AlertDialog.Builder(this)
            .setTitle(heading)
            .setMultiChoiceItems(offered.toTypedArray(), ticked) { _, which, on -> ticked[which] = on }
            .setPositiveButton(tr("Qoʻshish")) { _, _ ->
                val chosen = offered.filterIndexed { i, _ -> ticked[i] }
                if (chosen.isEmpty()) return@setPositiveButton
                work({
                    var last: Reply? = null
                    var added = 0
                    for (subject in chosen) {
                        val reply = Api.call(this, "POST", "children/$child/diary/subjects/", JSONObject().put("name", subject))
                        if (reply.ok) {
                            added++
                            last = reply
                        } else if (last == null || !last.ok) {
                            last = reply
                        }
                    }
                    added to last
                }) { (added, reply) ->
                    if (added > 0) {
                        data = reply?.obj ?: data
                        toast(tr("{0} ta fan qoʻshildi. Endi fanni bosib baho qoʻying.", added))
                        draw()
                    } else if (reply != null) {
                        failed(reply)
                    }
                }
            }
            .setNeutralButton(tr("Oʻzim yozaman")) { _, _ -> addSubject() }
            .setNegativeButton(tr("Bekor qilish"), null)
            .show()
    }

    private fun topicName(topic: String): String = when (topic) {
        "math" -> tr("Matematika")
        "physics" -> tr("Fizika")
        "chemistry" -> tr("Kimyo")
        "biology" -> tr("Biologiya")
        "nature" -> tr("Tabiatshunoslik")
        "geography" -> tr("Geografiya")
        "history" -> tr("Tarix")
        "english" -> tr("Ingliz tili")
        "russian" -> tr("Rus tili")
        "native" -> tr("Ona tili")
        "literature" -> tr("Adabiyot va oʻqish")
        "informatics" -> tr("Informatika")
        else -> tr("Boshqa")
    }

    private val TOPICS = listOf("math", "physics", "chemistry", "biology", "nature", "geography", "history",
        "english", "russian", "native", "literature", "informatics", "other")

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
                ask(tr("Uy vazifasi"), tr("Masalan: 45-betdagi 3-mashq"), tr("Qoʻshish"), max = 500) { text ->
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
