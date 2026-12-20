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
 * The language and the look (light, dark or as the phone is set), chosen before anything else: on
 * the first screen and on the sign-in, so the app opens the way the family picked from the first
 * day. Both stay on this phone; Profil, "Koʻrinish va til" changes them later. [onChange] redraws
 * the screen (the activity's recreate), in the new language or look.
 */
object LookPicker {
    fun view(activity: Activity, onChange: () -> Unit): android.view.View {
        val box = android.widget.LinearLayout(activity).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            gravity = android.view.Gravity.CENTER_HORIZONTAL
        }
        box.addView(row(activity, L.ALL.map { it to Lang.name(it) }, Lang.chosen(activity)) { code ->
            Lang.pick(activity, code)
            onChange()
        })
        box.addView(Ui.gap(activity, 8))
        val looks = listOf(Look.LIGHT, Look.DARK, Look.SYSTEM).map { it to Look.name(it) }
        box.addView(row(activity, looks, Look.mode(activity)) { mode ->
            Look.set(activity, mode)
            onChange()
        })
        return box
    }

    /** One row of chips; the chosen one is filled. A tap on another keeps it and redraws. */
    private fun row(activity: Activity, options: List<Pair<String, String>>, chosen: String, onPick: (String) -> Unit): android.view.View {
        val row = android.widget.LinearLayout(activity).apply {
            orientation = android.widget.LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER
        }
        for ((index, option) in options.withIndex()) {
            val (key, name) = option
            val on = key == chosen
            row.addView(Ui.label(activity, name, 14f, if (on) R.color.on_brand else R.color.brand_text, weight = 600).apply {
                gravity = android.view.Gravity.CENTER
                maxLines = 1
                minHeight = Ui.dp(activity, 40)
                setPadding(Ui.dp(activity, 12), 0, Ui.dp(activity, 12), 0)
                background = Ui.rounded(activity, if (on) R.color.brand else R.color.brand_tint, 20)
                contentDescription = if (on) tr("{0}, tanlangan", name) else name
                Ui.tap(this, 20, onDark = on) { if (!on) onPick(key) }
            }, android.widget.LinearLayout.LayoutParams(
                android.widget.LinearLayout.LayoutParams.WRAP_CONTENT,
                android.widget.LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { if (index > 0) leftMargin = Ui.dp(activity, 8) })
        }
        return row
    }
}
