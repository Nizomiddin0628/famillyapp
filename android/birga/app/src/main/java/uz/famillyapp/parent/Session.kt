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

    fun signOut(context: Context) {
        prefs(context).edit().clear().apply()
    }
}
