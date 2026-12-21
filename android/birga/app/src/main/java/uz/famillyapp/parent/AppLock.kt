package uz.famillyapp.parent

import android.app.Activity
import android.app.Application
import android.content.Context
import android.os.Bundle
import android.os.SystemClock
import java.security.MessageDigest
import java.security.SecureRandom

/**
 * The app's own lock for the adults' part (0.13): a 4-digit code of this phone, asked when the app
 * opens and again after it has been away for [AWAY_MS], so a child who picks up a parent's phone
 * cannot open Birga and change the rules, the limit or the permissions. A fingerprint (or the
 * phone's face unlock) may open it too, where the phone has one.
 *
 * The code stays on this phone only, as a salted hash; the server never sees it. Forgotten, it is
 * replaced after a new sign-in by SMS (PinActivity). Five wrong codes in a row make the next try wait.
 */
object AppLock {
    /** Away this long (no screen of the app in front) and the code is asked again. */
    const val AWAY_MS = 30_000L

    const val LENGTH = 4
    private const val FREE_TRIES = 5

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences("app_lock", Context.MODE_PRIVATE)

    /** Open since the code was last given, in this process. A new process starts locked. */
    @Volatile
    private var open = false

    private var inFront = 0
    private var leftAt = 0L

    /** Counts the app's screens in front: the lock closes when it has been away for [AWAY_MS]. */
    fun watch(app: Application) {
        app.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityStarted(activity: Activity) {
                if (inFront == 0 && leftAt > 0 && SystemClock.elapsedRealtime() - leftAt > AWAY_MS) open = false
                inFront++
            }

            override fun onActivityStopped(activity: Activity) {
                inFront = (inFront - 1).coerceAtLeast(0)
                if (inFront == 0) leftAt = SystemClock.elapsedRealtime()
            }

            // Every screen of the adults' part, whatever it is built on (Screen, the health pages,
            // the teacher's part), shows the lock first when the app is locked.
            override fun onActivityResumed(activity: Activity) {
                if (guarded(activity) && needed(activity)) PinActivity.ask(activity)
            }

            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}
            override fun onActivityPaused(activity: Activity) {}
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
            override fun onActivityDestroyed(activity: Activity) {}
        })
    }

    /**
     * The screens the lock stands before: all but the lock itself, the first screen, the sign-in,
     * the developer's screen and the child's part (a child's phone has no adult signed in anyway).
     */
    private fun guarded(activity: Activity): Boolean {
        if (activity is PinActivity || activity is LoginActivity) return false
        if (activity is uz.famillyapp.StartActivity || activity is uz.famillyapp.DevActivity) return false
        return !activity.javaClass.name.startsWith("uz.famillyapp.child.")
    }

    fun isSet(context: Context): Boolean = prefs(context).contains("hash")

    /** The code is to be given (or made, the first time) before an adult's screen shows. */
    fun needed(context: Context): Boolean = Session.signedIn(context) && (!isSet(context) || !open)

    fun opened() {
        open = true
    }

    /** The phone moved between parts: the code is asked on the way into the adults' part. */
    fun close() {
        open = false
    }

    fun set(context: Context, code: String) {
        val reset = prefs(context).getBoolean("reset", false)
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }
        prefs(context).edit().clear().putString("salt", salt).putString("hash", hash(salt, code))
            .putBoolean("biometric", biometric(context)).apply()
        open = true
        // A code made after «Kodni unutdingizmi?»: every adult of the family hears it, so someone
        // holding the phone who reset it does not go unnoticed.
        if (reset) {
            val app = context.applicationContext
            Thread { Api.call(app, "POST", "me/code-reset/") }.start()
        }
    }

    /** «Kodni unutdingizmi?»: no code on this phone, and the next one made is told to the family. */
    fun forget(context: Context) {
        prefs(context).edit().clear().putBoolean("reset", true).apply()
        open = false
    }

    /** Signing out on purpose, or a forgotten code: the next adult makes their own. */
    fun clear(context: Context) {
        prefs(context).edit().clear().apply()
        open = false
    }

    fun biometric(context: Context): Boolean = prefs(context).getBoolean("biometric", true)

    fun setBiometric(context: Context, on: Boolean) {
        prefs(context).edit().putBoolean("biometric", on).apply()
    }

    /** Milliseconds until the next try is allowed after too many wrong codes; 0 = now. */
    fun waitMs(context: Context): Long = (prefs(context).getLong("wait_until", 0) - System.currentTimeMillis()).coerceAtLeast(0)

    /** True and the app opens when [code] is this phone's; a wrong one counts towards the wait. */
    fun check(context: Context, code: String): Boolean {
        val p = prefs(context)
        val salt = p.getString("salt", null) ?: return false
        if (MessageDigest.isEqual(hash(salt, code).toByteArray(), (p.getString("hash", "") ?: "").toByteArray())) {
            p.edit().putInt("fails", 0).putLong("wait_until", 0).apply()
            open = true
            return true
        }
        val fails = p.getInt("fails", 0) + 1
        val edit = p.edit().putInt("fails", fails)
        if (fails >= FREE_TRIES) edit.putLong("wait_until", System.currentTimeMillis() + waitAfter(fails))
        edit.apply()
        return false
    }

    /** 30 seconds after the fifth wrong code, then twice as long each time, at most 15 minutes. */
    fun waitAfter(fails: Int): Long = if (fails < FREE_TRIES) 0L else minOf(30_000L shl (fails - FREE_TRIES).coerceAtMost(5), 15 * 60_000L)

    private fun hash(salt: String, code: String): String {
        var bytes = (salt + code).toByteArray()
        val digest = MessageDigest.getInstance("SHA-256")
        // Many rounds: four digits are few, so each guess made from a copied file costs time.
        repeat(20_000) { bytes = digest.digest(bytes) }
        return bytes.joinToString("") { "%02x".format(it) }
    }
}
