package uz.famillyapp.child

import android.content.Context
import android.os.SystemClock
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.util.UUID

/**
 * The phone's side of Tillar: what the server last sent (on or off, the languages the parents chose,
 * today's points, the lessons done) and the lessons finished here that wait to be sent.
 *
 * The lessons themselves are in [Course]. A finished lesson is kept in [Queues.LANGUAGES] and sent
 * when it can be, so lessons work without the internet; the server decides the points.
 */
object LangBook {

    data class Done(val tries: Int, val best: Int, val total: Int, val passed: Boolean)

    data class State(
        val enabled: Boolean,
        val dailyPoints: Int,
        val pointsToday: Int,
        val languages: List<String>,
        val lessons: Map<String, Done>,
    ) {
        val pointsLeft: Int get() = (dailyPoints - pointsToday).coerceAtLeast(0)
        val passed: Set<String> get() = lessons.filterValues { it.passed }.keys
    }

    const val FIRST_POINTS = 3
    const val AGAIN_POINTS = 1

    fun now(): Long = TrueTime.now(System.currentTimeMillis(), SystemClock.elapsedRealtime())

    private fun today(context: Context): String = Decider.today(Store.zone(context), now())

    fun state(context: Context): State {
        val json = Queues.parse(Store.getString(context, Store.LANGUAGES)) ?: JSONObject()
        val sameDay = json.optString("day") == today(context)
        val lessons = HashMap<String, Done>()
        val array = json.optJSONArray("lessons") ?: JSONArray()
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            lessons[item.optString("lesson")] = Done(item.optInt("tries"), item.optInt("best"), item.optInt("total"), item.optBoolean("passed"))
        }
        val chosen = json.optJSONArray("languages")
        val languages = if (chosen == null) {
            listOf(Course.EN)
        } else {
            (0 until chosen.length()).map { chosen.optString(it) }.filter { it in Course.LANGUAGES }.ifEmpty { listOf(Course.EN) }
        }
        return State(
            enabled = json.optBoolean("enabled", true),
            dailyPoints = json.optInt("daily_points", 10),
            pointsToday = if (sameDay) json.optInt("points_today") else 0,
            languages = languages,
            lessons = lessons,
        )
    }

    /** GET device/languages/. The lessons finished here and not yet sent are kept on top of it. */
    fun server(context: Context, json: JSONObject) {
        json.put("day", today(context))
        val waiting = Queues.items(context, Queues.LANGUAGES)
        Store.setString(context, Store.LANGUAGES, json.toString())
        for (item in waiting) remember(context, item.optString("lesson"), item.optInt("correct"), item.optInt("total"), item.optBoolean("passed"))
    }

    /** The server counted a lesson: today's points are the true ones now. */
    fun counted(context: Context, reply: JSONObject) {
        val json = Queues.parse(Store.getString(context, Store.LANGUAGES)) ?: JSONObject()
        json.put("points_today", reply.optInt("points_today"))
        json.put("day", today(context))
        Store.setString(context, Store.LANGUAGES, json.toString())
    }

    private fun remember(context: Context, lesson: String, correct: Int, total: Int, passed: Boolean) {
        val json = Queues.parse(Store.getString(context, Store.LANGUAGES)) ?: JSONObject()
        val array = json.optJSONArray("lessons") ?: JSONArray()
        var row: JSONObject? = null
        for (i in 0 until array.length()) if (array.optJSONObject(i)?.optString("lesson") == lesson) row = array.optJSONObject(i)
        if (row == null) {
            row = JSONObject().put("lesson", lesson).put("lang", lesson.substringBefore('-')).put("tries", 0).put("best", 0).put("passed", false)
            array.put(row)
        }
        row.put("tries", row.optInt("tries") + 1)
        row.put("best", maxOf(row.optInt("best"), correct))
        row.put("total", total)
        row.put("passed", row.optBoolean("passed") || passed)
        json.put("lessons", array)
        Store.setString(context, Store.LANGUAGES, json.toString())
    }

    /**
     * A lesson ended. It is kept to be sent; the phone's guess of its points comes back (the server
     * gives [FIRST_POINTS] for the first pass of a lesson, [AGAIN_POINTS] for passing it again, up to
     * the daily limit).
     */
    fun finish(context: Context, lesson: Lesson, correct: Int, total: Int, seconds: Int): Int {
        val before = state(context)
        val ok = Course.passed(correct, total)
        val fast = Course.tooFast(seconds, total)
        val item = JSONObject()
            .put("id", UUID.randomUUID().toString())
            .put("lang", lesson.lang)
            .put("lesson", lesson.key)
            .put("correct", correct)
            .put("total", total)
            .put("seconds", seconds.coerceIn(0, 7200))
            .put("done_at", Instant.ofEpochMilli(now()).toString())
            .put("passed", ok && !fast)
        Queues.add(context, Queues.LANGUAGES, item)
        remember(context, lesson.key, correct, total, ok && !fast)
        if (!ok || fast || !before.enabled) return 0
        val worth = minOf(if (lesson.key in before.passed) AGAIN_POINTS else FIRST_POINTS, before.pointsLeft)
        if (worth > 0) {
            val json = Queues.parse(Store.getString(context, Store.LANGUAGES)) ?: JSONObject()
            json.put("points_today", before.pointsToday + worth)
            json.put("day", today(context))
            Store.setString(context, Store.LANGUAGES, json.toString())
        }
        return worth
    }
}
