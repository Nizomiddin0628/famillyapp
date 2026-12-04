package uz.famillyapp

import android.app.Activity
import android.content.Context
import android.content.res.Configuration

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

    fun name(mode: String): String = when (mode) {
        LIGHT -> "Yorugʻ"
        DARK -> "Qorongʻi"
        else -> "Tizim boʻyicha"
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

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(newBase)
        look = Look.mode(newBase)
        val night = Look.night(newBase) ?: return
        val change = Configuration()
        // A new Configuration says "font scale 1": 0 means "leave the phone's own font size".
        change.fontScale = 0f
        change.uiMode = if (night) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
        applyOverrideConfiguration(change)
    }

    override fun onResume() {
        super.onResume()
        if (look != Look.mode(this)) recreate()
    }
}
