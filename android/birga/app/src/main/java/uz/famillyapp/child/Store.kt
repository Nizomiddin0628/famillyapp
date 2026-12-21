package uz.famillyapp.child

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * What the app remembers between starts, in its private folder (no backup, see the manifest):
 * the device token, who the phone belongs to, the last rules from the server and today's screen time.
 */
object Store {
    const val NONE = "none"
    const val PENDING = "pending"
    const val ACTIVE = "active"

    private const val FILE = "child"

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    // --- Pairing ---------------------------------------------------------------------------

    fun token(context: Context): String? = prefs(context).getString("token", null)

    fun status(context: Context): String = prefs(context).getString("status", NONE) ?: NONE

    fun childName(context: Context): String = prefs(context).getString("child_name", "") ?: ""

    fun zone(context: Context): String = prefs(context).getString("zone", "Asia/Tashkent") ?: "Asia/Tashkent"

    /** A code was accepted: the phone has a token and waits for a parent. */
    fun setPending(context: Context, token: String) {
        prefs(context).edit().putString("token", token).putString("status", PENDING).apply()
    }

    /**
     * When this phone became the child's phone (by the phone's own clock): screen time is counted
     * only from then, so the time used before it was connected (by a parent, a shop, the developer)
     * does not use up the child's first day.
     */
    fun countFrom(context: Context): Long = prefs(context).getLong(COUNT_FROM, 0L)

    /** Counting starts now: kept from the first approval until the phone is disconnected. */
    fun startCounting(context: Context) {
        prefs(context).edit().putLong(COUNT_FROM, System.currentTimeMillis()).putString("usage", "{}").apply()
    }

    private const val COUNT_FROM = "count_from"

    /** A parent approved the phone. */
    fun setActive(context: Context, childName: String, familyName: String, zone: String) {
        if (countFrom(context) == 0L) startCounting(context)
        prefs(context).edit()
            .putString("status", ACTIVE)
            .putString("child_name", childName)
            .putString("family_name", familyName)
            .putString("zone", zone.ifEmpty { "Asia/Tashkent" })
            .apply()
    }

    /** The phone is no longer connected: forget everything except the journal. */
    fun clearPairing(context: Context) {
        prefs(context).edit().clear().apply()
    }

    // --- Rules -----------------------------------------------------------------------------

    fun rulesEtag(context: Context): String? = prefs(context).getString("rules_etag", null)

    fun setRules(context: Context, json: String, etag: String?) {
        prefs(context).edit().putString("rules", json).putString("rules_etag", etag).apply()
    }

    fun rules(context: Context): Rules? {
        val text = prefs(context).getString("rules", null) ?: return null
        return try {
            val json = JSONObject(text)
            Rules(
                version = json.optInt("version"),
                date = json.optString("date"),
                zone = json.optString("timezone", "Asia/Tashkent"),
                dailyLimitMinutes = if (json.isNull("daily_limit_minutes")) null else json.getInt("daily_limit_minutes"),
                bonusMinutes = json.optInt("bonus_minutes_today"),
                lockedUntil = if (json.isNull("locked_until")) null else Decider.parseTime(json.getString("locked_until")),
                blocked = strings(json.optJSONArray("blocked_apps")),
                alwaysAllowed = strings(json.optJSONArray("always_allowed_apps")),
                appLimits = minutes(json.optJSONObject("app_limits")),
                webFilter = json.optBoolean("web_filter"),
                youtubeFilter = json.optBoolean("youtube_filter"),
                studyUntil = if (json.isNull("study_until")) null else Decider.parseTime(json.optString("study_until")),
                studyApps = strings(json.optJSONArray("study_apps")),
            )
        } catch (e: JSONException) {
            null
        }
    }

    private fun minutes(json: JSONObject?): Map<String, Int> {
        val result = HashMap<String, Int>()
        if (json != null) {
            for (key in json.keys()) result[key] = json.optInt(key)
        }
        return result
    }

    /** The sites and videos the parent allows, with the subject of study time, as the server sent them. */
    fun allowed(context: Context): Allowed {
        val text = prefs(context).getString("rules", null) ?: return Allowed()
        return try {
            val json = JSONObject(text)
            fun items(name: String): List<WebItem> {
                val array = json.optJSONArray(name) ?: return emptyList()
                return (0 until array.length()).mapNotNull { array.optJSONObject(it) }.map {
                    WebItem(it.optString("kind"), it.optString("ref"), it.optString("title"), it.optString("subject"))
                }
            }
            Allowed(
                sites = items("allowed_sites"),
                videos = items("allowed_videos"),
                webFilter = json.optBoolean("web_filter"),
                youtubeFilter = json.optBoolean("youtube_filter"),
                studySubject = json.optString("study_subject"),
                studyUntil = if (json.isNull("study_until")) null else Decider.parseTime(json.optString("study_until")),
            )
        } catch (e: JSONException) {
            Allowed()
        }
    }

    private fun strings(array: JSONArray?): Set<String> {
        val result = HashSet<String>()
        if (array != null) {
            for (i in 0 until array.length()) result.add(array.optString(i))
        }
        return result
    }

    // --- Today's screen time ----------------------------------------------------------------

    fun usageDay(context: Context): String = prefs(context).getString("usage_day", "") ?: ""

    /** Milliseconds on screen per app for [usageDay]. */
    fun usage(context: Context): Map<String, Long> {
        val text = prefs(context).getString("usage", null) ?: return emptyMap()
        return try {
            val json = JSONObject(text)
            val result = HashMap<String, Long>()
            for (key in json.keys()) result[key] = json.optLong(key)
            result
        } catch (e: JSONException) {
            emptyMap()
        }
    }

    fun setUsage(context: Context, day: String, millis: Map<String, Long>) {
        val json = JSONObject()
        for ((app, value) in millis) json.put(app, value)
        prefs(context).edit().putString("usage_day", day).putString("usage", json.toString()).apply()
    }

    // --- Small facts -------------------------------------------------------------------------

    fun getLong(context: Context, key: String): Long = prefs(context).getLong(key, 0L)

    fun setLong(context: Context, key: String, value: Long) {
        prefs(context).edit().putLong(key, value).apply()
    }

    fun getString(context: Context, key: String): String = prefs(context).getString(key, "") ?: ""

    fun setString(context: Context, key: String, value: String) {
        prefs(context).edit().putString(key, value).apply()
    }

    fun getFlag(context: Context, key: String): Boolean = prefs(context).getBoolean(key, false)

    fun setFlag(context: Context, key: String, value: Boolean) {
        prefs(context).edit().putBoolean(key, value).apply()
    }

    /** Alerts for the parents that could not be sent yet ("kind|detail"). */
    fun waitingAlerts(context: Context): Set<String> =
        prefs(context).getStringSet("alerts", null)?.toSet() ?: emptySet()

    fun setWaitingAlerts(context: Context, alerts: Set<String>) {
        prefs(context).edit().putStringSet("alerts", HashSet(alerts)).apply()
    }

    const val LAST_CONTACT = "last_contact"
    const val APPS_SENT_AT = "apps_sent_at"
    const val APPS_HASH = "apps_hash"
    const val WARNED_DAY = "warned_day"
    const val SETUP_SEEN = "setup_seen"
    const val PROTECTION_LOST = "protection_lost"
    /** Location the parents set up on this phone: once seen, taking it away closes the apps. */
    const val LOCATION_HAD = "location_had"
    const val LOCATION_HAD_PRECISE = "location_had_precise"
    const val LOCATION_HAD_ALWAYS = "location_had_always"
    /** What of the location was gone when the parents were last told ("" = nothing). */
    const val LOCATION_LOST = "location_lost"
    const val SETUP_VERSION = "setup_version"
    const val TASKS = "tasks"
    const val CARE = "care" // GET device/care/: medicines, taken doses, visits
    const val CARE_TAKEN = "care_taken" // doses marked here, "medicine|date|time" a line, until the server has them
    const val CARE_SHOWN = "care_shown" // reminders already shown, an id a line
    const val REWARDS = "rewards"
    const val GAMES = "games" // GET device/games/: on or off, today's points from games, the levels
    const val GAME_LEVELS = "game_levels" // this phone's own level in each game, JSON {"count": 4}
    const val WORDS = "words" // GET device/words/: on or off, today's points and today's words
    const val WORDS_DONE = "words_done" // words answered here today, until the server has the answers: {"day": "...", "ids": [...]}
    const val LANGUAGES = "languages" // GET device/languages/: on or off, the languages, today's points, the lessons done
    const val DIARY = "diary" // GET device/diary/: subjects, the week, homework and marks
    const val USAGE_WAITING = "usage_waiting"
    const val LAST_PLACE_AT = "last_place_at"
    const val ZONES = "zones" // GET device/zones/: the family's places, watched by Android (Fences)
    const val ZONES_AT = "zones_at" // when they were last handed to Android
    const val LAST_PLACE_TIME = "last_place_time"
    const val LAST_LOCATE = "last_locate" // the parent's last "Hozir yangilash" this phone answered
    const val CAPTURE = "capture" // the task a photo is being taken for, while the camera is open
}

/**
 * A plain text journal in the app's own folder, one line per event:
 *   2026-12-01 14:05:00|TYPE|details
 * Types: START, ALIVE, STOP, TASK_REMOVED, BOOT, BLOCK, RULES, PAIR, UNPAIRED, PERMISSION, TASK, SOS,
 * PLACE, ERROR.
 * The 24-hour test on real phones is judged by it ("Jurnalni yuborish" on the home screen).
 */
object Journal {
    private const val FILE = "journal.txt"
    private const val MAX_BYTES = 512 * 1024
    private const val KEEP_LINES = 3000
    const val TIME_PATTERN = "yyyy-MM-dd HH:mm:ss"
    private val format = SimpleDateFormat(TIME_PATTERN, Locale.US)

    @Synchronized
    fun add(context: Context, type: String, details: String = "") {
        try {
            val file = File(context.filesDir, FILE)
            if (file.length() > MAX_BYTES) {
                val keep = file.readLines().takeLast(KEEP_LINES)
                file.writeText(keep.joinToString(separator = "\n", postfix = "\n"))
            }
            file.appendText("${format.format(Date())}|$type|$details\n")
        } catch (e: Exception) {
            // A full disk must never stop the blocking itself.
        }
    }

    @Synchronized
    fun lines(context: Context): List<String> = try {
        val file = File(context.filesDir, FILE)
        if (file.exists()) file.readLines() else emptyList()
    } catch (e: Exception) {
        emptyList()
    }
}
