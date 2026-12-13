package uz.famillyapp.child

import android.content.Context
import android.location.Location
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import uz.famillyapp.lib.Gps

/**
 * Jonli kuzatuv: while an adult has the child's place open in the parents' app, this phone sends
 * its place about every 10 seconds, from GPS; nobody looking, nothing of the kind (the 10-minute
 * alarm alone). The parents' app asks again every 35 seconds while the page is open, and each ask
 * keeps this going for [WINDOW_MS] more, so it stops by itself about a minute and a half after the
 * page was closed. The ask arrives by push (PushInbox, "locate_now") or, without push, with the
 * server's answers (X-Locate, see Sync.answerLocate).
 */
object Live {
    /** How long one ask keeps the GPS on. */
    private const val WINDOW_MS = 90_000L

    /** One place sent this often at most. */
    private const val EVERY_MS = 10_000L

    /** A fix worse than this waits for a better one, unless nothing was sent for [ROUGH_AFTER_MS]. */
    private const val GOOD_M = 100f
    private const val ROUGH_AFTER_MS = 30_000L

    private val main = Handler(Looper.getMainLooper())
    private var feed: Gps.Feed? = null
    private var sentAt = 0L

    /** GPS is on for an adult who is looking. Read from any thread. */
    @Volatile
    var running = false
        private set

    private val end = Runnable {
        feed?.stop()
        feed = null
        running = false
    }

    /** An adult asked: the GPS on for [WINDOW_MS] more. False when this phone may not tell its place. */
    fun start(context: Context): Boolean {
        if (!Places.allowed(context)) return false
        val app = context.applicationContext
        main.post {
            main.removeCallbacks(end)
            main.postDelayed(end, WINDOW_MS)
            if (feed == null) {
                val made = Gps.Feed(app) { fix -> got(app, fix) }
                if (made.start()) {
                    feed = made
                    running = true
                    sentAt = 0L
                    Journal.add(app, "PLACE", "live")
                }
            }
        }
        return true
    }

    private fun got(context: Context, fix: Location) {
        val now = SystemClock.elapsedRealtime()
        if (sentAt != 0L && now - sentAt < EVERY_MS) return
        val rough = fix.hasAccuracy() && fix.accuracy > GOOD_M
        if (rough && sentAt != 0L && now - sentAt < ROUGH_AFTER_MS) return
        sentAt = now
        Sync.live(context, fix)
    }
}
