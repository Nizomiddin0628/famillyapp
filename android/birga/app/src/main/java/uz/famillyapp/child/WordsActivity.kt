package uz.famillyapp.child

import uz.famillyapp.tr

import uz.famillyapp.BaseActivity
import uz.famillyapp.R
import uz.famillyapp.Ui

import android.content.Intent
import android.os.Bundle
import android.widget.LinearLayout

/**
 * Soʻz yodlash: how many words wait today, today's points from words, how many words are learned,
 * and the button that starts today's practice in [WordActivity].
 */
class WordsActivity : BaseActivity() {

    private lateinit var list: LinearLayout
    private var shown = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val page = Ui.page(this)
        page.addView(Ui.label(this, tr("Soʻz yodlash"), 24f, heading = true))
        page.addView(Ui.gap(this, 6))
        page.addView(Ui.label(this, tr("Har kuni bir nechta yangi soʻz va oldingilarini takrorlash. Kam-kamdan, lekin har kuni."), 15f, R.color.text_second))
        page.addView(Ui.gap(this, 16))
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        page.addView(list)
    }

    override fun onResume() {
        super.onResume()
        show()
        Sync.words(this) { runOnUiThread { if (!isFinishing) show() } }
    }

    private fun show() {
        val state = WordBook.state(this)
        val fingerprint = state.toString()
        if (fingerprint == shown) return
        shown = fingerprint
        list.removeAllViews()
        if (!state.enabled) {
            val card = Ui.card(this)
            card.addView(Ui.label(this, tr("Ota-onang soʻz yodlashni hozircha oʻchirib qoʻygan."), 16f, weight = 600))
            card.addView(Ui.label(this, tr("Oʻrganmoqchi boʻlsang, ota-onangdan soʻra."), 14f, R.color.text_second))
            list.addView(card)
            return
        }

        val points = Ui.card(this, R.color.saffron_tint, radiusDp = 20)
        if (state.dailyPoints == 0) {
            points.addView(Ui.label(this, tr("Soʻzlar uchun ball berilmaydi"), 16f, weight = 600))
            points.addView(Ui.label(this, tr("Ota-onang shunday tanlagan. Soʻz bilish baribir foydali."), 14f, R.color.text_second))
        } else {
            points.addView(Ui.label(this, tr("Bugun soʻzlardan"), 14f, R.color.text_second, weight = 500))
            points.addView(Ui.label(this, tr("{0} / {1} ball", state.pointsToday, state.dailyPoints), 26f, heading = true))
            val line = if (state.pointsLeft == 0) {
                tr("Bugungi ballar yigʻildi. Takrorlayversang boʻladi.")
            } else {
                tr("Har bir toʻgʻri javob 1 ball beradi.")
            }
            points.addView(Ui.label(this, line, 14f, R.color.text_second))
        }
        list.addView(points)
        list.addView(Ui.gap(this, 16))

        val today = Ui.card(this, radiusDp = 20)
        if (state.words.isEmpty()) {
            today.addView(Ui.label(this, tr("Bugungi soʻzlar tugadi"), 18f, weight = 600))
            today.addView(Ui.label(this, tr("Barakalla! Ertaga yangi soʻzlar va takrorlash boʻladi."), 14f, R.color.text_second))
        } else {
            val fresh = state.newToday
            val again = state.words.size - fresh
            today.addView(Ui.label(this, tr("Bugun: {0} ta soʻz", state.words.size), 20f, heading = true))
            val parts = buildList {
                if (fresh > 0) add(tr("{0} ta yangi", fresh))
                if (again > 0) add(tr("{0} ta takrorlash", again))
            }
            today.addView(Ui.label(this, parts.joinToString(", "), 14f, R.color.text_second))
            today.addView(Ui.gap(this, 14))
            today.addView(Ui.button(this, tr("Boshlash")) {
                startActivity(Intent(this, WordActivity::class.java))
            })
        }
        list.addView(today)
        list.addView(Ui.gap(this, 16))

        val progress = Ui.card(this, radiusDp = 20)
        progress.addView(Ui.label(this, tr("Yodlangan soʻzlar: {0}", state.learned), 16f, weight = 600))
        progress.addView(Ui.label(this, tr("Oʻrganilayotgan: {0}", state.learning), 14f, R.color.text_second))
        progress.addView(Ui.gap(this, 8))
        progress.addView(Ui.label(this, tr("Soʻz 5 marta, har gal bir necha kun oraliq bilan, toʻgʻri topilsa yodlangan hisoblanadi."), 13f, R.color.text_second))
        list.addView(progress)
    }
}
