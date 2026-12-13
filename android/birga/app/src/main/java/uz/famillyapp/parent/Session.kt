package uz.famillyapp.parent

import android.content.Context
import org.json.JSONObject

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

    /** The server exchanged the refresh token for a newer one (Api.renew): this sign-in goes on. */
    fun setRefresh(context: Context, refresh: String) {
        prefs(context).edit().putString("refresh", refresh).apply()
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

    /**
     * The home screen's last answers (me, families, overview) as one text, so the app opens on
     * them at once and refreshes after: no empty "Yuklanmoqda…" at every start. Kept with the
     * session, so signing out forgets it too.
     */
    fun home(context: Context): String = prefs(context).getString("home", "") ?: ""

    fun setHome(context: Context, text: String) {
        prefs(context).edit().putString("home", text).apply()
    }

    fun signOut(context: Context) {
        prefs(context).edit().clear().apply()
    }

    /** This whole sign-in, to be put back later: the developer's account switch (Dev.kt, DevAccounts). */
    fun snapshot(context: Context): JSONObject {
        val saved = JSONObject()
        for ((key, value) in prefs(context).all) {
            when (value) {
                is String -> saved.put(key, value)
                is Boolean -> saved.put(key, value)
            }
        }
        return saved
    }

    /** Puts back a sign-in from [snapshot] in place of the current one. */
    fun restore(context: Context, saved: JSONObject) {
        val edit = prefs(context).edit().clear()
        for (key in saved.keys()) {
            when (val value = saved.get(key)) {
                is String -> edit.putString(key, value)
                is Boolean -> edit.putBoolean(key, value)
            }
        }
        edit.commit()
    }
}
