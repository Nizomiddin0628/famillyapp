package uz.famillyapp.child

import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneId

/**
 * The rules the server sent (GET device/rules/) and the one decision made from them: may this app
 * be on screen right now? No Android in this file, so the decision can be tested on any computer.
 */
data class Rules(
    val version: Int,
    /** The family's day this copy was made for; the bonus minutes belong to that day only. */
    val date: String,
    val zone: String,
    /** null = no daily limit. */
    val dailyLimitMinutes: Int?,
    val bonusMinutes: Int,
    /** "Lock now": no apps until this moment (milliseconds since 1970), or null. */
    val lockedUntil: Long?,
    val blocked: Set<String>,
    val alwaysAllowed: Set<String>,
    /** Minutes a day of an app with a limit of its own (Premium); the time also counts toward the daily limit. */
    val appLimits: Map<String, Int> = emptyMap(),
    /** The browsers are closed: the child opens only the allowed sites, inside Birga. */
    val webFilter: Boolean = false,
    /** The YouTube app is closed: the child watches only the allowed videos, inside Birga. */
    val youtubeFilter: Boolean = false,
    /** Study time: until this moment (milliseconds) only [studyApps] and Birga's lessons open; null = off. */
    val studyUntil: Long? = null,
    val studyApps: Set<String> = emptySet(),
)

/**
 * Why an app may not be on screen. APP_TIME_UP: the app's own daily limit is used up. WEB and
 * YOUTUBE: a browser or YouTube while the parent allows only Birga's own list. STUDY: study time.
 * LOCATION_OFF: the phone's location (GPS) was switched off, or Birga's permission for it taken
 * away; every app but the always-open ones (Birga, the phone, settings) waits until it is back.
 */
enum class Block { NONE, APP, LOCKED, TIME_UP, APP_TIME_UP, WEB, YOUTUBE, STUDY, LOCATION_OFF }

object Decider {
    private const val FALLBACK_ZONE = "Asia/Tashkent"

    /**
     * Birga's own safe browser and video player. The service sees them as this one name instead of
     * Birga (which is always open), so a lock, study time and the daily limit reach them too.
     */
    const val WEB_APP = "birga.web"

    /** Birga's brain games, counted the same way: a lock, study time and the daily limit close them. */
    const val GAMES_APP = "birga.games"

    /**
     * Learning words (Soʻz yodlash). A lock and the daily limit close it like the games, but it is
     * learning: it stays open in study time, and time spent there in study time is not added.
     */
    const val WORDS_APP = "birga.words"

    /** Language lessons (Tillar): learning too, the same as [WORDS_APP]. */
    const val LANGUAGES_APP = "birga.languages"

    /** YouTube itself and its look-alikes; closed when the parent allows only their own list. */
    val YOUTUBE_APPS = setOf(
        "com.google.android.youtube",
        "com.google.android.apps.youtube.kids",
        "app.revanced.android.youtube",
        "com.vanced.android.youtube",
        "org.schabi.newpipe",
    )

    fun studying(rules: Rules?, now: Long): Boolean = rules?.studyUntil != null && rules.studyUntil > now

    fun zoneOf(name: String): ZoneId = try {
        ZoneId.of(name)
    } catch (e: Exception) {
        ZoneId.of(FALLBACK_ZONE)
    }

    /** The calendar day where the family lives, as 2026-12-01. */
    fun today(zone: String, now: Long): String =
        Instant.ofEpochMilli(now).atZone(zoneOf(zone)).toLocalDate().toString()

    /** The first millisecond of that day. */
    fun dayStart(zone: String, now: Long): Long {
        val id = zoneOf(zone)
        return Instant.ofEpochMilli(now).atZone(id).toLocalDate().atStartOfDay(id).toInstant().toEpochMilli()
    }

    /** "2026-12-01T15:00:00Z" or with an offset and fractions; null when it cannot be read. */
    fun parseTime(text: String): Long? = try {
        OffsetDateTime.parse(text).toInstant().toEpochMilli()
    } catch (e: Exception) {
        null
    }

    /**
     * Seconds allowed today, or null without a limit. The copy may be from yesterday (no
     * internet since): then yesterday's bonus is not carried into today.
     */
    fun limitSeconds(rules: Rules, now: Long): Int? {
        val limit = rules.dailyLimitMinutes ?: return null
        val bonus = if (rules.date == today(rules.zone, now)) rules.bonusMinutes else 0
        return (limit + bonus) * 60
    }

    /** Whether time spent in this app counts against the daily limit. */
    fun counts(rules: Rules?, app: String, alwaysOpen: Set<String>): Boolean =
        app !in alwaysOpen && (rules == null || (app !in rules.alwaysAllowed && app !in rules.blocked))

    /** Whether the time on screen right now is added: study time in a study app or in Birga's lessons is not. */
    fun adds(rules: Rules?, app: String, alwaysOpen: Set<String>, now: Long): Boolean =
        counts(rules, app, alwaysOpen) && !(studying(rules, now) && (app == WEB_APP || app == WORDS_APP || app == LANGUAGES_APP || app in rules!!.studyApps))

    /**
     * [alwaysOpen] are the apps no rule may close (home screen, phone, settings, this app).
     * [browsers] are the web browsers on this phone. [usedInApp]: seconds in [app] today.
     *
     * Order: a blocked app is blocked; a lock closes everything else; study time leaves only the
     * study apps, Birga's lessons, learning words, language lessons and the always-allowed apps; YouTube and the browsers when the parent allows only their
     * own list; an always-allowed app is free of the limits; the app's own limit; the daily limit.
     */
    fun decide(
        rules: Rules?,
        app: String,
        alwaysOpen: Set<String>,
        now: Long,
        usedSeconds: Int,
        browsers: Set<String> = emptySet(),
        usedInApp: Int = 0,
        locationOk: Boolean = true,
    ): Block {
        if (app in alwaysOpen) return Block.NONE
        // The parents must always be able to see where the child is: no rules are needed for this one.
        if (!locationOk) return Block.LOCATION_OFF
        if (rules == null) return Block.NONE
        if (app in rules.blocked) return Block.APP
        if (rules.lockedUntil != null && rules.lockedUntil > now) return Block.LOCKED
        if (studying(rules, now)) {
            if (app == WEB_APP || app == WORDS_APP || app == LANGUAGES_APP || app in rules.studyApps) return Block.NONE
            // "Always allowed" keeps its word in study time too (a dictionary, the school's messenger).
            if (app !in rules.alwaysAllowed) return Block.STUDY
        }
        if (rules.youtubeFilter && app in YOUTUBE_APPS) return Block.YOUTUBE
        if (rules.webFilter && app in browsers) return Block.WEB
        if (app in rules.alwaysAllowed) return Block.NONE
        val own = rules.appLimits[app]
        if (own != null && usedInApp >= own * 60) return Block.APP_TIME_UP
        val limit = limitSeconds(rules, now)
        if (limit != null && usedSeconds >= limit) return Block.TIME_UP
        return Block.NONE
    }
}

/**
 * What of the phone's location the parents set up is gone now, as the codes the parents' alert
 * shows: "location" (the switch is off), "location_permission" (Birga may not read it at all),
 * "location_precise" (only an approximate place, after precise was given) and "location_always"
 * (only while Birga is on screen, after "all the time" was given). Nothing is asked of a phone
 * that was set up without location: [given] was never true there, so [hadAny] is false.
 */
object LocationGuard {
    fun lost(
        switchedOn: Boolean,
        given: Boolean,
        precise: Boolean,
        always: Boolean,
        hadAny: Boolean,
        hadPrecise: Boolean,
        hadAlways: Boolean,
    ): List<String> {
        if (!hadAny && !given) return emptyList()
        val lost = mutableListOf<String>()
        if (!switchedOn) lost += "location"
        if (!given) {
            lost += "location_permission"
        } else {
            if (hadPrecise && !precise) lost += "location_precise"
            if (hadAlways && !always) lost += "location_always"
        }
        return lost
    }
}

/** One line of Android's record of app use: an activity came to the screen, left it, the screen went off... */
class AppEvent(val type: Int, val app: String, val activity: String, val time: Long)

/** Time on screen per app, worked out from Android's record. */
object UsageMath {
    // UsageEvents.Event types, written out because some constants are newer than Android 8.
    const val RESUMED = 1 // ACTIVITY_RESUMED (MOVE_TO_FOREGROUND before Android 10)
    const val PAUSED = 2 // ACTIVITY_PAUSED (MOVE_TO_BACKGROUND before Android 10)
    const val SCREEN_OFF = 16 // SCREEN_NON_INTERACTIVE
    const val STOPPED = 23 // ACTIVITY_STOPPED
    const val SHUTDOWN = 26 // DEVICE_SHUTDOWN
    const val STARTUP = 27 // DEVICE_STARTUP

    /** One stretch in one app is never longer than this; a longer one means a missed "left the screen". */
    const val MAX_STRETCH_MS = 6 * 3_600_000L

    /**
     * Milliseconds per app. [events] in the order Android gives them (by time). [until]: the app
     * still on screen at the end is counted up to this moment; null = the screen is off now.
     */
    fun perApp(events: Iterable<AppEvent>, until: Long?): Map<String, Long> {
        val counted = HashMap<String, Long>()
        val onScreen = HashSet<String>() // "app/activity" of the activities on screen
        var current: String? = null
        var since = 0L

        fun close(at: Long) {
            val app = current ?: return
            counted[app] = (counted[app] ?: 0L) + (at - since).coerceIn(0L, MAX_STRETCH_MS)
            current = null
        }

        for (event in events) {
            val key = event.app + "/" + event.activity
            when (event.type) {
                RESUMED -> {
                    onScreen.add(key)
                    if (current != event.app) {
                        close(event.time)
                        current = event.app
                        since = event.time
                    }
                }
                PAUSED, STOPPED -> {
                    onScreen.remove(key)
                    // Still on screen while another activity of the same app is.
                    if (current == event.app && onScreen.none { it.startsWith(event.app + "/") }) close(event.time)
                }
                SCREEN_OFF, SHUTDOWN, STARTUP -> {
                    close(event.time)
                    onScreen.clear()
                }
            }
        }
        if (until != null) close(until)
        return counted
    }
}

/**
 * The time by the server's clock. A child who moves the phone's clock forward a day would get a
 * fresh daily limit; so after every answer from the server the difference is remembered, and the
 * rules are judged by the server's time. Until the first answer after a start it is the phone's own time.
 */
object TrueTime {
    @Volatile
    private var serverAt = 0L

    @Volatile
    private var uptimeAt = 0L

    /** [serverNow] from an answer just received, [uptime] = SystemClock.elapsedRealtime() at that moment. */
    fun learn(serverNow: Long, uptime: Long) {
        serverAt = serverNow
        uptimeAt = uptime
    }

    fun now(wallClock: Long, uptime: Long): Long =
        if (serverAt == 0L || uptime < uptimeAt) wallClock else serverAt + (uptime - uptimeAt)
}
