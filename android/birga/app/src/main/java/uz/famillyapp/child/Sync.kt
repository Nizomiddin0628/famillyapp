package uz.famillyapp.child

import android.content.Context
import android.content.Intent
import android.location.Location
import android.os.BatteryManager
import android.os.Build
import android.os.SystemClock
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID
import java.util.concurrent.Executors

/**
 * Everything the phone tells the server and asks from it, one call at a time on its own thread:
 * the rules, "I am alive", the list of apps, alerts, today's tasks and points, task hand-ins,
 * locations, SOS and screen time.
 *
 * What has to reach the server (a hand-in, an SOS, a location) is first put in a queue on the
 * phone (see Queues) and sent from there, so it survives a missing internet connection.
 * The rules are asked for every couple of minutes while the screen is on, and at once when a push
 * says they changed (PushInbox). The answer carries an ETag: when nothing changed the server sends an empty 304.
 */
object Sync {
    private val worker = Executors.newSingleThreadExecutor()

    /** Everything, in the background (the service starts, the phone was just connected). */
    fun all(context: Context) {
        val app = context.applicationContext
        worker.execute {
            rulesNow(app)
            heartbeatNow(app)
            appsNow(app)
            flushNow(app)
            listsNow(app)
            careNow(app)
            gamesNow(app)
            wordsNow(app)
            languagesNow(app)
            diaryNow(app)
            zonesNow(app)
        }
    }

    /** The family's places changed (a push): Android is given the new ones to watch. */
    fun zones(context: Context) {
        val app = context.applicationContext
        worker.execute { zonesNow(app) }
    }

    /** Android watches the places again this often, in case it dropped them (location turned off and on). */
    private const val ZONES_AGAIN_MS = 6 * 3_600_000L

    private fun zonesNow(context: Context) {
        val token = activeToken(context) ?: return
        val reply = Api.call("GET", "device/zones/", token)
        if (!seen(context, reply) || reply.status != 200) return
        val text = reply.text.ifEmpty { "[]" }
        val zones = try {
            JSONArray(text)
        } catch (e: Exception) {
            return
        }
        Store.setString(context, Store.ZONES, text)
        if (Fences.apply(context, zones)) Store.setLong(context, Store.ZONES_AT, System.currentTimeMillis())
    }

    /**
     * Android says the phone crossed a place's edge (FenceReceiver): the place it gave and a fresh
     * one go to the server now. [done] runs when that is over (the receiver may then end).
     */
    fun fenced(context: Context, location: Location?, done: () -> Unit) {
        val app = context.applicationContext
        worker.execute {
            try {
                if (Store.status(app) == Store.ACTIVE) {
                    if (location != null) place(app, location)
                    Places.current(app, 6_000)?.let { place(app, it) }
                    Store.setLong(app, Store.LAST_PLACE_AT, System.currentTimeMillis())
                    locationsNow(app)
                }
            } finally {
                done()
            }
        }
    }

    /** Kundalik: what was written down or ticked off here, then the diary. [then] runs afterwards. */
    fun diary(context: Context, then: (() -> Unit)? = null) {
        val app = context.applicationContext
        worker.execute {
            diaryNotesNow(app)
            diaryNow(app)
            then?.invoke()
        }
    }

    /** The brain games: rounds waiting to be sent, then the levels and today's points. [then] runs afterwards. */
    fun games(context: Context, then: (() -> Unit)? = null) {
        val app = context.applicationContext
        worker.execute {
            roundsNow(app)
            gamesNow(app)
            then?.invoke()
        }
    }

    /** Words: answers waiting to be sent, then today's words. [then] runs afterwards. */
    fun words(context: Context, then: (() -> Unit)? = null) {
        val app = context.applicationContext
        worker.execute {
            reviewsNow(app)
            wordsNow(app)
            then?.invoke()
        }
    }

    /** Language lessons: finished lessons waiting to be sent, then the parents' choices and the lessons done. [then] runs afterwards. */
    fun languages(context: Context, then: (() -> Unit)? = null) {
        val app = context.applicationContext
        worker.execute {
            lessonsNow(app)
            languagesNow(app)
            then?.invoke()
        }
    }

    /** Medicines and doctor's visits (a push said they changed, or the home screen opened). */
    fun care(context: Context) {
        val app = context.applicationContext
        worker.execute {
            dosesNow(app)
            careNow(app)
        }
    }

    /** The rules and whatever is waiting to be sent: every couple of minutes while the screen is on. */
    fun rules(context: Context) {
        val app = context.applicationContext
        worker.execute {
            rulesNow(app)
            flushNow(app)
        }
    }

    /** Today's tasks and the points, for the app's own screens. [then] runs on the worker afterwards. */
    fun lists(context: Context, then: (() -> Unit)? = null) {
        val app = context.applicationContext
        worker.execute {
            flushNow(app)
            listsNow(app)
            then?.invoke()
        }
    }

    /** A push asked where the phone is now ("Hozir yangilash" on the parent's phone): a location at once, if allowed. */
    fun locate(context: Context) {
        val app = context.applicationContext
        worker.execute { locateNow(app) }
    }

    /**
     * An adult opened the child's place. The place the phone has now goes at once (it may be a few
     * minutes old); then the GPS gives a fresh one about every 10 seconds while the adult looks (Live).
     */
    private fun locateNow(context: Context) {
        if (!Live.running && Places.allowed(context)) Places.current(context, 8_000)?.let { place(context, it) }
        Live.start(context)
        locationsNow(context)
    }

    /** A fix of Live: sent at once, not at the next alarm. */
    fun live(context: Context, location: Location) {
        val app = context.applicationContext
        worker.execute {
            if (Store.status(app) != Store.ACTIVE) return@execute
            place(app, location)
            Store.setLong(app, Store.LAST_PLACE_AT, System.currentTimeMillis())
            locationsNow(app)
        }
    }

    /**
     * The server's answers say when a parent asked where the phone is (X-Locate): without push
     * that is how the ask arrives, at the next rules check (every 2 minutes) or heartbeat. The
     * same ask comes in several answers; it is answered once. Runs on the thread of the call.
     */
    private fun answerLocate(context: Context, reply: Reply) {
        val asked = reply.locate?.takeIf { it.isNotBlank() } ?: return
        if (Store.getString(context, Store.LAST_LOCATE) == asked) return
        Store.setString(context, Store.LAST_LOCATE, asked)
        Journal.add(context, "PLACE", "asked by a parent")
        locateNow(context)
    }

    /** A push said this phone may have been disconnected: the server's answer decides (a 401 unpairs it). */
    fun check(context: Context) {
        val app = context.applicationContext
        worker.execute { heartbeatNow(app) }
    }

    /** Send what waits in the queues. */
    fun flush(context: Context) {
        val app = context.applicationContext
        worker.execute { flushNow(app) }
    }

    fun alert(context: Context, kind: String, detail: String) {
        val app = context.applicationContext
        worker.execute {
            Store.setWaitingAlerts(app, Store.waitingAlerts(app) + "$kind|$detail")
            alertsNow(app)
        }
    }

    // --- Putting things in the queues ------------------------------------------------------------

    /** A hand-in. [photo] is the name of a shrunk photo in Photos' folder, or "" for a task without one. */
    fun submit(context: Context, taskId: String, title: String, forDate: String, photo: String) {
        val item = JSONObject()
            .put("id", UUID.randomUUID().toString())
            .put("task", taskId)
            .put("title", title)
            .put("date", forDate)
            .put("photo", photo)
            .put("key", "")
            .put("tries", 0)
        Queues.add(context, Queues.SUBMISSIONS, item)
        Journal.add(context, "TASK", "queued task=$taskId photo=${photo.isNotEmpty()}")
        lists(context)
    }

    /** The SOS button. Sent at once; if there is no internet, again every few seconds for an hour. */
    fun sos(context: Context, location: Location?, then: (Boolean) -> Unit) {
        val item = JSONObject()
            .put("id", UUID.randomUUID().toString())
            .put("at", System.currentTimeMillis())
        battery(context)?.let { item.put("battery_percent", it) }
        if (location != null) {
            item.put("latitude", location.latitude).put("longitude", location.longitude)
            if (location.hasAccuracy()) item.put("accuracy_m", location.accuracy.toInt().coerceIn(0, 100_000))
        }
        Queues.add(context, Queues.SOS, item)
        Journal.add(context, "SOS", "pressed location=${location != null}")
        val app = context.applicationContext
        // Its own thread, not the worker: an SOS must not wait behind a photo upload.
        Thread {
            sosNow(app)
            then(Queues.size(app, Queues.SOS) == 0)
        }.start()
    }

    fun sosWaiting(context: Context): Boolean = Queues.size(context, Queues.SOS) > 0

    /**
     * "Meni olib keting". [then] gets true when the server took it. Not kept for later like an SOS:
     * a request that arrives an hour late would send a parent to a place the child has left, so
     * the child is told at once when it did not go out.
     */
    fun pickup(context: Context, location: Location?, then: (Boolean) -> Unit) {
        val app = context.applicationContext
        Thread {
            var sent = false
            val token = activeToken(app)
            if (token != null) {
                val body = JSONObject()
                battery(app)?.let { body.put("battery_percent", it) }
                if (location != null) {
                    body.put("latitude", location.latitude).put("longitude", location.longitude)
                    if (location.hasAccuracy()) body.put("accuracy_m", location.accuracy.toInt().coerceIn(0, 100_000))
                }
                val reply = Api.call("POST", "device/pickup/", token, body, timeoutMs = 8_000)
                sent = seen(app, reply) && reply.ok
                Journal.add(app, "PICKUP", if (sent) "sent" else "not sent ${reply.status}")
            }
            then(sent)
        }.start()
    }

    /** Places that other apps had the phone find are passed on this far apart at least (Places.Watch). */
    private const val MOVE_GAP_MS = 60_000L

    /** A fix worse than this (the mobile network alone, in the open) would jump about the map. */
    private const val MOVE_WORST_M = 150f

    @Volatile
    private var movedAt = 0L

    /**
     * Another app on the phone (a map, a taxi) had it find its place (Places.Watch, kept by the
     * service): the place costs nothing, so it goes to the parents now instead of at the next alarm.
     */
    fun moved(context: Context, location: Location) {
        val uptime = SystemClock.elapsedRealtime()
        if (location.hasAccuracy() && location.accuracy > MOVE_WORST_M) return
        if (movedAt != 0L && uptime - movedAt < MOVE_GAP_MS) return
        movedAt = uptime
        val app = context.applicationContext
        worker.execute {
            if (Store.status(app) != Store.ACTIVE || !Places.allowed(app)) return@execute
            place(app, location)
            // The alarm need not take a place of its own right after this one.
            Store.setLong(app, Store.LAST_PLACE_AT, System.currentTimeMillis())
            locationsNow(app)
        }
    }

    /** A location for the parents. Points with the same time are sent once. */
    fun place(context: Context, location: Location) {
        val shift = TrueTime.now(System.currentTimeMillis(), SystemClock.elapsedRealtime()) - System.currentTimeMillis()
        val time = location.time + shift // the fix's time by the server's clock
        if (time == Store.getLong(context, Store.LAST_PLACE_TIME)) return
        Store.setLong(context, Store.LAST_PLACE_TIME, time)
        val item = JSONObject()
            .put("id", UUID.randomUUID().toString())
            .put("latitude", location.latitude)
            .put("longitude", location.longitude)
            .put("recorded_at", iso(time))
        if (location.hasAccuracy()) item.put("accuracy_m", location.accuracy.toInt().coerceIn(0, 100_000))
        battery(context)?.let { item.put("battery_percent", it) }
        Queues.add(context, Queues.LOCATIONS, item)
    }

    /** Today's (or an earlier day's) screen time, seconds per app. Replaces what was waiting for that day. */
    fun usage(context: Context, day: String, seconds: Map<String, Int>) {
        if (day.isEmpty()) return
        val apps = JSONObject()
        var total = 0
        for ((app, value) in seconds.entries.sortedByDescending { it.value }.take(500)) {
            val clamped = value.coerceIn(0, 86_400)
            if (clamped <= 0 || app.length > 200) continue
            apps.put(app, clamped)
            total += clamped
        }
        val waiting = Queues.parse(Store.getString(context, Store.USAGE_WAITING)) ?: JSONObject()
        waiting.put(day, JSONObject().put("total", total.coerceAtMost(86_400)).put("apps", apps))
        // Days the server no longer takes (more than a week back) are not kept.
        val keep = waiting.keys().asSequence().toList().sorted().takeLast(8)
        val trimmed = JSONObject()
        for (key in keep) trimmed.put(key, waiting.get(key))
        Store.setString(context, Store.USAGE_WAITING, trimmed.toString())
    }

    // --- The calls themselves (blocking) -------------------------------------------------------

    private fun rulesNow(context: Context) {
        val token = activeToken(context) ?: return
        val reply = Api.call("GET", "device/rules/", token, etag = Store.rulesEtag(context))
        if (!seen(context, reply)) return
        answerLocate(context, reply)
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
        // The push token rides along: the server keeps the newest one.
        uz.famillyapp.PushInbox.saved(context).takeIf { it.isNotEmpty() }?.let { body.put("fcm_token", it) }
        val reply = Api.call("POST", "device/heartbeat/", token, body, timeoutMs = timeoutMs)
        if (!seen(context, reply)) return false
        if (event == null) worker.execute { answerLocate(context, reply) }
        val json = reply.json
        if (reply.ok && json != null) {
            Decider.parseTime(json.optString("server_time"))?.let { TrueTime.learn(it, SystemClock.elapsedRealtime()) }
        }
        return reply.ok
    }

    /**
     * The 10-minute alarm: "I am alive", a location if it is allowed, and what waits in the queues.
     * Runs on the alarm's own thread, not the worker, so a long call elsewhere cannot hold it up.
     */
    fun alarmNow(context: Context) {
        // Android gives an alarm about a minute; without an answer here the other calls would only wait too.
        val online = heartbeatNow(context, timeoutMs = 8_000)
        if (Store.status(context) != Store.ACTIVE) return
        val now = System.currentTimeMillis()
        if (Places.allowed(context) && now - Store.getLong(context, Store.LAST_PLACE_AT) >= Config.LOCATION_GAP_MS) {
            Store.setLong(context, Store.LAST_PLACE_AT, now)
            val location = Places.current(context, 6_000)
            if (location != null) place(context, location)
            Journal.add(context, "PLACE", if (location != null) "taken" else "none")
        }
        // Steps are read offline too: the counter keeps them until they can be sent.
        if (!online) {
            uz.famillyapp.health.Steps.read(context, 3_000L)
            return
        }
        sosNow(context)
        locationsNow(context)
        usageNow(context)
        if (now - Store.getLong(context, Store.ZONES_AT) >= ZONES_AGAIN_MS) zonesNow(context)
        uz.famillyapp.health.HealthSync.stepsNow(context, uz.famillyapp.health.HealthSync.CHILD)
        uz.famillyapp.health.HealthSync.flushNow(context, uz.famillyapp.health.HealthSync.CHILD)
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

    private fun flushNow(context: Context) {
        sosNow(context)
        alertsNow(context)
        submissionsNow(context)
        locationsNow(context)
        usageNow(context)
        dosesNow(context)
        roundsNow(context)
        reviewsNow(context)
        lessonsNow(context)
        diaryNotesNow(context)
        uz.famillyapp.health.HealthSync.flushNow(context, uz.famillyapp.health.HealthSync.CHILD)
    }

    private fun listsNow(context: Context) {
        val token = activeToken(context) ?: return
        val tasks = Api.call("GET", "device/tasks/", token)
        if (!seen(context, tasks)) return
        if (tasks.status == 200 && tasks.json != null) Store.setString(context, Store.TASKS, tasks.json.toString())
        val rewards = Api.call("GET", "device/rewards/", token)
        if (!seen(context, rewards)) return
        if (rewards.status == 200 && rewards.json != null) Store.setString(context, Store.REWARDS, rewards.json.toString())
    }

    private fun careNow(context: Context) {
        val token = activeToken(context) ?: return
        val reply = Api.call("GET", "device/care/", token)
        if (!seen(context, reply)) return
        if (reply.status == 200 && reply.json != null) {
            Store.setString(context, Store.CARE, reply.json.toString())
            CareReminders.check(context)
        }
    }

    private fun gamesNow(context: Context) {
        val token = activeToken(context) ?: return
        val reply = Api.call("GET", "device/games/", token)
        if (!seen(context, reply)) return
        if (reply.status == 200 && reply.json != null) Games.server(context, reply.json)
    }

    /** Finished game rounds. Sent, or refused for good (too old): either way done. */
    private fun roundsNow(context: Context) {
        val token = activeToken(context) ?: return
        for (item in Queues.items(context, Queues.GAMES)) {
            val body = JSONObject()
            for (key in listOf("id", "game", "level", "correct", "total", "seconds", "played_at")) body.put(key, item.opt(key))
            val reply = Api.call("POST", "device/games/rounds/", token, body)
            if (!seen(context, reply)) return
            if (!reply.ok && !refused(reply)) return
            if (!reply.ok) Journal.add(context, "ERROR", "game round refused ${reply.status} ${reply.code}")
            if (reply.ok && reply.json != null) Games.counted(context, item.optString("game"), reply.json)
            Queues.remove(context, Queues.GAMES, setOf(item.optString("id")))
        }
    }

    private fun wordsNow(context: Context) {
        val token = activeToken(context) ?: return
        val reply = Api.call("GET", "device/words/", token)
        if (!seen(context, reply)) return
        if (reply.status == 200 && reply.json != null) WordBook.server(context, reply.json)
    }

    /** Answers to word questions. Sent, or refused for good (too old, or the list was removed): either way done. */
    private fun reviewsNow(context: Context) {
        val token = activeToken(context) ?: return
        for (item in Queues.items(context, Queues.WORDS)) {
            val body = JSONObject()
            for (key in listOf("id", "word", "right", "way", "at")) body.put(key, item.opt(key))
            val reply = Api.call("POST", "device/words/reviews/", token, body)
            if (!seen(context, reply)) return
            if (!reply.ok && !refused(reply)) return
            if (!reply.ok) Journal.add(context, "ERROR", "word answer refused ${reply.status} ${reply.code}")
            if (reply.ok && reply.json != null) WordBook.counted(context, reply.json)
            Queues.remove(context, Queues.WORDS, setOf(item.optString("id")))
        }
    }

    private fun languagesNow(context: Context) {
        val token = activeToken(context) ?: return
        val reply = Api.call("GET", "device/languages/", token)
        if (!seen(context, reply)) return
        if (reply.status == 200 && reply.json != null) LangBook.server(context, reply.json)
    }

    /** Finished lessons. Sent, or refused for good (too old): either way done. */
    private fun lessonsNow(context: Context) {
        val token = activeToken(context) ?: return
        for (item in Queues.items(context, Queues.LANGUAGES)) {
            val body = JSONObject()
            for (key in listOf("id", "lang", "lesson", "correct", "total", "seconds", "done_at")) body.put(key, item.opt(key))
            val reply = Api.call("POST", "device/languages/results/", token, body)
            if (!seen(context, reply)) return
            if (!reply.ok && !refused(reply)) return
            if (!reply.ok) Journal.add(context, "ERROR", "lesson refused ${reply.status} ${reply.code}")
            if (reply.ok && reply.json != null) LangBook.counted(context, reply.json)
            Queues.remove(context, Queues.LANGUAGES, setOf(item.optString("id")))
        }
    }

    private fun diaryNow(context: Context) {
        val token = activeToken(context) ?: return
        val reply = Api.call("GET", "device/diary/", token)
        if (!seen(context, reply)) return
        if (reply.status == 200 && reply.json != null) DiaryBook.server(context, reply.json)
    }

    /** Homework and marks written down here, homework ticked off. Sent, or refused for good: either way done. */
    private fun diaryNotesNow(context: Context) {
        val token = activeToken(context) ?: return
        for (item in Queues.items(context, Queues.DIARY)) {
            val (path, keys) = when (item.optString("kind")) {
                DiaryBook.HOMEWORK -> "device/diary/homework/" to listOf("id", "subject", "due_date", "text")
                DiaryBook.DONE -> "device/diary/homework/done/" to listOf("homework", "done")
                else -> "device/diary/grades/" to listOf("id", "subject", "date", "value", "note")
            }
            val body = JSONObject()
            for (key in keys) body.put(key, item.opt(key))
            val reply = Api.call("POST", path, token, body)
            if (!seen(context, reply)) return
            if (!reply.ok && !refused(reply)) return
            if (!reply.ok) Journal.add(context, "ERROR", "diary note refused ${reply.status} ${reply.code}")
            if (reply.ok && reply.json != null) DiaryBook.sent(context, item, reply.json)
            Queues.remove(context, Queues.DIARY, setOf(item.optString("id")))
        }
    }

    /** "Ichdim" presses. Sent, or refused for good (the dose was removed, or it is too old): either way done. */
    private fun dosesNow(context: Context) {
        val token = activeToken(context) ?: return
        for (item in Queues.items(context, Queues.DOSES)) {
            val body = JSONObject()
                .put("medicine", item.optString("medicine"))
                .put("date", item.optString("date"))
                .put("time", item.optString("time"))
                .put("taken_at", item.optString("taken_at"))
            val reply = Api.call("POST", "device/doses/", token, body)
            if (!seen(context, reply)) return
            if (!reply.ok && !refused(reply)) return
            if (!reply.ok) Journal.add(context, "ERROR", "dose refused ${reply.status} ${reply.code}")
            Queues.remove(context, Queues.DOSES, setOf(item.optString("id")))
        }
    }

    /** Hand-ins: first the photo (POST device/photos/), then the task itself with the photo's key. */
    private fun submissionsNow(context: Context) {
        val token = activeToken(context) ?: return
        var sent = false
        for (item in Queues.items(context, Queues.SUBMISSIONS)) {
            val id = item.optString("id")
            val photo = item.optString("photo")
            var key = item.optString("key")
            if (photo.isNotEmpty() && key.isEmpty()) {
                val file = Photos.fileFor(context, photo)
                if (file == null || !file.exists()) {
                    drop(context, item, "photo file gone")
                    continue
                }
                val reply = Api.upload("device/photos/", token, "photo", "photo.jpg", "image/jpeg", file.readBytes())
                if (!seen(context, reply)) return
                when {
                    reply.status == 201 -> {
                        key = reply.json?.optString("photo_key").orEmpty()
                        Queues.put(context, Queues.SUBMISSIONS, item.put("key", key))
                    }
                    reply.status == 429 -> return // the day's photo cap: try again later
                    reply.status in 400..499 -> {
                        drop(context, item, "photo refused ${reply.status} ${reply.code}")
                        continue
                    }
                    else -> return
                }
            }
            val body = JSONObject().put("for_date", item.optString("date")).put("photo_key", key)
            val reply = Api.call("POST", "device/tasks/${item.optString("task")}/submit/", token, body)
            if (!seen(context, reply)) return
            when {
                reply.ok -> {
                    Queues.remove(context, Queues.SUBMISSIONS, setOf(id))
                    if (photo.isNotEmpty()) Photos.delete(context, photo)
                    Journal.add(context, "TASK", "handed in task=${item.optString("task")}")
                    sent = true
                }
                reply.status == 400 && reply.code == "invalid_photo" && item.optInt("tries") < 3 -> {
                    // The uploaded photo is gone on the server: upload it again next time.
                    Queues.put(context, Queues.SUBMISSIONS, item.put("key", "").put("tries", item.optInt("tries") + 1))
                }
                reply.status in 400..499 -> drop(context, item, "refused ${reply.status} ${reply.code}")
                else -> return
            }
        }
        if (sent) listsNow(context)
    }

    private fun drop(context: Context, item: JSONObject, why: String) {
        Queues.remove(context, Queues.SUBMISSIONS, setOf(item.optString("id")))
        val photo = item.optString("photo")
        if (photo.isNotEmpty()) Photos.delete(context, photo)
        Journal.add(context, "ERROR", "hand-in dropped task=${item.optString("task")}: $why")
    }

    private fun sosNow(context: Context) {
        val token = activeToken(context) ?: return
        for (item in Queues.items(context, Queues.SOS)) {
            val id = item.optString("id")
            if (System.currentTimeMillis() - item.optLong("at") > Config.SOS_KEEP_MS) {
                Queues.remove(context, Queues.SOS, setOf(id))
                Journal.add(context, "ERROR", "SOS not sent within an hour, dropped")
                continue
            }
            val body = JSONObject()
            for (field in listOf("latitude", "longitude", "accuracy_m", "battery_percent")) {
                if (item.has(field)) body.put(field, item.get(field))
            }
            val reply = Api.call("POST", "device/sos/", token, body, timeoutMs = 8_000)
            if (!seen(context, reply)) return
            if (reply.ok || reply.status in 400..499) {
                Queues.remove(context, Queues.SOS, setOf(id))
                Journal.add(context, "SOS", if (reply.ok) "sent" else "refused ${reply.status}")
            } else {
                return
            }
        }
    }

    private fun locationsNow(context: Context) {
        val token = activeToken(context) ?: return
        while (true) {
            val batch = Queues.items(context, Queues.LOCATIONS).take(100)
            if (batch.isEmpty()) return
            val points = JSONArray()
            for (item in batch) {
                val point = JSONObject()
                for (field in listOf("latitude", "longitude", "accuracy_m", "battery_percent", "recorded_at")) {
                    if (item.has(field)) point.put(field, item.get(field))
                }
                points.put(point)
            }
            val reply = Api.call("POST", "device/locations/", token, JSONObject().put("points", points))
            if (!seen(context, reply)) return
            if (reply.ok || reply.status in 400..499) {
                // Sent (the server skips points it already has), or a batch it will never take.
                Queues.remove(context, Queues.LOCATIONS, batch.map { it.optString("id") }.toSet())
                if (!reply.ok) Journal.add(context, "ERROR", "locations refused ${reply.status} ${reply.code}")
                // An adult still looking (a new ask): Live goes on.
                answerLocate(context, reply)
            } else {
                return
            }
        }
    }

    private fun usageNow(context: Context) {
        val token = activeToken(context) ?: return
        val waiting = Queues.parse(Store.getString(context, Store.USAGE_WAITING)) ?: return
        for (day in waiting.keys().asSequence().toList().sorted()) {
            val entry = waiting.optJSONObject(day) ?: continue
            val body = JSONObject()
                .put("date", day)
                .put("total_seconds", entry.optInt("total"))
                .put("apps", entry.optJSONObject("apps") ?: JSONObject())
            val reply = Api.call("PUT", "device/usage/", token, body)
            if (!seen(context, reply)) return
            if (!reply.ok && reply.status !in 400..499) return
            // Sent, or too old for the server: either way it is done. A newer copy of the same day may
            // have arrived meanwhile; only the copy that was sent is removed.
            val now = Queues.parse(Store.getString(context, Store.USAGE_WAITING)) ?: JSONObject()
            if (now.optJSONObject(day)?.toString() == entry.toString()) now.remove(day)
            Store.setString(context, Store.USAGE_WAITING, now.toString())
        }
    }

    // --- Helpers -----------------------------------------------------------------------------

    /**
     * Whether the server said no to this item itself: the API's own answer, in JSON with its reason
     * (too old, the word list was removed). An answer without one is not about the item: a server
     * that does not know the address yet (an older version answers 404 with a page), a proxy's
     * error page, "too many requests". Then the item stays in its queue and is sent again later;
     * until 0.12.1 it was thrown away, and a child's rounds, answers and lessons were lost.
     */
    private fun refused(reply: Reply): Boolean =
        reply.status in 400..499 && reply.status != 408 && reply.status != 429 && reply.json != null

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
        Queues.clearAll(context)
        Fences.clear(context)
        HeartbeatReceiver.cancel(context)
        CareReceiver.cancel(context)
        GuardService.stop(context)
    }

    fun battery(context: Context): Int? = try {
        val manager = context.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
        manager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY).takeIf { it in 0..100 }
    } catch (e: Exception) {
        null
    }

    private fun iso(time: Long): String {
        val format = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
        format.timeZone = TimeZone.getTimeZone("UTC")
        return format.format(Date(time))
    }
}
