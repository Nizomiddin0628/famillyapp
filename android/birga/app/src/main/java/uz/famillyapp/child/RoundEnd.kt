package uz.famillyapp.child

import uz.famillyapp.tr

import uz.famillyapp.R
import uz.famillyapp.Ui

import android.app.Activity
import android.view.Gravity
import android.widget.LinearLayout

/**
 * The end of a round of any game on a light screen: the round goes to Games.finish (kept on the
 * phone, sent to the server, counted in the parents' report and the daily points), then a card
 * shows the stars, the score, the level path and the points, with "next level" or "play again" and
 * "another game".
 */
object RoundEnd {
    /** [score] is what the card shows big (for puzzles, mistakes instead of right answers). */
    fun show(
        activity: Activity,
        stage: LinearLayout,
        game: String,
        level: Int,
        correct: Int,
        total: Int,
        seconds: Int,
        score: String = tr("{0} / {1}", correct, total),
        scoreLine: String = tr("toʻgʻri javob"),
        adultFamily: String? = null,
        /** Back to the game's level picker; null where the game has none. */
        choose: (() -> Unit)? = null,
        /** Another round, at the level given. */
        again: (Int) -> Unit,
    ) {
        // A parent playing the family game: the round counts on the family board only.
        val state = if (adultFamily == null) Games.state(activity) else null
        val before = state?.level(game) ?: AdultPlay.level(activity, game)
        val practice = level < before
        val challenge = if (state != null) state.challenge else AdultPlay.challenge(activity)
        val worth = if (adultFamily == null) {
            Games.finish(activity, game, level, correct, total, seconds)
        } else {
            AdultPlay.finish(activity, adultFamily, game, level, correct, total, seconds)
        }
        val after = if (adultFamily == null) Games.state(activity).level(game) else AdultPlay.level(activity, game)
        val fast = seconds < Brain.shortest(game, total)
        val stars = if (fast) 0 else GameFrame.stars(correct, total)
        val best = GameFrame.keep(activity, game, level, stars, adult = adultFamily != null)
        stage.removeAllViews()

        val card = Ui.card(activity, radiusDp = 20)
        card.gravity = Gravity.CENTER_HORIZONTAL
        card.addView(Ui.label(activity, GameFrame.starText(stars), 34f, R.color.saffron, heading = true).apply {
            gravity = Gravity.CENTER
            contentDescription = tr("{0} ta yulduz", stars)
        })
        if (best && stars > 0) {
            card.addView(Ui.label(activity, tr("Bu darajadagi eng yaxshi natijang!"), 13f, R.color.saffron_text, weight = 600).apply { gravity = Gravity.CENTER })
        }
        card.addView(Ui.gap(activity, 6))
        card.addView(Ui.label(activity, score, 44f, heading = true).apply { gravity = Gravity.CENTER })
        card.addView(Ui.label(activity, scoreLine, 14f, R.color.text_second).apply { gravity = Gravity.CENTER })
        card.addView(Ui.gap(activity, 12))
        val praise = when {
            correct == total -> tr("Barakalla! Hammasi toʻgʻri.")
            Brain.passed(correct, total) -> tr("Zoʻr natija!")
            else -> tr("Yana urinib koʻr, har safar yaxshiroq chiqadi.")
        }
        card.addView(Ui.label(activity, praise, 18f, weight = 600).apply { gravity = Gravity.CENTER })
        val levelLine = when {
            fast -> tr("Juda tez boʻldi: bu safar hisobga olinmadi.")
            practice -> tr("Bu mashq raundi edi: darajang {0} boʻlib qoldi.", after)
            after > before -> tr("Yangi daraja ochildi: {0}", after)
            after < before -> tr("Keyingi safar biroz osonroq boʻladi.")
            level >= Brain.MAX_LEVEL -> tr("Bu eng yuqori daraja. Hammasini toʻgʻri topishga harakat qil.")
            else -> tr("Keyingi darajaga oʻtish uchun {0} tadan {1} tasini toʻgʻri top.", total, (total * 8 + 9) / 10)
        }
        card.addView(Ui.label(activity, levelLine, 15f, R.color.text_second).apply { gravity = Gravity.CENTER })
        card.addView(Ui.gap(activity, 12))
        card.addView(GameFrame.path(activity, game, after, adult = adultFamily != null), LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT,
        ))
        card.addView(Ui.label(activity, tr("{0}-daraja, jami {1}", after, Brain.MAX_LEVEL), 13f, R.color.text_second).apply {
            gravity = Gravity.CENTER
            setPadding(0, Ui.dp(activity, 6), 0, 0)
        })
        val pointsLine = when {
            worth > 0 && state == null -> tr("Oila reytingiga +{0} ball", worth)
            worth > 0 -> tr("+{0} ball", worth)
            state != null && Brain.passed(correct, total) && state.enabled && state.dailyPoints > 0 && state.pointsLeft == 0 ->
                tr("Bugungi oʻyin ballari allaqachon yigʻilgan.")
            else -> ""
        }
        if (pointsLine.isNotEmpty()) {
            card.addView(Ui.gap(activity, 10))
            card.addView(Ui.label(activity, pointsLine, if (worth > 0) 22f else 14f, if (worth > 0) R.color.saffron_text else R.color.text_second, weight = 700).apply {
                gravity = Gravity.CENTER
            })
        }
        if (worth > 0 && challenge != null && challenge.game == game && !challenge.done) {
            card.addView(Ui.label(activity, tr("Kunning oʻyini bonusi ham qoʻshildi."), 14f, R.color.text_second).apply {
                gravity = Gravity.CENTER
            })
        }
        stage.addView(card)
        stage.addView(Ui.gap(activity, 16))
        val next = if (practice) level else after
        val play = if (!practice && after > before) tr("{0}-darajani boshlash", after) else tr("Yana oʻynash")
        stage.addView(Ui.button(activity, play) { again(next) })
        if (choose != null) {
            stage.addView(Ui.gap(activity, 10))
            stage.addView(Ui.button(activity, tr("Darajani tanlash"), primary = false) { choose() })
        }
        stage.addView(Ui.gap(activity, 10))
        stage.addView(Ui.button(activity, tr("Boshqa oʻyin"), primary = false) { activity.finish() })
    }
}
