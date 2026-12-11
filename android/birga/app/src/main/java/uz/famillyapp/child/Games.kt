package uz.famillyapp.child

import android.content.Context
import android.os.SystemClock
import org.json.JSONObject
import java.time.Instant
import java.util.UUID

/**
 * The phone's side of the brain games: what the server last said (on or off, today's points, the
 * levels), this phone's own level in each game, and the finished rounds waiting to be sent.
 *
 * The games work without the internet. A round is kept in [Queues.GAMES] and sent when it can be;
 * the server then decides the points (Brain.points is only the phone's guess, shown at the end).
 */
object Games {

    data class State(
        val enabled: Boolean,
        val dailyPoints: Int,
        val pointsToday: Int,
        val age: Int?,
        val levels: Map<String, Int>,
        val rounds: Map<String, Int>,
    ) {
        fun level(game: String): Int = levels[game] ?: Brain.startLevel(age)
        val pointsLeft: Int get() = (dailyPoints - pointsToday).coerceAtLeast(0)
    }

    fun now(): Long = TrueTime.now(System.currentTimeMillis(), SystemClock.elapsedRealtime())

    private fun today(context: Context): String = Decider.today(Store.zone(context), now())

    fun state(context: Context): State {
        val json = Queues.parse(Store.getString(context, Store.GAMES)) ?: JSONObject()
        val local = Queues.parse(Store.getString(context, Store.GAME_LEVELS)) ?: JSONObject()
        val levels = HashMap<String, Int>()
        val rounds = HashMap<String, Int>()
        val progress = json.optJSONArray("progress")
        if (progress != null) {
            for (i in 0 until progress.length()) {
                val item = progress.optJSONObject(i) ?: continue
                levels[item.optString("game")] = item.optInt("level", 1)
                rounds[item.optString("game")] = item.optInt("rounds")
            }
        }
        for (game in Brain.GAMES) {
            if (local.has(game)) levels[game] = local.optInt(game).coerceIn(1, Brain.MAX_LEVEL)
        }
        val sameDay = json.optString("day") == today(context)
        return State(
            enabled = json.optBoolean("enabled", true),
            dailyPoints = json.optInt("daily_points", 20),
            pointsToday = if (sameDay) json.optInt("points_today") else 0,
            age = if (json.isNull("age") || !json.has("age")) null else json.optInt("age"),
            levels = levels,
            rounds = rounds,
        )
    }

    /** GET device/games/. A game with rounds still waiting keeps this phone's own level. */
    fun server(context: Context, json: JSONObject) {
        json.put("day", today(context))
        Store.setString(context, Store.GAMES, json.toString())
        val waiting = Queues.items(context, Queues.GAMES).map { it.optString("game") }.toSet()
        val local = Queues.parse(Store.getString(context, Store.GAME_LEVELS)) ?: JSONObject()
        val progress = json.optJSONArray("progress") ?: return
        for (i in 0 until progress.length()) {
            val item = progress.optJSONObject(i) ?: continue
            val game = item.optString("game")
            if (game !in waiting && item.optInt("rounds") > 0) local.put(game, item.optInt("level"))
        }
        Store.setString(context, Store.GAME_LEVELS, local.toString())
    }

    /** The server counted a round: its level and today's points are the true ones now. */
    fun counted(context: Context, game: String, reply: JSONObject) {
        val json = Queues.parse(Store.getString(context, Store.GAMES)) ?: JSONObject()
        json.put("points_today", reply.optInt("points_today"))
        json.put("day", today(context))
        Store.setString(context, Store.GAMES, json.toString())
        val waiting = Queues.items(context, Queues.GAMES).count { it.optString("game") == game }
        // The round just sent is still in the queue until Sync removes it.
        if (waiting <= 1) {
            val local = Queues.parse(Store.getString(context, Store.GAME_LEVELS)) ?: JSONObject()
            local.put(game, reply.optInt("level", 1))
            Store.setString(context, Store.GAME_LEVELS, local.toString())
        }
    }

    /**
     * A round is over: keep it to send, move this phone's level, and return the points the phone
     * expects (the server decides).
     */
    fun finish(context: Context, game: String, level: Int, correct: Int, total: Int, seconds: Int): Int {
        val state = state(context)
        val fast = seconds < Brain.shortest(game, total)
        val worth = if (fast || !state.enabled) 0 else minOf(Brain.points(level, correct, total), state.pointsLeft)
        val item = JSONObject()
            .put("id", UUID.randomUUID().toString())
            .put("game", game)
            .put("level", level)
            .put("correct", correct)
            .put("total", total)
            .put("seconds", seconds)
            .put("played_at", Instant.ofEpochMilli(now()).toString())
        Queues.add(context, Queues.GAMES, item)
        if (!fast) {
            val local = Queues.parse(Store.getString(context, Store.GAME_LEVELS)) ?: JSONObject()
            local.put(game, Brain.nextLevel(level, correct, total))
            Store.setString(context, Store.GAME_LEVELS, local.toString())
        }
        val json = Queues.parse(Store.getString(context, Store.GAMES)) ?: JSONObject()
        json.put("points_today", state.pointsToday + worth)
        json.put("day", today(context))
        Store.setString(context, Store.GAMES, json.toString())
        Sync.games(context)
        return worth
    }
}
