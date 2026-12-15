package uz.famillyapp.child

import uz.famillyapp.tr

import uz.famillyapp.R
import uz.famillyapp.Ui

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import org.json.JSONObject

/**
 * What every game screen shares around the game itself: the top row with a plain «Chiqish» button
 * (a round under way asks first, so a finger slip does not end it), the stars a round earns and the
 * level path (1 to 10) with the best stars won at each level on this phone.
 */
object GameFrame {

    /** The top of a game: back arrow, the game's name and «Chiqish». [playing]: a round is under way. */
    fun header(activity: Activity, title: CharSequence, playing: () -> Boolean): LinearLayout {
        val row = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val back = ImageView(activity).apply {
            setImageResource(R.drawable.ic_back)
            scaleType = ImageView.ScaleType.CENTER
            background = Ui.rounded(activity, R.color.card, 16)
            contentDescription = tr("Orqaga")
        }
        Ui.tap(back, 16) { leave(activity, playing) }
        row.addView(back, LinearLayout.LayoutParams(Ui.dp(activity, 44), Ui.dp(activity, 44)))
        row.addView(View(activity), LinearLayout.LayoutParams(Ui.dp(activity, 12), 1))
        row.addView(Ui.label(activity, title, 22f, heading = true).apply { maxLines = 2 },
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        val exit = Ui.label(activity, tr("Chiqish"), 15f, R.color.brand_text, weight = 600).apply {
            gravity = Gravity.CENTER
            minHeight = Ui.dp(activity, 44)
            setPadding(Ui.dp(activity, 16), 0, Ui.dp(activity, 16), 0)
            background = Ui.rounded(activity, R.color.brand_tint, 14)
        }
        Ui.tap(exit, 14) { leave(activity, playing) }
        row.addView(exit, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            leftMargin = Ui.dp(activity, 10)
        })
        return row
    }

    /** Leave the game: at once between rounds, after a question in the middle of one. */
    fun leave(activity: Activity, playing: () -> Boolean) {
        if (activity.isFinishing) return
        if (!playing()) {
            activity.finish()
            return
        }
        AlertDialog.Builder(activity)
            .setMessage(tr("Oʻyindan chiqasanmi? Bu raund hisobga olinmaydi."))
            .setPositiveButton(tr("Chiqish")) { _, _ -> activity.finish() }
            .setNegativeButton(tr("Oʻynashda davom etish"), null)
            .show()
    }

    /** The system back gesture goes through [leave] too (Android 13 and newer; older ones call onBackPressed). */
    fun catchBack(activity: Activity, playing: () -> Boolean) {
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            activity.onBackInvokedDispatcher.registerOnBackInvokedCallback(android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT) {
                leave(activity, playing)
            }
        }
    }

    // --- Stars and the level path ----------------------------------------------------------------

    /** 3 stars: all right; 2: enough for the next level; 1: a good round; 0: not yet. */
    fun stars(correct: Int, total: Int): Int = when {
        total <= 0 -> 0
        correct == total -> 3
        correct * 10 >= total * 8 -> 2
        Brain.passed(correct, total) -> 1
        else -> 0
    }

    fun starText(count: Int): String = "★".repeat(count) + "☆".repeat((3 - count).coerceAtLeast(0))

    private fun prefs(context: Context, adult: Boolean) =
        context.getSharedPreferences(if (adult) "adult_game_stars" else "game_stars", Context.MODE_PRIVATE)

    /** The best stars won at each level of [game] on this phone: level → stars. */
    fun best(context: Context, game: String, adult: Boolean = false): Map<Int, Int> {
        val json = Queues.parse(prefs(context, adult).getString(game, null)) ?: JSONObject()
        return (1..Brain.MAX_LEVEL).associateWith { json.optInt(it.toString()) }.filterValues { it > 0 }
    }

    /** Keeps the round's stars when they beat the best at that level. Returns true for a new best. */
    fun keep(context: Context, game: String, level: Int, stars: Int, adult: Boolean = false): Boolean {
        val prefs = prefs(context, adult)
        val json = Queues.parse(prefs.getString(game, null)) ?: JSONObject()
        if (stars <= json.optInt(level.toString())) return false
        json.put(level.toString(), stars)
        prefs.edit().putString(game, json.toString()).apply()
        return true
    }

    /** Ten small steps, one per level: passed ones filled, the current one outlined. */
    fun path(context: Context, game: String, level: Int, adult: Boolean = false): View {
        val best = best(context, game, adult)
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            contentDescription = tr("{0}-daraja, jami {1}", level, Brain.MAX_LEVEL)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
        }
        for (step in 1..Brain.MAX_LEVEL) {
            val dot = View(context).apply {
                background = when {
                    step < level || (best[step] ?: 0) >= 2 -> Ui.rounded(context, R.color.brand, 4)
                    step == level -> Ui.rounded(context, R.color.brand_tint, 4).apply {
                        setStroke(Ui.dp(context, 2), context.getColor(R.color.brand))
                    }
                    else -> Ui.rounded(context, R.color.line, 4)
                }
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
            row.addView(dot, LinearLayout.LayoutParams(0, Ui.dp(context, 8), 1f).apply {
                if (step > 1) leftMargin = Ui.dp(context, 4)
            })
        }
        return row
    }

    /** One line under a game's name: its level and the stars won there, as on the cards. */
    fun levelLine(context: Context, game: String, level: Int, adult: Boolean = false): TextView {
        val stars = best(context, game, adult)[level] ?: 0
        val text = if (stars > 0) tr("{0}-daraja · {1}", level, starText(stars)) else tr("{0}-daraja", level)
        return Ui.label(context, text, 13f, R.color.brand_text, weight = 600)
    }

    /** A game in a list: its picture, name, what it is, the level with its stars and the level path. */
    fun card(activity: Activity, game: String, level: Int, adult: Boolean = false, note: String? = null, onTap: (() -> Unit)?): View {
        val card = Ui.card(activity, radiusDp = 20)
        val row = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        row.addView(GameIcon(activity, game).apply {
            background = Ui.rounded(activity, GameArt.tint(game), 14)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }, LinearLayout.LayoutParams(Ui.dp(activity, 52), Ui.dp(activity, 52)))
        val words = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        words.addView(Ui.label(activity, GameArt.name(game), 17f, weight = 600))
        words.addView(Ui.label(activity, GameArt.about(game), 14f, R.color.text_second))
        if (note != null) {
            words.addView(Ui.label(activity, note, 13f, R.color.text_second, weight = 600))
        } else {
            words.addView(levelLine(activity, game, level, adult))
            words.addView(path(activity, game, level, adult), LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = Ui.dp(activity, 6) })
        }
        row.addView(words, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
            leftMargin = Ui.dp(activity, 14)
        })
        if (onTap != null) {
            row.addView(Ui.chevron(activity), LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                leftMargin = Ui.dp(activity, 8)
            })
        }
        card.addView(row)
        if (onTap != null) Ui.tap(card, 20) { onTap() }
        return card
    }
}
