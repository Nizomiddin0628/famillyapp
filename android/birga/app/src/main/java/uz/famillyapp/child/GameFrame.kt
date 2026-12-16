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

    /** The highest level open to pick: the current one, or higher if a round was ever played there. */
    fun top(context: Context, game: String, current: Int, adult: Boolean = false): Int =
        maxOf(current, best(context, game, adult).keys.maxOrNull() ?: 0).coerceIn(1, Brain.MAX_LEVEL)

    /**
     * Before a round: the game, how it is played and the ten levels. Every level up to the highest
     * reached opens at a tap (a lower one is for practice: fewer points, the level stays); the
     * ones above are shown locked. The big button starts the current level.
     */
    fun picker(activity: Activity, game: String, current: Int, rules: String, adult: Boolean = false, onPick: (Int) -> Unit): View {
        val box = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        val head = Ui.card(activity, radiusDp = 20)
        val row = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        row.addView(GameIcon(activity, game).apply {
            background = Ui.rounded(activity, GameArt.tint(game), 14)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }, LinearLayout.LayoutParams(Ui.dp(activity, 56), Ui.dp(activity, 56)))
        val words = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        words.addView(Ui.label(activity, GameArt.about(game), 15f, R.color.text_second))
        words.addView(levelLine(activity, game, current, adult))
        row.addView(words, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
            leftMargin = Ui.dp(activity, 14)
        })
        head.addView(row)
        head.addView(Ui.gap(activity, 12))
        head.addView(Ui.label(activity, rules, 14f, R.color.text_second))
        box.addView(head)
        box.addView(Ui.gap(activity, 16))
        box.addView(Ui.button(activity, tr("{0}-darajani boshlash", current)) { onPick(current) })
        box.addView(Ui.gap(activity, 20))
        box.addView(Ui.label(activity, tr("Darajani tanla"), 18f, heading = true))
        box.addView(Ui.label(activity, tr("Oʻtgan darajalarni qayta oʻynasa boʻladi. Yangisi oldingisini 10 tadan 8 tasi toʻgʻri boʻlsa ochiladi."), 13f, R.color.text_second))
        box.addView(Ui.gap(activity, 12))
        val best = best(activity, game, adult)
        val open = top(activity, game, current, adult)
        val gap = Ui.dp(activity, 8)
        for (start in 1..Brain.MAX_LEVEL step 5) {
            val line = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
            for (level in start until start + 5) {
                val cell = LinearLayout(activity).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    minimumHeight = Ui.dp(activity, 64)
                    background = if (level == current) {
                        Ui.rounded(activity, R.color.brand_tint, 14).apply { setStroke(Ui.dp(activity, 2), activity.getColor(R.color.brand)) }
                    } else {
                        Ui.rounded(activity, R.color.card, 14)
                    }
                }
                cell.addView(Ui.label(activity, level.toString(), 20f, if (level <= open) R.color.text else R.color.text_second, heading = true).apply {
                    gravity = Gravity.CENTER
                })
                val stars = best[level] ?: 0
                cell.addView(Ui.label(activity, if (level > open) "🔒" else starText(stars), 11f, R.color.saffron_text).apply {
                    gravity = Gravity.CENTER
                })
                if (level <= open) {
                    cell.contentDescription = tr("{0}-daraja", level)
                    Ui.tap(cell, 14) { onPick(level) }
                } else {
                    cell.alpha = 0.45f
                    cell.contentDescription = tr("{0}-daraja hali yopiq", level)
                }
                line.addView(cell, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    if (level > start) leftMargin = gap
                })
            }
            box.addView(line)
            box.addView(Ui.gap(activity, 8))
        }
        return box
    }

    /**
     * A camera game fills the whole screen: the phone stands 2–3 metres away, so the status and
     * navigation bars go away (a swipe from the edge brings them back for a moment).
     */
    @Suppress("DEPRECATION") // the flags below are for Android 10 and older
    fun immersive(activity: Activity) {
        val window = activity.window
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            window.insetsController?.let {
                it.systemBarsBehavior = android.view.WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                it.hide(android.view.WindowInsets.Type.systemBars())
            }
        } else {
            window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
                View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE
        }
    }

    /**
     * "Televizorda": the phone's own screen casting (Smart View, Cast, Ekranni uzatish) shows the
     * game on a TV or a computer over Wi-Fi, with no app on the TV. Opens the phone's cast
     * settings where it has them; otherwise says where to find it.
     */
    fun cast(activity: Activity) {
        val tries = listOf(
            android.content.Intent("android.settings.CAST_SETTINGS"),
            android.content.Intent(android.provider.Settings.ACTION_WIRELESS_SETTINGS),
        )
        for (intent in tries) {
            try {
                activity.startActivity(intent)
                android.widget.Toast.makeText(activity, tr("Televizor yoki kompyuterni tanlang, keyin oʻyinga qayting."), android.widget.Toast.LENGTH_LONG).show()
                return
            } catch (e: Exception) {
                // The next one.
            }
        }
        AlertDialog.Builder(activity)
            .setTitle(tr("Televizorda oʻynash"))
            .setMessage(tr("Telefon va televizor bitta Wi-Fi tarmogʻida boʻlsin. Telefonning yuqori panelini pastga torting va «Smart View», «Ekranni uzatish» yoki «Cast» tugmasini bosing, keyin televizorni tanlang."))
            .setPositiveButton(tr("Tushunarli"), null)
            .show()
    }
}
