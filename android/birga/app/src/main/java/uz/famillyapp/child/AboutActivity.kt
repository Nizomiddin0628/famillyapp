package uz.famillyapp.child

import uz.famillyapp.BaseActivity
import uz.famillyapp.R
import uz.famillyapp.Ui

import android.os.Bundle

/**
 * "What my parents see": the app is open about what it does. This page lists exactly what this
 * version sends to the parents, what they control, and what they never see. Keep it true: when a
 * version starts sending something new, it is added here in the same release. It is also the
 * "prominent disclosure" Google Play asks for before background location.
 */
class AboutActivity : BaseActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val page = Ui.page(this)
        page.addView(Ui.label(this, getString(R.string.about_title), 24f, heading = true))
        page.addView(Ui.gap(this, 10))
        page.addView(Ui.label(this, getString(R.string.about_intro), 16f, R.color.text_second))
        page.addView(Ui.gap(this, 16))

        section(
            page, R.string.about_sees_title, R.color.brand_tint,
            R.string.about_sees_1, R.string.about_sees_2, R.string.about_sees_3,
            R.string.about_sees_4, R.string.about_sees_5, R.string.about_sees_6,
        )
        section(
            page, R.string.about_controls_title, R.color.saffron_tint,
            R.string.about_controls_1, R.string.about_controls_2, R.string.about_controls_3, R.string.about_controls_4,
        )
        section(
            page, R.string.about_not_title, R.color.teal_tint,
            R.string.about_not_1, R.string.about_not_2, R.string.about_not_3, R.string.about_not_4, R.string.about_not_5,
        )
        page.addView(Ui.label(this, getString(R.string.about_note), 13f, R.color.text_second))
    }

    private fun section(page: android.widget.LinearLayout, title: Int, color: Int, vararg items: Int) {
        val card = Ui.card(this, color)
        card.addView(Ui.label(this, getString(title), 18f, heading = true))
        for (item in items) {
            card.addView(Ui.gap(this, 8))
            card.addView(Ui.label(this, "•  " + getString(item), 15f))
        }
        page.addView(card)
        page.addView(Ui.gap(this, 12))
    }
}
