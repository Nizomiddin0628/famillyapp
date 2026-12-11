package uz.famillyapp.child

import uz.famillyapp.tr

import uz.famillyapp.BaseActivity
import uz.famillyapp.R
import uz.famillyapp.Ui

import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout

/**
 * Aql oʻyinlari: the list of Birga's brain games with the child's level in each and today's points
 * from games. A game opens in [GameActivity].
 */
class GamesActivity : BaseActivity() {

    private lateinit var list: LinearLayout
    private var shown = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val page = Ui.page(this)
        page.addView(Ui.label(this, tr("Aql oʻyinlari"), 24f, heading = true))
        page.addView(Ui.gap(this, 6))
        page.addView(Ui.label(this, tr("Har kuni bir-ikki oʻyin oʻyna: fikrlash tezlashadi, ball yigʻiladi."), 15f, R.color.text_second))
        page.addView(Ui.gap(this, 16))
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        page.addView(list)
    }

    override fun onResume() {
        super.onResume()
        show()
        Sync.games(this) { runOnUiThread { if (!isFinishing) show() } }
    }

    private fun show() {
        val state = Games.state(this)
        val fingerprint = state.toString()
        if (fingerprint == shown) return
        shown = fingerprint
        list.removeAllViews()
        if (!state.enabled) {
            val card = Ui.card(this)
            card.addView(Ui.label(this, tr("Ota-onang oʻyinlarni hozircha oʻchirib qoʻygan."), 16f, weight = 600))
            card.addView(Ui.label(this, tr("Oʻynamoqchi boʻlsang, ota-onangdan soʻra."), 14f, R.color.text_second))
            list.addView(card)
            return
        }

        val points = Ui.card(this, R.color.saffron_tint, radiusDp = 20)
        if (state.dailyPoints == 0) {
            points.addView(Ui.label(this, tr("Oʻyinlar uchun ball berilmaydi"), 16f, weight = 600))
            points.addView(Ui.label(this, tr("Ota-onang shunday tanlagan. Oʻynash baribir foydali."), 14f, R.color.text_second))
        } else {
            points.addView(Ui.label(this, tr("Bugun oʻyinlardan"), 14f, R.color.text_second, weight = 500))
            points.addView(Ui.label(this, tr("{0} / {1} ball", state.pointsToday, state.dailyPoints), 26f, heading = true))
            val line = if (state.pointsLeft == 0) {
                tr("Bugungi ballar yigʻildi. Oʻynayversang boʻladi, ertaga yana ball beriladi.")
            } else {
                tr("7 ta va undan koʻp toʻgʻri javob ball beradi.")
            }
            points.addView(Ui.label(this, line, 14f, R.color.text_second))
        }
        list.addView(points)
        list.addView(Ui.gap(this, 16))

        for (game in Brain.GAMES) {
            list.addView(gameCard(game, state.level(game)))
            list.addView(Ui.gap(this, 10))
        }
    }

    private fun gameCard(game: String, level: Int): View {
        val card = Ui.card(this, radiusDp = 20)
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        row.addView(GameIcon(this, game).apply {
            background = Ui.rounded(this@GamesActivity, GameArt.tint(game), 14)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }, LinearLayout.LayoutParams(Ui.dp(this, 52), Ui.dp(this, 52)))
        val words = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        words.addView(Ui.label(this, GameArt.name(game), 17f, weight = 600))
        words.addView(Ui.label(this, GameArt.about(game), 14f, R.color.text_second))
        words.addView(Ui.label(this, tr("{0}-daraja", level), 13f, R.color.brand, weight = 600))
        row.addView(words, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
            leftMargin = Ui.dp(this@GamesActivity, 14)
        })
        row.addView(Ui.chevron(this))
        card.addView(row)
        Ui.tap(card, 20) {
            startActivity(Intent(this, GameActivity::class.java).putExtra(GameActivity.GAME, game))
        }
        return card
    }
}
