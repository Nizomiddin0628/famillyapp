package uz.famillyapp.child

import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context

/**
 * Today's time on screen, per app, in milliseconds.
 *
 * The service adds to it while it watches the screen. Every few minutes, and whenever the service
 * starts, the day is counted again from Android's own record of app use, so time spent while the
 * service was not running (killed by the phone, switched off) is not lost. Use it from one thread.
 */
class UsageCounter(private val context: Context) {

    private val usage = context.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
    private val millis = HashMap<String, Long>()

    var day: String = ""
        private set

    /** Start the day: yesterday's numbers are dropped, today's saved numbers are taken back. */
    fun open(today: String) {
        millis.clear()
        day = today
        if (Store.usageDay(context) == today) millis.putAll(Store.usage(context))
    }

    fun add(app: String, ms: Long) {
        if (ms > 0) millis[app] = (millis[app] ?: 0L) + ms
    }

    fun save() {
        if (day.isNotEmpty()) Store.setUsage(context, day, millis)
    }

    /** Seconds per app for the parents, without the apps in [skip] (home screens, this app, system screens). */
    fun perAppSeconds(skip: Set<String>): Map<String, Int> = toSeconds(millis, skip)

    /** Seconds in one app today. */
    fun secondsOf(app: String): Int = ((millis[app] ?: 0L) / 1000).toInt()

    companion object {
        /** Birga's safe browser and video player count as their own app, [Decider.WEB_APP]. */
        private val WEB_SCREENS = setOf(
            "uz.famillyapp.child.WebActivity",
            "uz.famillyapp.child.PageActivity",
            "uz.famillyapp.child.PlayerActivity",
            "uz.famillyapp.child.VideosActivity",
        )

        /** The brain games count as [Decider.GAMES_APP]. */
        private val GAME_SCREENS = setOf(
            "uz.famillyapp.child.GamesActivity",
            "uz.famillyapp.child.GameActivity",
            "uz.famillyapp.child.MoveGameActivity",
            "uz.famillyapp.child.VoiceGameActivity",
            "uz.famillyapp.child.PuzzleActivity",
            "uz.famillyapp.child.RunnerActivity",
            "uz.famillyapp.child.ArcadeActivity",
            "uz.famillyapp.child.BubbleGameActivity",
        )

        /** Learning words counts as [Decider.WORDS_APP]. */
        private val WORD_SCREENS = setOf(
            "uz.famillyapp.child.WordsActivity",
            "uz.famillyapp.child.WordActivity",
        )

        /** Language lessons count as [Decider.LANGUAGES_APP]. */
        private val LANGUAGE_SCREENS = setOf(
            "uz.famillyapp.child.LanguagesActivity",
            "uz.famillyapp.child.LessonActivity",
        )

        fun appOf(app: String, screen: String?, own: String): String = when {
            app != own -> app
            screen in WEB_SCREENS -> Decider.WEB_APP
            screen in GAME_SCREENS -> Decider.GAMES_APP
            screen in WORD_SCREENS -> Decider.WORDS_APP
            screen in LANGUAGE_SCREENS -> Decider.LANGUAGES_APP
            else -> app
        }

        fun toSeconds(millis: Map<String, Long>, skip: Set<String>): Map<String, Int> {
            val result = HashMap<String, Int>()
            for ((app, value) in millis) {
                val seconds = (value / 1000).toInt()
                if (app !in skip && seconds > 0) result[app] = seconds
            }
            return result
        }
    }

    /** Seconds in the apps that count against the limit. */
    fun seconds(counts: (String) -> Boolean): Int {
        var total = 0L
        for ((app, value) in millis) {
            if (counts(app)) total += value
        }
        return (total / 1000).toInt()
    }

    /**
     * Count the day again from Android's record, from [dayStartWall] to [nowWall] (both by the
     * phone's own clock, which is what the record uses). An app keeps the larger of the two numbers:
     * a child cannot lower the count by clearing anything, and a record that came back empty
     * (usage access was just turned off) does not wipe what was already counted.
     */
    fun rebuild(dayStartWall: Long, nowWall: Long, screenOn: Boolean) {
        if (nowWall <= dayStartWall || !Permissions.hasUsageAccess(context)) return
        val record = ArrayList<AppEvent>()
        try {
            val events = usage.queryEvents(dayStartWall, nowWall)
            val event = UsageEvents.Event()
            while (events.hasNextEvent()) {
                events.getNextEvent(event)
                val app = appOf(event.packageName ?: continue, event.className, context.packageName)
                record.add(AppEvent(event.eventType, app, event.className ?: "", event.timeStamp))
            }
        } catch (e: Exception) {
            return
        }
        for ((app, value) in UsageMath.perApp(record, if (screenOn) nowWall else null)) {
            if (value > (millis[app] ?: 0L)) millis[app] = value
        }
    }
}
