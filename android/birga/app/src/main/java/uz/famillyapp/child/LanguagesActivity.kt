package uz.famillyapp.child

import uz.famillyapp.tr

import uz.famillyapp.BaseActivity
import uz.famillyapp.Flow
import uz.famillyapp.R
import uz.famillyapp.Ui

import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.widget.LinearLayout

/**
 * Tillar: the lessons of the language the child picked (English, Russian, whichever the parents
 * turned on), in order. Every lesson opens at a tap (the next one in order is marked); each one shows how it went.
 * Today's points from lessons are on top. A lesson opens [LessonActivity].
 */
class LanguagesActivity : BaseActivity() {

    private lateinit var list: LinearLayout
    private var shown = ""
    private var lang = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        lang = savedInstanceState?.getString("lang").orEmpty()
        val page = Ui.page(this)
        page.addView(Ui.header(this, tr("Tillar"), 24f))
        page.addView(Ui.gap(this, 6))
        page.addView(Ui.label(this, tr("Qisqa darslar: qoida, misollar va mashqlar. Har bir dars bir oldingisini oʻtgandan keyin ochiladi."), 15f, R.color.text_second))
        page.addView(Ui.gap(this, 16))
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        page.addView(list)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("lang", lang)
    }

    override fun onResume() {
        super.onResume()
        show()
        Sync.languages(this) { runOnUiThread { if (!isFinishing) show() } }
    }

    private fun name(code: String) = when (code) {
        Course.RU -> tr("Rus tili")
        else -> tr("Ingliz tili")
    }

    private fun show() {
        val state = LangBook.state(this)
        if (lang !in state.languages) lang = state.languages.first()
        val fingerprint = state.toString() + lang
        if (fingerprint == shown) return
        shown = fingerprint
        list.removeAllViews()
        if (!state.enabled) {
            val card = Ui.card(this)
            card.addView(Ui.label(this, tr("Ota-onang til darslarini hozircha oʻchirib qoʻygan."), 16f, weight = 600))
            card.addView(Ui.label(this, tr("Oʻrganmoqchi boʻlsang, ota-onangdan soʻra."), 14f, R.color.text_second))
            list.addView(card)
            return
        }

        val points = Ui.card(this, R.color.saffron_tint, radiusDp = 20)
        if (state.dailyPoints == 0) {
            points.addView(Ui.label(this, tr("Darslar uchun ball berilmaydi"), 16f, weight = 600))
            points.addView(Ui.label(this, tr("Ota-onang shunday tanlagan. Til bilish baribir foydali."), 14f, R.color.text_second))
        } else {
            points.addView(Ui.label(this, tr("Bugun darslardan"), 14f, R.color.text_second, weight = 500))
            points.addView(Ui.label(this, tr("{0} / {1} ball", state.pointsToday, state.dailyPoints), 26f, heading = true))
            val line = if (state.pointsLeft == 0) {
                tr("Bugungi ballar yigʻildi. Darslarni takrorlayversang boʻladi.")
            } else {
                tr("Darsni birinchi marta oʻtsang {0} ball, takror oʻtsang {1} ball.", LangBook.FIRST_POINTS, LangBook.AGAIN_POINTS)
            }
            points.addView(Ui.label(this, line, 14f, R.color.text_second))
        }
        list.addView(points)
        list.addView(Ui.gap(this, 16))

        if (state.languages.size > 1) {
            val tabs = Flow(this)
            for (code in state.languages) {
                val chosen = code == lang
                val tab = Ui.label(this, name(code), 16f, if (chosen) R.color.on_brand else R.color.text, weight = 600).apply {
                    gravity = Gravity.CENTER
                    minHeight = Ui.dp(this@LanguagesActivity, 44)
                    setPadding(Ui.dp(this@LanguagesActivity, 18), 0, Ui.dp(this@LanguagesActivity, 18), 0)
                    background = Ui.rounded(this@LanguagesActivity, if (chosen) R.color.brand else R.color.card, 22)
                }
                Ui.tap(tab, 22) {
                    lang = code
                    show()
                }
                tabs.addView(tab)
            }
            list.addView(tabs)
            list.addView(Ui.gap(this, 16))
        }

        val lessons = Course.lessons(lang)
        val passed = state.passed
        list.addView(Ui.label(this, tr("{0}: {1} / {2} dars oʻtildi", name(lang), lessons.count { it.key in passed }, lessons.size), 15f, R.color.text_second, weight = 500))
        list.addView(Ui.gap(this, 10))
        for ((index, lesson) in lessons.withIndex()) {
            // Every lesson opens: the one after the last passed is marked as the next one.
            val next = Course.open(lang, index, passed) && lesson.key !in passed
            val done = state.lessons[lesson.key]
            val card = Ui.card(this, if (done?.passed == true) R.color.teal_tint else R.color.card, radiusDp = 18)
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            row.addView(Ui.label(this, (index + 1).toString(), 18f, if (next) R.color.on_brand else R.color.text, heading = true).apply {
                gravity = Gravity.CENTER
                background = Ui.rounded(this@LanguagesActivity, if (next) R.color.brand else R.color.bg, 12)
            }, LinearLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 40)))
            val words = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            words.addView(Ui.label(this, lesson.title, 17f, weight = 600))
            val hint = when {
                done == null && next -> tr("Keyingi dars")
                done == null -> tr("Yangi dars · istasang hozir och")
                done.passed -> tr("Oʻtildi · eng yaxshisi {0} / {1}", done.best, done.total)
                else -> tr("Yana urinib koʻr · eng yaxshisi {0} / {1}", done.best, done.total)
            }
            words.addView(Ui.label(this, hint, 14f, R.color.text_second))
            row.addView(words, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                leftMargin = Ui.dp(this@LanguagesActivity, 12)
            })
            row.addView(Ui.chevron(this))
            card.addView(row)
            Ui.tap(card, 18) {
                startActivity(Intent(this, LessonActivity::class.java).putExtra("lesson", lesson.key))
            }
            list.addView(card)
            list.addView(Ui.gap(this, 10))
        }
    }
}
