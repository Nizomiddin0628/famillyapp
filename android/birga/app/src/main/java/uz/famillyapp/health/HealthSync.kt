package uz.famillyapp.health

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import org.json.JSONArray
import org.json.JSONObject
import uz.famillyapp.child.Journal
import uz.famillyapp.child.Queues
import uz.famillyapp.child.Store
import uz.famillyapp.child.Sync
import uz.famillyapp.parent.Session
import java.util.concurrent.Executors

/**
 * What Sog'lom hayot sends and fetches, for both parts of the app: the child's phone with its
 * device token (device/...), an adult's phone with the sign-in (me/... and families/...).
 * Finished runs and exercises wait in a file until the server has them, as task hand-ins do.
 */
object HealthSync {
    const val CHILD = "child"
    const val ADULT = "adult"

    /** A parent (or grandparent) looking at a child's days: children/<id>/health/... with the sign-in. */
    const val PARENT = "parent"

    /** The queue of the child's workouts; Queues.clearAll removes it with the pairing. */
    const val CHILD_QUEUE = "queue-workouts-child.json"
    private const val ADULT_QUEUE = "queue-workouts-adult.json"

    private val worker = Executors.newSingleThreadExecutor()

    private fun queue(who: String) = if (who == CHILD) CHILD_QUEUE else ADULT_QUEUE

    /** An answer of either part's API, reduced to what this needs. status 0 = no answer. */
    private class Answer(val status: Int, val json: JSONObject?) {
        val ok get() = status in 200..299
        val refused get() = status in 400..499
    }

    /** null = this phone cannot send for [who] now (not connected, not signed in). Blocking. */
    private fun send(context: Context, who: String, method: String, path: String, body: JSONObject?): Answer? {
        if (who == CHILD) {
            if (Store.status(context) != Store.ACTIVE) return null
            val token = Store.token(context) ?: return null
            val reply = uz.famillyapp.child.Api.call(method, "device/$path", token, body)
            return Answer(reply.status, reply.json)
        }
        if (!Session.signedIn(context)) return null
        val whole = path.startsWith("families/") || path.startsWith("children/")
        val reply = uz.famillyapp.parent.Api.call(context, method, if (whole) path else "me/$path", body)
        return Answer(reply.status, reply.obj)
    }

    // --- Workouts --------------------------------------------------------------------------------

    /**
     * A finished run or exercise. Kept on disk first, then sent. [then] runs on a background
     * thread with the server's task_problem ("" = handed in, or no task was named) or null when it
     * could not be sent yet (it waits and goes later).
     */
    fun saveWorkout(context: Context, who: String, body: JSONObject, then: ((String?) -> Unit)? = null) {
        val app = context.applicationContext
        val id = body.getString("client_id")
        Queues.add(app, queue(who), JSONObject().put("id", id).put("body", body))
        if (who == CHILD) Journal.add(app, "WORKOUT", "${body.optString("kind")} count=${body.optInt("count")} seconds=${body.optInt("seconds")}")
        worker.execute { then?.invoke(flushNow(app, who)[id]) }
    }

    fun flush(context: Context) {
        val app = context.applicationContext
        worker.execute {
            flushNow(app, CHILD)
            flushNow(app, ADULT)
        }
    }

    /** Sends what waits for [who]; blocking. Returns client_id → task_problem for what was sent. */
    fun flushNow(context: Context, who: String): Map<String, String> {
        val answers = HashMap<String, String>()
        var handedIn = false
        for (item in Queues.items(context, queue(who))) {
            val id = item.optString("id")
            val body = item.optJSONObject("body") ?: continue
            val reply = send(context, who, "POST", "workouts/", body) ?: break
            when {
                reply.ok -> {
                    Queues.remove(context, queue(who), setOf(id))
                    val problem = reply.json?.optString("task_problem").orEmpty()
                    answers[id] = problem
                    if (body.has("task") && problem.isEmpty()) handedIn = true
                }
                reply.refused -> {
                    // The server will never take it (too old, a bad value): it must not block the rest.
                    Queues.remove(context, queue(who), setOf(id))
                    if (who == CHILD) Journal.add(context, "ERROR", "workout refused ${reply.status} ${reply.json?.optString("code")}")
                    answers[id] = reply.json?.optString("code").orEmpty().ifEmpty { "refused" }
                }
                else -> break // no internet or the server is down: next time
            }
        }
        // The task is "Tekshirilmoqda" now: the child's list should say so.
        if (handedIn && who == CHILD) Sync.lists(context)
        return answers
    }

    // --- Steps -----------------------------------------------------------------------------------

    /** Read the step counter and send the days the server does not have yet. Blocking. */
    fun stepsNow(context: Context, who: String) {
        if (!Steps.available(context) || !Steps.allowed(context)) return
        Steps.read(context)
        for ((day, steps) in Steps.unsent(context, who).entries.sortedBy { it.key }) {
            val reply = send(context, who, "PUT", "steps/", JSONObject().put("date", day).put("steps", steps)) ?: return
            if (!reply.ok && !reply.refused) return
            Steps.sent(context, who, day, steps)
        }
    }

    /** An adult's steps go to the server every hour or so, whether the app is open or not. */
    fun scheduleAdultSteps(context: Context) {
        if (!Steps.available(context) || !Steps.allowed(context)) return
        val alarms = context.getSystemService(AlarmManager::class.java) ?: return
        val hour = AlarmManager.INTERVAL_HOUR
        // Inexact and not waking the phone: it goes with the next moment the phone is awake anyway.
        alarms.setInexactRepeating(AlarmManager.ELAPSED_REALTIME, SystemClock.elapsedRealtime() + hour, hour, StepsReceiver.intent(context))
    }

    // --- The page ----------------------------------------------------------------------------------

    private fun pagePrefs(context: Context) = context.applicationContext.getSharedPreferences("health", Context.MODE_PRIVATE)

    /** The last health page (device/health/ or families/<id>/health/), to show at once and without internet. */
    fun cached(context: Context, who: String): JSONObject? = try {
        pagePrefs(context).getString("page_$who", null)?.let { JSONObject(it) }
    } catch (e: Exception) {
        null
    }

    /** Fetches the page anew; blocking. Null when there is no answer (the cached one stays). */
    fun load(context: Context, who: String, family: String): JSONObject? {
        val reply = send(context, who, "GET", if (who == CHILD) "health/" else "families/$family/health/", null) ?: return null
        val page = reply.json?.takeIf { reply.ok } ?: return null
        pagePrefs(context).edit().putString("page_$who", page.toString()).apply()
        return page
    }

    // --- History: days, and one day with its routes (0.10) --------------------------------------------

    private fun healthPath(who: String, child: String, rest: String) =
        if (who == PARENT) "children/$child/health/$rest" else "health/$rest"

    private fun sender(who: String) = if (who == PARENT) ADULT else who

    /** The last [count] days (oldest first), or null without an answer. Blocking; cached for offline. */
    fun days(context: Context, who: String, child: String, count: Int): JSONObject? {
        val key = "days_${who}_${child}_$count"
        val reply = send(context, sender(who), "GET", healthPath(who, child, "days/?days=$count"), null)
        val page = reply?.json?.takeIf { reply.ok }
        if (page != null) pagePrefs(context).edit().putString(key, page.toString()).apply()
        return page ?: try {
            pagePrefs(context).getString(key, null)?.let { JSONObject(it) }
        } catch (e: Exception) {
            null
        }
    }

    /** One day with its runs' routes ([date] "" = today), or null. Blocking; today's is cached. */
    fun day(context: Context, who: String, child: String, date: String): JSONObject? {
        val key = "day_${who}_$child"
        val reply = send(context, sender(who), "GET", healthPath(who, child, "day/" + if (date.isEmpty()) "" else "?date=$date"), null)
        val page = reply?.json?.takeIf { reply.ok }
        if (page != null && date.isEmpty()) pagePrefs(context).edit().putString(key, page.toString()).apply()
        if (page != null || date.isNotEmpty()) return page
        return cachedDay(context, who, child)
    }

    fun cachedDay(context: Context, who: String, child: String): JSONObject? = try {
        pagePrefs(context).getString("day_${who}_$child", null)?.let { JSONObject(it) }
    } catch (e: Exception) {
        null
    }

    /** The routes of a day's runs, in the order run. */
    fun routes(day: JSONObject?): List<List<RoutePoint>> {
        val workouts = day?.optJSONArray("workouts") ?: return emptyList()
        val out = ArrayList<List<RoutePoint>>()
        for (i in 0 until workouts.length()) {
            val points = workouts.optJSONObject(i)?.optJSONArray("route") ?: continue
            parse(points).takeIf { it.isNotEmpty() }?.let { out.add(it) }
        }
        return out
    }

    fun parse(points: JSONArray): List<RoutePoint> {
        val out = ArrayList<RoutePoint>(points.length())
        for (i in 0 until points.length()) {
            val p = points.optJSONArray(i) ?: continue
            out.add(RoutePoint(p.optDouble(0), p.optDouble(1), p.optInt(2)))
        }
        return out
    }

    // --- The weight for the calories the phone shows at once -------------------------------------------

    /** Kept from the last health page: the run screen shows a run's calories before the server's. */
    fun rememberWeight(context: Context, who: String, kg: Int) {
        if (kg > 0) pagePrefs(context).edit().putInt("weight_$who", kg).apply()
    }

    fun weight(context: Context, who: String): Int =
        pagePrefs(context).getInt("weight_$who", Burn.usualWeight(who == CHILD))
}

/** The adult's hourly step upload (see HealthSync.scheduleAdultSteps). */
class StepsReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        val app = context.applicationContext
        Thread {
            try {
                HealthSync.stepsNow(app, HealthSync.ADULT)
                HealthSync.flushNow(app, HealthSync.ADULT)
            } catch (e: Exception) {
                // Next hour.
            } finally {
                pending.finish()
            }
        }.start()
    }

    companion object {
        fun intent(context: Context): PendingIntent = PendingIntent.getBroadcast(
            context,
            0,
            Intent(context, StepsReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}
