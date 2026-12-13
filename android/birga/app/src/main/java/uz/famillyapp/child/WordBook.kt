package uz.famillyapp.child

import android.content.Context
import android.os.SystemClock
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.util.UUID

/**
 * The phone's side of Soʻz yodlash: what the server last sent (on or off, today's points, today's
 * words), the words answered here today and the answers waiting to be sent.
 *
 * It works without the internet: an answer is kept in [Queues.WORDS] and sent when it can be. The
 * server decides what an answer is worth; the points here are the phone's guess until then.
 */
object WordBook {

    data class State(
        val enabled: Boolean,
        val dailyPoints: Int,
        val pointsToday: Int,
        val newPerDay: Int,
        val learned: Int,
        val learning: Int,
        val words: List<WordItem>,
        val extra: List<WordItem>,
    ) {
        val pointsLeft: Int get() = (dailyPoints - pointsToday).coerceAtLeast(0)
        val newToday: Int get() = words.count { it.isNew }
    }

    fun now(): Long = TrueTime.now(System.currentTimeMillis(), SystemClock.elapsedRealtime())

    private fun today(context: Context): String = Decider.today(Store.zone(context), now())

    private fun item(json: JSONObject): WordItem {
        val meanings = HashMap<String, String>()
        val map = json.optJSONObject("meanings")
        if (map != null) for (key in map.keys()) meanings[key] = map.optString(key)
        return WordItem(
            id = json.optString("id"),
            text = json.optString("text"),
            meaning = json.optString("meaning"),
            meanings = meanings,
            lang = json.optString("lang"),
            list = json.optString("list"),
            box = json.optInt("box"),
            isNew = json.optBoolean("new", json.optInt("box") == 0),
        )
    }

    private fun items(array: JSONArray?): List<WordItem> =
        if (array == null) emptyList() else (0 until array.length()).mapNotNull { array.optJSONObject(it)?.let(::item) }

    /** The ids answered here today. */
    private fun done(context: Context): Set<String> {
        val json = Queues.parse(Store.getString(context, Store.WORDS_DONE)) ?: return emptySet()
        if (json.optString("day") != today(context)) return emptySet()
        val ids = json.optJSONArray("ids") ?: return emptySet()
        return (0 until ids.length()).map { ids.optString(it) }.toSet()
    }

    fun state(context: Context): State {
        val json = Queues.parse(Store.getString(context, Store.WORDS)) ?: JSONObject()
        val sameDay = json.optString("day") == today(context)
        val answered = done(context)
        return State(
            enabled = json.optBoolean("enabled", true),
            dailyPoints = json.optInt("daily_points", 10),
            pointsToday = if (sameDay) json.optInt("points_today") else 0,
            newPerDay = json.optInt("new_per_day", 5),
            learned = json.optInt("learned"),
            learning = json.optInt("learning"),
            words = items(json.optJSONArray("words")).filter { it.id !in answered },
            extra = items(json.optJSONArray("extra")),
        )
    }

    /** GET device/words/. */
    fun server(context: Context, json: JSONObject) {
        json.put("day", today(context))
        Store.setString(context, Store.WORDS, json.toString())
    }

    /** The server counted an answer: today's points are the true ones now. */
    fun counted(context: Context, reply: JSONObject) {
        val json = Queues.parse(Store.getString(context, Store.WORDS)) ?: JSONObject()
        json.put("points_today", reply.optInt("points_today"))
        json.put("day", today(context))
        Store.setString(context, Store.WORDS, json.toString())
    }

    /**
     * The child answered [word]. Only its first answer today counts (the server says the same), so a
     * word asked again at the end of a session changes nothing. Returns the points the phone expects.
     */
    fun answer(context: Context, word: WordItem, right: Boolean, way: Way, first: Boolean): Int {
        val item = JSONObject()
            .put("id", UUID.randomUUID().toString())
            .put("word", word.id)
            .put("right", right)
            .put("way", way.code)
            .put("at", Instant.ofEpochMilli(now()).toString())
        Queues.add(context, Queues.WORDS, item)
        if (!first) return 0
        val state = state(context)
        val worth = if (right && state.enabled && state.pointsLeft > 0) 1 else 0
        val answered = done(context) + word.id
        Store.setString(context, Store.WORDS_DONE, JSONObject().put("day", today(context)).put("ids", JSONArray(answered.toList())).toString())
        if (worth > 0) {
            val json = Queues.parse(Store.getString(context, Store.WORDS)) ?: JSONObject()
            json.put("points_today", state.pointsToday + worth)
            json.put("day", today(context))
            Store.setString(context, Store.WORDS, json.toString())
        }
        return worth
    }
}
