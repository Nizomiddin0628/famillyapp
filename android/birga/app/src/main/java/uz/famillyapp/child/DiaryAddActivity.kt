package uz.famillyapp.child

import uz.famillyapp.tr

import uz.famillyapp.BaseActivity
import uz.famillyapp.Flow
import uz.famillyapp.R
import uz.famillyapp.Ui
import uz.famillyapp.parent.Texts

import android.os.Bundle
import android.text.InputFilter
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import java.time.LocalDate

/**
 * The child writes down homework (extra "kind" = homework) or a mark from school (= grade). It is
 * kept on the phone and sent when it can be; a mark tells the parents.
 */
class DiaryAddActivity : BaseActivity() {

    private val grade by lazy { intent.getStringExtra("kind") == DiaryBook.GRADE }
    private lateinit var form: LinearLayout
    private lateinit var note: EditText
    private lateinit var error: TextView
    private var subject = ""
    private var day = ""
    private var value = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        subject = savedInstanceState?.getString("subject").orEmpty()
        day = savedInstanceState?.getString("day").orEmpty()
        value = savedInstanceState?.getInt("value") ?: 0
        val page = Ui.page(this)
        page.addView(Ui.label(this, if (grade) tr("Baho qoʻshish") else tr("Uy vazifasini yozish"), 24f, heading = true))
        page.addView(Ui.gap(this, 6))
        page.addView(Ui.label(this, if (grade) tr("Maktabda olgan bahoingni yoz. Ota-onang darhol koʻradi.") else tr("Maktabda berilgan vazifani yozib qoʻy, unutmaysan."), 15f, R.color.text_second))
        page.addView(Ui.gap(this, 18))
        form = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        page.addView(form)
        note = EditText(this).apply {
            textSize = 17f
            typeface = Ui.typeface(this@DiaryAddActivity, false, 500)
            setTextColor(getColor(R.color.text))
            setHintTextColor(getColor(R.color.text_second))
            hint = if (grade) tr("Nima uchun (ixtiyoriy): nazorat ishi, uy vazifasi...") else tr("Masalan: 45-betdagi 3-mashq")
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            filters = arrayOf(InputFilter.LengthFilter(if (grade) 200 else 500))
            if (!grade) minLines = 3
            gravity = Gravity.TOP or Gravity.START
            importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
            background = Ui.fieldBackground(this@DiaryAddActivity, R.color.card)
            setPadding(Ui.dp(this@DiaryAddActivity, 16), Ui.dp(this@DiaryAddActivity, 12), Ui.dp(this@DiaryAddActivity, 16), Ui.dp(this@DiaryAddActivity, 12))
            minHeight = Ui.dp(this@DiaryAddActivity, 56)
        }
        error = Ui.label(this, "", 14f, R.color.danger)
        draw()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("subject", subject)
        outState.putString("day", day)
        outState.putInt("value", value)
    }

    private fun chip(text: String, picked: Boolean, big: Boolean = false, onTap: () -> Unit): TextView =
        Ui.label(this, text, if (big) 20f else 15f, if (picked) R.color.on_brand else R.color.text, weight = 600).apply {
            gravity = Gravity.CENTER
            minHeight = Ui.dp(this@DiaryAddActivity, if (big) 52 else 44)
            minWidth = Ui.dp(this@DiaryAddActivity, if (big) 52 else 48)
            setPadding(Ui.dp(this@DiaryAddActivity, 14), 0, Ui.dp(this@DiaryAddActivity, 14), 0)
            background = Ui.rounded(this@DiaryAddActivity, if (picked) R.color.brand else R.color.card, 14)
            Ui.tap(this, 14, onDark = picked, onClick = onTap)
        }

    private fun heading(text: String) {
        form.addView(Ui.label(this, text, 15f, R.color.text_second, weight = 600))
        form.addView(Ui.gap(this, 8))
    }

    private fun draw() {
        val state = DiaryBook.state(this)
        val today = state.today
        (note.parent as? LinearLayout)?.removeView(note)
        (error.parent as? LinearLayout)?.removeView(error)
        form.removeAllViews()
        if (state.subjects.isEmpty()) {
            form.addView(Ui.label(this, tr("Ota-onang hali fanlarni kiritmagan."), 16f, weight = 600))
            return
        }

        heading(tr("Fan"))
        val subjects = Flow(this, 6)
        for (item in state.subjects) subjects.addView(chip(item.name, item.id == subject) { subject = item.id; draw() })
        form.addView(subjects)
        form.addView(Ui.gap(this, 18))

        if (grade) {
            heading(tr("Baho"))
            val values = Flow(this, 8)
            for (mark in Diary.VALUES) values.addView(chip(mark.toString(), mark == value, big = true) { value = mark; draw() })
            form.addView(values)
            form.addView(Ui.gap(this, 18))
            heading(tr("Qachon"))
            val days = (0..2).map { LocalDate.parse(today).minusDays(it.toLong()).toString() }
            if (day !in days) day = today
            val row = Flow(this, 6)
            for ((i, date) in days.withIndex()) {
                val name = when (i) {
                    0 -> tr("Bugun")
                    1 -> tr("Kecha")
                    else -> Texts.day(date)
                }
                row.addView(chip(name, date == day) { day = date; draw() })
            }
            form.addView(row)
        } else {
            heading(tr("Qaysi kunga"))
            val days = Diary.schoolDaysAfter(today, 5)
            if (day !in days) day = days.first()
            val row = Flow(this, 6)
            val tomorrow = LocalDate.parse(today).plusDays(1).toString()
            for (date in days) row.addView(chip(if (date == tomorrow) tr("Ertaga") else Texts.day(date), date == day) { day = date; draw() })
            form.addView(row)
        }
        form.addView(Ui.gap(this, 18))
        heading(if (grade) tr("Izoh") else tr("Vazifa"))
        form.addView(note)
        form.addView(Ui.gap(this, 10))
        form.addView(error)
        form.addView(Ui.gap(this, 10))
        form.addView(Ui.button(this, tr("Saqlash")) { save(today) })
    }

    private fun save(today: String) {
        val text = note.text.toString().trim()
        val problem = when {
            subject.isEmpty() -> tr("Fanni tanla")
            grade && value == 0 -> tr("Bahoni tanla")
            grade && !Diary.gradeDateOk(day, today) -> tr("Kunni tanla")
            !grade && text.isEmpty() -> tr("Vazifani yoz")
            else -> null
        }
        if (problem != null) {
            error.text = problem
            return
        }
        if (grade) DiaryBook.addGrade(this, subject, day, value, text) else DiaryBook.addHomework(this, subject, day, text)
        Sync.diary(this)
        finish()
    }
}
