package uz.famillyapp.child

import uz.famillyapp.tr

import uz.famillyapp.R
import uz.famillyapp.Ui

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout

/**
 * Musobaqa va reyting: the day's family game (Kunning oʻyini) and the family board (Oila reytingi).
 * The server picks the game and keeps the board; the child's games screen and the parents' report
 * both draw them from here.
 */
object Contest {

    /** Today's family game: what it is, the bonus, and a button to play it. */
    fun challengeCard(context: Context, challenge: Games.Challenge, me: Games.Place?, adult: Boolean = false, onPlay: () -> Unit): View {
        val card = Ui.card(context, R.color.brand_tint, radiusDp = 20)
        card.addView(Ui.label(context, tr("Kunning oʻyini"), 14f, R.color.brand_text, weight = 700))
        card.addView(Ui.gap(context, 8))
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        row.addView(GameIcon(context, challenge.game).apply {
            background = Ui.rounded(context, GameArt.tint(challenge.game), 14)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }, LinearLayout.LayoutParams(Ui.dp(context, 52), Ui.dp(context, 52)))
        val words = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        words.addView(Ui.label(context, GameArt.name(challenge.game), 18f, heading = true))
        val line = if (adult) {
            tr("Bugun butun oila shu oʻyinni oʻynaydi. Natijangiz oila reytingiga qoʻshiladi, bolalarning ballariga taʼsir qilmaydi.")
        } else if (challenge.done) {
            tr("Bonus olindi. Yana oʻynab, natijangni oshirishing mumkin.")
        } else {
            tr("Bugun butun oila shu oʻyinni oʻynaydi. Birinchi yaxshi natija uchun +{0} ball.", challenge.bonus)
        }
        words.addView(Ui.label(context, line, 14f, R.color.text_second))
        row.addView(words, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
            leftMargin = Ui.dp(context, 14)
        })
        card.addView(row)
        val best = me?.challengePercent
        if (best != null || (me?.streak ?: 0) > 0) {
            card.addView(Ui.gap(context, 8))
            val parts = ArrayList<String>()
            if (best != null) parts.add(if (adult) tr("Bugungi eng yaxshi natijangiz: {0}%", best) else tr("Bugungi eng yaxshi natijang: {0}%", best))
            if ((me?.streak ?: 0) > 1) parts.add(tr("{0} kun ketma-ket", me!!.streak))
            if (parts.isNotEmpty()) card.addView(Ui.label(context, parts.joinToString(" · "), 13f, R.color.brand_text, weight = 600))
        }
        card.addView(Ui.gap(context, 12))
        card.addView(Ui.button(context, if (challenge.done) tr("Yana oʻynash") else tr("Oʻynash")) { onPlay() })
        return card
    }

    /** Who reads the board: the child ("sen"), an adult who plays ("siz"), or a parent looking at a child. */
    enum class Reader { CHILD, ADULT, PARENT }

    /** The family board, best first; the one it is about is marked. */
    fun board(context: Context, places: List<Games.Place>, challengeName: String?, reader: Reader = Reader.CHILD): View {
        val card = Ui.card(context, radiusDp = 20)
        places.forEachIndexed { index, place ->
            if (index > 0) {
                card.addView(View(context).apply { setBackgroundColor(context.getColor(R.color.line)) },
                    LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(context, 1)).apply {
                        topMargin = Ui.dp(context, 10)
                        bottomMargin = Ui.dp(context, 10)
                    })
            }
            card.addView(placeRow(context, place, challengeName, reader))
        }
        return card
    }

    private fun placeRow(context: Context, place: Games.Place, challengeName: String?, reader: Reader): View {
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val medal = when (place.rank) {
            1 -> R.color.saffron_tint
            2 -> R.color.teal_tint
            3 -> R.color.rose_tint
            else -> R.color.bg
        }
        row.addView(Ui.label(context, place.rank.toString(), 16f, R.color.text, heading = true).apply {
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(context.getColor(medal))
            }
        }, LinearLayout.LayoutParams(Ui.dp(context, 36), Ui.dp(context, 36)))
        val words = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        val name = when {
            place.me && reader == Reader.CHILD -> tr("{0} (sen)", place.name)
            place.me && reader == Reader.ADULT -> tr("{0} (siz)", place.name)
            else -> place.name
        }
        words.addView(Ui.label(context, name, 16f, if (place.me) R.color.brand_text else R.color.text, weight = 600))
        val parts = ArrayList<String>()
        parts.add(tr("{0} ta yaxshi oʻyin", place.weekRounds))
        if (place.streak > 1) parts.add(tr("{0} kun ketma-ket", place.streak))
        words.addView(Ui.label(context, parts.joinToString(" · "), 13f, R.color.text_second))
        val percent = place.challengePercent
        if (percent != null && challengeName != null) {
            words.addView(Ui.label(context, tr("{0}: {1}%", challengeName, percent), 13f, R.color.brand_text))
        }
        row.addView(words, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
            leftMargin = Ui.dp(context, 12)
        })
        row.addView(Ui.label(context, tr("{0} ball", place.weekPoints), 16f, R.color.saffron_text, weight = 700))
        return row
    }
}
