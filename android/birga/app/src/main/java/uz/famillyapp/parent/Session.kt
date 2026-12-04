package uz.famillyapp.parent

import android.content.Context

/** The parent's sign-in and the family the screens work on, in the app's private folder (no backup). */
object Session {
    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences("session", Context.MODE_PRIVATE)

    fun access(context: Context): String = prefs(context).getString("access", "") ?: ""
    fun refresh(context: Context): String = prefs(context).getString("refresh", "") ?: ""
    fun signedIn(context: Context): Boolean = refresh(context).isNotEmpty()

    fun signIn(context: Context, access: String, refresh: String) {
        prefs(context).edit().putString("access", access).putString("refresh", refresh).apply()
    }

    fun setAccess(context: Context, access: String) {
        prefs(context).edit().putString("access", access).apply()
    }

    fun family(context: Context): String = prefs(context).getString("family", "") ?: ""

    fun setFamily(context: Context, id: String) {
        prefs(context).edit().putString("family", id).apply()
    }

    /** Marked as staff in the admin: this adult has the developer's mode in every build (see Dev). */
    fun staff(context: Context): Boolean = prefs(context).getBoolean("staff", false)

    fun setStaff(context: Context, value: Boolean) {
        if (value != staff(context)) prefs(context).edit().putBoolean("staff", value).apply()
    }

    /** The push token this sign-in already gave the server (PushInbox). Cleared with the sign-in. */
    fun pushSent(context: Context): String = prefs(context).getString("push_sent", "") ?: ""

    fun setPushSent(context: Context, token: String) {
        prefs(context).edit().putString("push_sent", token).apply()
    }

    fun signOut(context: Context) {
        prefs(context).edit().clear().apply()
    }
}
