package uz.famillyapp

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import java.util.Locale

/**
 * Light or dark: as the phone is set, or as the family chose in Profil, "Koʻrinish va til".
 * The choice belongs to this phone (the "look" prefs), not to the account.
 */
object Look {
    const val SYSTEM = "system"
    const val LIGHT = "light"
    const val DARK = "dark"

    private fun prefs(context: Context) = context.getSharedPreferences("look", Context.MODE_PRIVATE)

    fun mode(context: Context): String = prefs(context).getString("mode", SYSTEM) ?: SYSTEM

    fun set(context: Context, mode: String) {
        prefs(context).edit().putString("mode", mode).apply()
    }

    /** true = dark, false = light, null = as the phone is set. */
    fun night(context: Context): Boolean? = when (mode(context)) {
        LIGHT -> false
        DARK -> true
        else -> null
    }

    /** Bigger text in the whole app (for grandparents and anyone who wants it), on this phone. */
    fun big(context: Context): Boolean = prefs(context).getBoolean("big", false)

    fun setBig(context: Context, on: Boolean) {
        prefs(context).edit().putBoolean("big", on).apply()
    }

    /** How much bigger «Katta matn» makes every text. */
    const val BIG_SCALE = 1.25f

    fun name(mode: String): String = when (mode) {
        LIGHT -> tr("Yorugʻ")
        DARK -> tr("Qorongʻi")
        else -> tr("Tizim boʻyicha")
    }
}

/**
 * The app's language on this phone (0.12): Oʻzbekcha, Русский or English, chosen on the first
 * screen or in Profil, "Koʻrinish va til". The texts are translated by [L] from assets/i18n.
 * A signed-in adult's account gets the language too, so pushes, Telegram and SMS follow it.
 */
object Lang {
    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences("look", Context.MODE_PRIVATE)

    @Volatile
    private var loaded = ""

    fun chosen(context: Context): String = prefs(context).getString("lang", L.UZ)?.takeIf { it in L.ALL } ?: L.UZ

    /** Whether the language was ever chosen (the first screen asks until it is, with Uzbek marked). */
    fun picked(context: Context): Boolean = prefs(context).contains("lang")

    fun name(lang: String): String = when (lang) {
        L.RU -> tr("Русский")
        L.EN -> tr("English")
        else -> tr("Oʻzbekcha")
    }

    fun locale(context: Context): Locale = Locale.forLanguageTag(chosen(context))

    /** The chosen language's translations, read once per process and again after a change. */
    @Synchronized
    fun load(context: Context) {
        val lang = chosen(context)
        if (loaded == lang) return
        val table = if (lang == L.UZ) {
            emptyMap()
        } else {
            try {
                context.assets.open("i18n/$lang.tsv").bufferedReader(Charsets.UTF_8).use { L.parse(it.readText()) }
            } catch (e: Exception) {
                emptyMap()
            }
        }
        L.use(lang, table)
        loaded = lang
    }

    /**
     * A new language: kept on this phone, told to the account (in the background), and the app
     * opened again from its first screen so every screen is drawn in it.
     */
    fun change(activity: Activity, lang: String) {
        prefs(activity).edit().putString("lang", lang).commit()
        load(activity)
        val app = activity.applicationContext
        if (uz.famillyapp.parent.Session.signedIn(app)) {
            Thread {
                uz.famillyapp.parent.Api.call(app, "PATCH", "me/", org.json.JSONObject().put("language", lang))
            }.start()
        }
        activity.startActivity(Intent(activity, StartActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        activity.finish()
    }

    /** First screen only: the choice kept, nothing else (no account yet). */
    fun pick(context: Context, lang: String) {
        prefs(context).edit().putString("lang", lang).commit()
        load(context)
    }
}

/** The app itself: the language is ready before any screen, service or push draws a text. */
class BirgaApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Crash.install(this)
        Lang.load(this)
        uz.famillyapp.parent.AppLock.watch(this)
    }
}

/**
 * What every screen of the app is: an Activity that draws in the chosen look. Resources (the
 * colours of values and values-night) are picked by the configuration, so the choice is put into
 * the configuration before the first resource is read. A screen that comes back to the front
 * after the choice changed draws itself again.
 */
open class BaseActivity : Activity() {
    private var look = Look.SYSTEM
    private var lang = L.UZ
    private var big = false

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(newBase)
        Lang.load(newBase)
        look = Look.mode(newBase)
        lang = Lang.chosen(newBase)
        big = Look.big(newBase)
        val change = Configuration()
        // A new Configuration says "font scale 1": 0 means "leave the phone's own font size".
        // «Katta matn» makes the phone's own size bigger still (every text is in sp).
        change.fontScale = if (big) (newBase.resources.configuration.fontScale * Look.BIG_SCALE).coerceAtMost(2f) else 0f
        // Android's own words (the buttons of a date picker, say) in the app's language too.
        change.setLocale(Lang.locale(newBase))
        Look.night(newBase)?.let { night ->
            change.uiMode = if (night) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
        }
        applyOverrideConfiguration(change)
    }

    override fun onResume() {
        super.onResume()
        if (look != Look.mode(this) || lang != Lang.chosen(this) || big != Look.big(this)) {
            recreate()
            return
        }
        Crash.showIfAny(this)
    }
}

/**
 * The language and light or dark, at the top right of the first screen and of the sign-in (0.13):
 * one button with the language's own name that opens the list of the three, and one round button
 * that turns the app dark or light in a tap (a moon while light, a sun while dark). The family
 * picks both before anything else and the app keeps opening in them; Profil, "Koʻrinish va til"
 * changes them later (and has "Tizim boʻyicha" too). [onChange] redraws the screen in the choice.
 *
 * Until 0.13 these were two rows of chips (three languages, three looks) across the top.
 */
object LookPicker {
    fun view(activity: Activity, onChange: () -> Unit): android.view.View {
        val row = android.widget.LinearLayout(activity).apply {
            orientation = android.widget.LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.END or android.view.Gravity.CENTER_VERTICAL
        }
        val height = Ui.dp(activity, 40)

        // The language: its own name, a globe before it and a small arrow after it.
        val language = android.widget.LinearLayout(activity).apply {
            orientation = android.widget.LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
            setPadding(Ui.dp(activity, 12), 0, Ui.dp(activity, 10), 0)
            background = outlined(activity)
            contentDescription = tr("Ilova tili: {0}. Oʻzgartirish", Lang.name(Lang.chosen(activity)))
        }
        language.addView(icon(activity, R.drawable.ic_language, 18))
        language.addView(Ui.label(activity, Lang.name(Lang.chosen(activity)), 14f, R.color.text, weight = 600).apply { maxLines = 1 },
            android.widget.LinearLayout.LayoutParams(
                android.widget.LinearLayout.LayoutParams.WRAP_CONTENT,
                android.widget.LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply {
                leftMargin = Ui.dp(activity, 8)
                rightMargin = Ui.dp(activity, 4)
            })
        language.addView(icon(activity, R.drawable.ic_down, 16, R.color.text_second))
        Ui.tap(language, 20) { languages(activity, onChange) }
        row.addView(language, android.widget.LinearLayout.LayoutParams(android.widget.LinearLayout.LayoutParams.WRAP_CONTENT, height))

        // Light or dark: one tap to the other one.
        val dark = isDark(activity)
        val look = android.widget.FrameLayout(activity).apply {
            background = outlined(activity)
            contentDescription = if (dark) tr("Yorugʻ rejimga oʻtish") else tr("Tungi rejimga oʻtish")
            addView(icon(activity, if (dark) R.drawable.ic_sun else R.drawable.ic_dark, 20),
                android.widget.FrameLayout.LayoutParams(Ui.dp(activity, 20), Ui.dp(activity, 20), android.view.Gravity.CENTER))
        }
        Ui.tap(look, 20) {
            Look.set(activity, if (dark) Look.LIGHT else Look.DARK)
            onChange()
        }
        row.addView(look, android.widget.LinearLayout.LayoutParams(height, height).apply { leftMargin = Ui.dp(activity, 8) })
        return row
    }

    /** Dark now: as chosen, or as the phone is set when the choice is "Tizim boʻyicha". */
    fun isDark(activity: Activity): Boolean = Look.night(activity)
        ?: ((activity.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES)

    private fun outlined(activity: Activity) = android.graphics.drawable.GradientDrawable().apply {
        cornerRadius = Ui.dp(activity, 20).toFloat()
        setColor(activity.getColor(R.color.card))
        setStroke(Ui.dp(activity, 1), activity.getColor(R.color.line))
    }

    private fun icon(activity: Activity, drawable: Int, sizeDp: Int, tint: Int = R.color.text): android.widget.ImageView =
        android.widget.ImageView(activity).apply {
            setImageResource(drawable)
            imageTintList = android.content.res.ColorStateList.valueOf(activity.getColor(tint))
            importantForAccessibility = android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO
            layoutParams = android.widget.LinearLayout.LayoutParams(Ui.dp(activity, sizeDp), Ui.dp(activity, sizeDp))
        }

    /**
     * The three languages in a sheet from the bottom, each in its own words, the one in use
     * marked. A tap keeps the choice and the screen is drawn again in it.
     */
    private fun languages(activity: Activity, onChange: () -> Unit) {
        val dialog = android.app.Dialog(activity)
        dialog.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE)
        val column = android.widget.LinearLayout(activity).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            setPadding(Ui.dp(activity, 20), Ui.dp(activity, 10), Ui.dp(activity, 20), Ui.dp(activity, 24))
            background = android.graphics.drawable.GradientDrawable().apply {
                val r = Ui.dp(activity, 24).toFloat()
                cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
                setColor(activity.getColor(R.color.card))
            }
        }
        column.addView(android.view.View(activity).apply { background = Ui.rounded(activity, R.color.line, 3) },
            android.widget.LinearLayout.LayoutParams(Ui.dp(activity, 40), Ui.dp(activity, 5)).apply {
                gravity = android.view.Gravity.CENTER_HORIZONTAL
                bottomMargin = Ui.dp(activity, 14)
            })
        column.addView(Ui.label(activity, tr("Ilova tili"), 20f, heading = true).apply {
            setPadding(Ui.dp(activity, 4), 0, 0, Ui.dp(activity, 10))
        })
        val now = Lang.chosen(activity)
        for (code in L.ALL) {
            val on = code == now
            val line = android.widget.LinearLayout(activity).apply {
                orientation = android.widget.LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL
                minimumHeight = Ui.dp(activity, 56)
                setPadding(Ui.dp(activity, 14), 0, Ui.dp(activity, 14), 0)
                if (on) background = Ui.rounded(activity, R.color.brand_tint, 14)
                contentDescription = if (on) tr("{0}, tanlangan", Lang.name(code)) else Lang.name(code)
            }
            line.addView(Ui.label(activity, Lang.name(code), 17f, if (on) R.color.brand_text else R.color.text, weight = if (on) 700 else 500),
                android.widget.LinearLayout.LayoutParams(0, android.widget.LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            if (on) line.addView(icon(activity, R.drawable.ic_check, 22, R.color.brand_text))
            Ui.tap(line, 14) {
                dialog.dismiss()
                if (!on) {
                    Lang.pick(activity, code)
                    onChange()
                }
            }
            column.addView(line, android.widget.LinearLayout.LayoutParams(
                android.widget.LinearLayout.LayoutParams.MATCH_PARENT,
                android.widget.LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = Ui.dp(activity, 4) })
        }
        dialog.setContentView(column)
        dialog.window?.let { window ->
            window.setBackgroundDrawableResource(android.R.color.transparent)
            window.setGravity(android.view.Gravity.BOTTOM)
            window.setLayout(android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.WRAP_CONTENT)
            window.attributes = window.attributes.apply { windowAnimations = android.R.style.Animation_InputMethod }
        }
        dialog.show()
    }
}
