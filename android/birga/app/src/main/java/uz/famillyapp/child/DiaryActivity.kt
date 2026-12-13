package uz.famillyapp.child

import uz.famillyapp.tr

import uz.famillyapp.BaseActivity
import uz.famillyapp.Flow
import uz.famillyapp.R
import uz.famillyapp.Ui
import uz.famillyapp.parent.Texts

import android.content.Intent
import android.graphics.Paint
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import java.time.LocalDate

/**
 * Kundalik on the child's phone: the lessons of a school day, homework to tick off, and the marks
 * with each subject's average. The child writes homework and marks down from school
 * ([DiaryAddActivity]); the parents see them and fill in the subjects and the week.
 */
class DiaryActivity : BaseActivity() {

    private lateinit var list: LinearLayout
    private var shown = ""
    private var weekday = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        weekday = savedInstanceState?.getInt("weekday") ?: 0
        val page = Ui.page(this)
        page.addView(Ui.header(this, tr("Kundalik"), 24f))
        page.addView(Ui.gap(this, 6))
        page.addView(Ui.label(this, tr("Darslar, uy vazifasi va baholar. Ota-onang ham koʻradi."), 15f, R.color.text_second))
        page.addView(Ui.gap(this, 16))
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        page.addView(list)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt("weekday", weekday)
    }

    override fun onResume() {
        super.onResume()
        shown = ""
        show()
        Sync.diary(this) { runOnUiThread { if (!isFinishing) show() } }
    }

    /** "Bugun", "Ertaga", else "15-dekabr, seshanba". */
    private fun dayName(date: String, today: String): String {
        val tomorrow = LocalDate.parse(today).plusDays(1).toString()
        return when (date) {
            today -> tr("Bugun")
            tomorrow -> tr("Ertaga")
            else -> Texts.day(date)
        }
    }

    private fun shortDay(weekday: Int): String = when (weekday) {
        1 -> tr("Du")
        2 -> tr("Se")
        3 -> tr("Ch")
        4 -> tr("Pa")
        5 -> tr("Ju")
        else -> tr("Sh")
    }

    private fun chip(text: String, picked: Boolean, onTap: () -> Unit): TextView =
        Ui.label(this, text, 15f, if (picked) R.color.on_brand else R.color.text, weight = 600).apply {
            gravity = Gravity.CENTER
            minHeight = Ui.dp(this@DiaryActivity, 44)
            minWidth = Ui.dp(this@DiaryActivity, 48)
            setPadding(Ui.dp(this@DiaryActivity, 14), 0, Ui.dp(this@DiaryActivity, 14), 0)
            background = Ui.rounded(this@DiaryActivity, if (picked) R.color.brand else R.color.card, 22)
            Ui.tap(this, 22, onDark = picked, onClick = onTap)
        }

    private fun toneColor(value: Double): Int = when (Diary.tone(value)) {
        2 -> R.color.teal_tint
        1 -> R.color.saffron_tint
        else -> R.color.rose_tint
    }

    private fun show() {
        val state = DiaryBook.state(this)
        val fingerprint = state.toString() + weekday
        if (fingerprint == shown) return
        shown = fingerprint
        list.removeAllViews()
        if (state.subjects.isEmpty()) {
            val card = Ui.card(this)
            if (!state.loaded) {
                card.addView(Ui.label(this, tr("Kundalik hali yuklanmadi"), 16f, weight = 600))
                card.addView(Ui.label(this, tr("Internetni tekshirib, qayta oching."), 14f, R.color.text_second))
            } else {
                card.addView(Ui.label(this, tr("Kundalik hali boʻsh"), 16f, weight = 600))
                card.addView(Ui.label(this, tr("Ota-onang fanlar va dars jadvalini kiritgach, shu yerda chiqadi."), 14f, R.color.text_second))
            }
            list.addView(card)
            return
        }

        // --- The school day ---
        val school = Diary.schoolDay(state.today)
        val monday = LocalDate.parse(school).minusDays((Diary.weekday(school) - 1).toLong())
        if (weekday !in 1..Diary.DAYS) weekday = Diary.weekday(school)
        val tabs = Flow(this, 6)
        for (day in 1..Diary.DAYS) {
            tabs.addView(chip(shortDay(day), day == weekday) {
                weekday = day
                show()
            })
        }
        list.addView(tabs)
        list.addView(Ui.gap(this, 12))
        val date = monday.plusDays((weekday - 1).toLong()).toString()
        val dayCard = Ui.card(this, radiusDp = 20)
        dayCard.addView(Ui.label(this, dayName(date, state.today), 18f, heading = true))
        dayCard.addView(Ui.gap(this, 8))
        val lessons = Diary.lessons(state.timetable, weekday)
        val due = Diary.dueOn(state.homework, date)
        if (lessons.isEmpty()) {
            dayCard.addView(Ui.label(this, tr("Bu kunga dars kiritilmagan"), 15f, R.color.text_second))
        }
        for (lesson in lessons) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = Ui.dp(this@DiaryActivity, 40)
            }
            row.addView(Ui.label(this, lesson.position.toString(), 15f, R.color.text_second, heading = true).apply {
                gravity = Gravity.CENTER
                background = Ui.rounded(this@DiaryActivity, R.color.bg, 10)
            }, LinearLayout.LayoutParams(Ui.dp(this, 32), Ui.dp(this, 32)))
            row.addView(Ui.label(this, state.name(lesson.subject), 16f, weight = 500), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                leftMargin = Ui.dp(this@DiaryActivity, 12)
            })
            val todo = due.count { it.subject == lesson.subject && !it.done }
            if (todo > 0) row.addView(Ui.label(this, tr("vazifa bor"), 13f, R.color.saffron_text, weight = 600))
            dayCard.addView(row)
        }
        list.addView(dayCard)
        list.addView(Ui.gap(this, 22))

        // --- Homework ---
        list.addView(Ui.label(this, tr("Uy vazifasi"), 19f, heading = true))
        list.addView(Ui.gap(this, 10))
        val open = Diary.open(state.homework, state.today)
        val done = state.homework.filter { it.done && it.due >= state.today }.sortedBy { it.due }
        // Homework whose day passed without a tick. It used to leave the screen on that day, so the
        // child could neither see it nor mark it done; the parents saw it as missed all the same.
        val missed = Diary.missed(state.homework, state.today).sortedByDescending { it.due }
        if (open.isEmpty() && done.isEmpty() && missed.isEmpty()) {
            list.addView(Ui.label(this, tr("Hozircha uy vazifasi yoʻq. Maktabda berilsa, yozib qoʻy."), 15f, R.color.text_second))
            list.addView(Ui.gap(this, 10))
        }
        for (homework in open + done) {
            list.addView(homeworkRow(homework, state))
            list.addView(Ui.gap(this, 8))
        }
        if (missed.isNotEmpty()) {
            list.addView(Ui.gap(this, 6))
            list.addView(Ui.label(this, tr("Kuni oʻtgan, bajarilmagan"), 15f, R.color.text_second, weight = 500))
            list.addView(Ui.gap(this, 8))
            for (homework in missed) {
                list.addView(homeworkRow(homework, state))
                list.addView(Ui.gap(this, 8))
            }
        }
        list.addView(Ui.gap(this, 4))
        list.addView(Ui.button(this, tr("Uy vazifasini yozish"), primary = false) {
            startActivity(Intent(this, DiaryAddActivity::class.java).putExtra("kind", DiaryBook.HOMEWORK))
        })
        list.addView(Ui.gap(this, 24))

        // --- Marks ---
        list.addView(Ui.label(this, tr("Baholar"), 19f, heading = true))
        list.addView(Ui.gap(this, 10))
        val averages = Ui.card(this, radiusDp = 20)
        for ((i, subject) in state.subjects.withIndex()) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = Ui.dp(this@DiaryActivity, 44)
            }
            val words = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            words.addView(Ui.label(this, subject.name, 16f, weight = 500))
            words.addView(Ui.label(this, if (subject.grades == 0) tr("Hali baho yoʻq") else tr("{0} ta baho", subject.grades), 13f, R.color.text_second))
            row.addView(words, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            row.addView(Ui.label(this, Diary.averageText(subject.average), 17f, heading = true).apply {
                gravity = Gravity.CENTER
                background = Ui.rounded(this@DiaryActivity, subject.average?.let { toneColor(it) } ?: R.color.bg, 12)
            }, LinearLayout.LayoutParams(Ui.dp(this, 56), Ui.dp(this, 36)))
            averages.addView(row)
            if (i < state.subjects.lastIndex) averages.addView(Ui.gap(this, 6))
        }
        list.addView(averages)
        list.addView(Ui.gap(this, 12))
        if (state.grades.isNotEmpty()) {
            list.addView(Ui.label(this, tr("Soʻnggi baholar"), 15f, R.color.text_second, weight = 500))
            list.addView(Ui.gap(this, 8))
            for (grade in state.grades.take(12)) {
                list.addView(gradeRow(grade, state))
                list.addView(Ui.gap(this, 8))
            }
        }
        list.addView(Ui.gap(this, 4))
        list.addView(Ui.button(this, tr("Baho qoʻshish"), primary = false) {
            startActivity(Intent(this, DiaryAddActivity::class.java).putExtra("kind", DiaryBook.GRADE))
        })
    }

    private fun homeworkRow(homework: DiaryHomework, state: DiaryBook.State): View {
        val card = Ui.card(this, if (homework.done) R.color.teal_tint else R.color.card, radiusDp = 16)
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        row.addView(ImageView(this).apply {
            setImageResource(R.drawable.ic_check)
            imageTintList = android.content.res.ColorStateList.valueOf(getColor(if (homework.done) R.color.on_brand else R.color.line))
            val inset = Ui.dp(this@DiaryActivity, 5)
            setPadding(inset, inset, inset, inset)
            background = Ui.rounded(this@DiaryActivity, if (homework.done) R.color.brand else R.color.bg, 10)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }, LinearLayout.LayoutParams(Ui.dp(this, 32), Ui.dp(this, 32)))
        val words = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val subject = state.name(homework.subject)
        words.addView(Ui.label(this, if (homework.fromClass.isNotEmpty()) tr("{0} · oʻqituvchidan", subject) else subject, 14f, R.color.text_second, weight = 600))
        words.addView(Ui.label(this, homework.text, 16f).apply {
            if (homework.done) paintFlags = paintFlags or Paint.STRIKE_THRU_TEXT_FLAG
        })
        val day = dayName(homework.due, state.today)
        words.addView(Ui.label(this, if (homework.done) tr("{0} · bajarildi", day) else day, 13f, R.color.text_second))
        row.addView(words, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
            leftMargin = Ui.dp(this@DiaryActivity, 12)
        })
        card.addView(row)
        card.contentDescription = listOf(state.name(homework.subject), homework.text, day, if (homework.done) tr("bajarildi") else tr("bajarilmagan")).joinToString(". ")
        Ui.tap(card, 16) {
            DiaryBook.tick(this, homework.id, !homework.done)
            show()
            Sync.diary(this) { runOnUiThread { if (!isFinishing) show() } }
        }
        return card
    }

    private fun gradeRow(grade: DiaryGrade, state: DiaryBook.State): View {
        val card = Ui.card(this, radiusDp = 16)
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        row.addView(Ui.label(this, grade.value.toString(), 20f, heading = true).apply {
            gravity = Gravity.CENTER
            background = Ui.rounded(this@DiaryActivity, toneColor(grade.value.toDouble()), 12)
        }, LinearLayout.LayoutParams(Ui.dp(this, 44), Ui.dp(this, 44)))
        val words = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        words.addView(Ui.label(this, state.name(grade.subject), 16f, weight = 600))
        val parts = listOf(dayName(grade.date, state.today), grade.note).filter { it.isNotEmpty() }.toMutableList()
        if (grade.waiting) parts.add(tr("yuborilmoqda"))
        words.addView(Ui.label(this, parts.joinToString(" · "), 13f, R.color.text_second))
        row.addView(words, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
            leftMargin = Ui.dp(this@DiaryActivity, 12)
        })
        card.addView(row)
        return card
    }
}
