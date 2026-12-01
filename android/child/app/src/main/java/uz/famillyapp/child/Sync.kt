package uz.famillyapp.child

import android.content.Context
import android.content.Intent
import android.os.BatteryManager
import android.os.Build
import android.os.SystemClock
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.Executors

/**
 * Everything the phone tells the server and asks from it, one call at a time on its own thread:
 * the rules, "I am alive", the list of apps, and alerts for the parents.
 *
 * Firebase push is not connected yet, so the rules are asked for every couple of minutes while
 * the screen is on. The answer carries an ETag: when nothing changed the server sends an empty 304.
 */
object Sync {
    private val worker = Executors.newSingleThreadExecutor()

    /** Rules, apps and waiting alerts, in the background. */
    fun all(context: Context) {
        val app = context.applicationContext
        worker.execute {
            rulesNow(app)
            heartbeatNow(app)
            appsNow(app)
            alertsNow(app)
        }
    }

    fun rules(context: Context) {
        val app = context.applicationContext
        worker.execute {
            rulesNow(app)
            alertsNow(app)
        }
    }

    fun alert(context: Context, kind: String, detail: String) {
        val app = context.applicationContext
        worker.execute {
            Store.setWaitingAlerts(app, Store.waitingAlerts(app) + "$kind|$detail")
            alertsNow(app)
        }
    }

    // --- The calls themselves (blocking) -------------------------------------------------------

    private fun rulesNow(context: Context) {
        val token = activeToken(context) ?: return
        val reply = Api.call("GET", "device/rules/", token, etag = Store.rulesEtag(context))
        if (!seen(context, reply)) return
        val json = reply.json
        if (reply.status == 200 && json != null) {
            Decider.parseTime(json.optString("server_time"))?.let { TrueTime.learn(it, SystemClock.elapsedRealtime()) }
            json.remove("server_time") // it changes with every answer and is not a rule
            Store.setRules(context, json.toString(), reply.etag)
            Journal.add(context, "RULES", "version=${json.optInt("version")} limit=${json.opt("limit_today_minutes")}")
            GuardService.rulesChanged()
        }
    }

    /**
     * "I am alive", with the battery level. [event] "shutdown" when the phone is being switched
     * off, so the parents are not told that it went silent. Returns whether the server answered.
     */
    fun heartbeatNow(context: Context, event: String? = null, timeoutMs: Int = 10_000): Boolean {
        val token = activeToken(context) ?: return false
        val body = JSONObject()
            .put("app_version", Config.APP_VERSION)
            .put("os_version", Build.VERSION.RELEASE ?: "")
        battery(context)?.let { body.put("battery_percent", it) }
        if (event != null) body.put("event", event)
        val reply = Api.call("POST", "device/heartbeat/", token, body, timeoutMs = timeoutMs)
        if (!seen(context, reply)) return false
        val json = reply.json
        if (reply.ok && json != null) {
            Decider.parseTime(json.optString("server_time"))?.let { TrueTime.learn(it, SystemClock.elapsedRealtime()) }
        }
        return reply.ok
    }

    /** The apps with an icon, so the parent can choose which ones to block. Sent when the list changes, or once a day. */
    private fun appsNow(context: Context) {
        val token = activeToken(context) ?: return
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = try {
            @Suppress("DEPRECATION")
            context.packageManager.queryIntentActivities(launcher, 0)
                .map { it.activityInfo.packageName to it.loadLabel(context.packageManager).toString() }
                .filter { it.first != context.packageName && it.first.length <= 200 }
                .distinctBy { it.first }
                .sortedBy { it.first }
                .take(1000)
        } catch (e: Exception) {
            return
        }
        val hash = apps.hashCode().toString()
        val now = System.currentTimeMillis()
        val fresh = now - Store.getLong(context, Store.APPS_SENT_AT) < Config.APPS_EVERY_MS
        if (fresh && hash == Store.getString(context, Store.APPS_HASH)) return
        val body = JSONArray()
        for ((app, label) in apps) body.put(JSONObject().put("package", app).put("label", label.take(80)))
        val reply = Api.call("PUT", "device/apps/", token, body)
        if (seen(context, reply) && reply.ok) {
            Store.setString(context, Store.APPS_HASH, hash)
            Store.setLong(context, Store.APPS_SENT_AT, now)
        }
    }

    private fun alertsNow(context: Context) {
        val token = activeToken(context) ?: return
        for (entry in Store.waitingAlerts(context)) {
            val kind = entry.substringBefore('|')
            val detail = entry.substringAfter('|', "")
            val reply = Api.call("POST", "device/alerts/", token, JSONObject().put("kind", kind).put("detail", detail))
            if (!seen(context, reply)) return
            // Sent, or refused for good (a 400 will not get better by trying again): either way it leaves the queue.
            if (reply.ok || reply.status in 400..499) Store.setWaitingAlerts(context, Store.waitingAlerts(context) - entry)
        }
    }

    // --- Helpers -----------------------------------------------------------------------------

    private fun activeToken(context: Context): String? =
        if (Store.status(context) == Store.ACTIVE) Store.token(context) else null

    /**
     * Notes the contact. False when there was no answer, or when the server no longer knows this
     * phone (a parent disconnected it, or the child was removed): then the phone goes back to the
     * pairing screen and the protection stops.
     */
    private fun seen(context: Context, reply: Reply): Boolean {
        if (reply.offline) return false
        if (reply.status == 401) {
            unpair(context)
            return false
        }
        Store.setLong(context, Store.LAST_CONTACT, System.currentTimeMillis())
        return true
    }

    fun unpair(context: Context) {
        if (Store.status(context) == Store.NONE) return
        Journal.add(context, "UNPAIRED", "the server no longer knows this phone")
        Store.clearPairing(context)
        HeartbeatReceiver.cancel(context)
        GuardService.stop(context)
    }

    private fun battery(context: Context): Int? = try {
        val manager = context.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
        manager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY).takeIf { it in 0..100 }
    } catch (e: Exception) {
        null
    }
}
