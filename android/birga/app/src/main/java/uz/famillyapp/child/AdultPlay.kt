package uz.famillyapp.child

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

/**
 * A parent or grandparent playing the family game (Kunning oʻyini) in the parents' app. The same
 * game screens as the child's, but the round goes to families/<id>/games/rounds/ as the signed-in
 * adult and counts on the family board only: nothing in the child's points or levels changes.
 *
 * The server's answer for the family (GET families/<id>/games/) is kept here, with the adult's own
 * level in each game and the rounds still waiting to be sent.
 */
object AdultPlay {
    /** The extra of a game screen: the family the adult plays for. No extra = the child plays. */
    const val EXTRA = "adult_family"
    const val START_LEVEL = 8

    private fun prefs(context: Context) = context.getSharedPreferences("adult_games", Context.MODE_PRIVATE)

    private fun snapshot(context: Context): JSONObject =
        Queues.parse(prefs(context).getString("snapshot", null)) ?: JSONObject()

    /** GET families/<id>/games/. */
    fun save(context: Context, json: JSONObject) {
        prefs(context).edit().putString("snapshot", json.toString()).putString("local", "{}").apply()
    }

    fun level(context: Context, game: String): Int {
        val local = Queues.parse(prefs(context).getString("local", null)) ?: JSONObject()
        if (local.has(game)) return local.optInt(game).coerceIn(1, Brain.MAX_LEVEL)
        val levels = snapshot(context).optJSONArray("levels") ?: return START_LEVEL
        for (i in 0 until levels.length()) {
            val item = levels.optJSONObject(i) ?: continue
            if (item.optString("game") == game) return item.optInt("level", START_LEVEL)
        }
        return START_LEVEL
    }

    fun challenge(context: Context): Games.Challenge? {
        val item = snapshot(context).optJSONObject("challenge") ?: return null
        val game = item.optString("game")
        if (item.optString("date") != LocalDate.now().toString() || game !in Brain.ALL) return null
        return Games.Challenge(game, item.optInt("bonus"), item.optBoolean("done"))
    }

    /** A round is over: keep it to send, move the adult's level, return the board points it should earn. */
    fun finish(context: Context, family: String, game: String, level: Int, correct: Int, total: Int, seconds: Int): Int {
        val fast = seconds < Brain.shortest(game, total)
        val base = if (fast) 0 else Brain.points(level, correct, total)
        val challenge = challenge(context)
        val bonus = if (base > 0 && challenge != null && challenge.game == game && !challenge.done) challenge.bonus else 0
        val json = snapshot(context)
        if (bonus > 0) {
            json.optJSONObject("challenge")?.put("done", true)
            prefs(context).edit().putString("snapshot", json.toString()).apply()
        }
        if (!fast) {
            // An adult's level only goes up (as on the server): a lower level is for practice.
            val current = level(context, game)
            val local = Queues.parse(prefs(context).getString("local", null)) ?: JSONObject()
            local.put(game, maxOf(current, Brain.nextLevel(level, correct, total)))
            prefs(context).edit().putString("local", local.toString()).apply()
        }
        val item = JSONObject()
            .put("family", family)
            .put("id", UUID.randomUUID().toString())
            .put("game", game)
            .put("level", level)
            .put("correct", correct)
            .put("total", total)
            .put("seconds", seconds)
            .put("played_at", Instant.now().toString())
        synchronized(this) {
            val queue = waiting(context)
            queue.put(item)
            prefs(context).edit().putString("queue", queue.toString()).apply()
        }
        Thread { flush(context.applicationContext) }.start()
        return base + bonus
    }

    private fun waiting(context: Context): JSONArray =
        try {
            JSONArray(prefs(context).getString("queue", "[]") ?: "[]")
        } catch (e: org.json.JSONException) {
            JSONArray()
        }

    /** Send the rounds still waiting. Off the main thread. A refused round is dropped, a lost one kept. */
    fun flush(context: Context) {
        val queue = synchronized(this) { waiting(context) }
        val sent = HashSet<String>()
        for (i in 0 until queue.length()) {
            val item = queue.optJSONObject(i) ?: continue
            val family = item.optString("family")
            val body = JSONObject(item.toString()).apply { remove("family") }
            val reply = uz.famillyapp.parent.Api.call(context, "POST", "families/$family/games/rounds/", body)
            if (reply.ok || reply.status in 400..499) sent.add(item.optString("id")) else break
        }
        if (sent.isEmpty()) return
        synchronized(this) {
            val now = waiting(context)
            val keep = JSONArray()
            for (i in 0 until now.length()) {
                val item = now.optJSONObject(i) ?: continue
                if (item.optString("id") !in sent) keep.put(item)
            }
            prefs(context).edit().putString("queue", keep.toString()).apply()
        }
    }
}
