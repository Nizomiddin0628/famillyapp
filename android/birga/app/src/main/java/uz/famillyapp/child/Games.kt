package uz.famillyapp.child

import android.content.Context
import android.os.SystemClock
import org.json.JSONArray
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
        /** Kunning oʻyini, when the server named one for today. */
        val challenge: Challenge?,
        /** Oila reytingi: the family's children, best first. */
        val family: List<Place>,
        /** Games the parents closed for this child. */
        val hidden: Set<String> = emptySet(),
    ) {
        fun level(game: String): Int = levels[game] ?: Brain.startLevel(age)
        val pointsLeft: Int get() = (dailyPoints - pointsToday).coerceAtLeast(0)
        /** The games this child sees: all but the ones the parents closed. */
        fun shown(games: List<String>): List<String> = games.filter { it !in hidden }
        fun opens(game: String): Boolean = Brain.opens(game, age, levels, rounds)
    }

    /** Today's family game: the same game for every child of the family. */
    data class Challenge(val game: String, val bonus: Int, val done: Boolean)

    /** One child in the family board. */
    data class Place(
        val name: String,
        val adult: Boolean,
        val me: Boolean,
        val rank: Int,
        val weekPoints: Int,
        val weekRounds: Int,
        val streak: Int,
        val challengePercent: Int?,
    )

    fun places(array: JSONArray?): List<Place> {
        if (array == null) return emptyList()
        return (0 until array.length()).mapNotNull { i ->
            val item = array.optJSONObject(i) ?: return@mapNotNull null
            Place(
                name = item.optString("name"),
                adult = item.optBoolean("adult"),
                me = item.optBoolean("me"),
                rank = item.optInt("rank", i + 1),
                weekPoints = item.optInt("week_points"),
                weekRounds = item.optInt("week_rounds"),
                streak = item.optInt("streak"),
                challengePercent = if (item.isNull("challenge_percent") || !item.has("challenge_percent")) null else item.optInt("challenge_percent"),
            )
        }
    }

    private fun challenge(json: JSONObject, today: String): Challenge? {
        val item = json.optJSONObject("challenge") ?: return null
        val game = item.optString("game")
        if (item.optString("date") != today || game !in Brain.ALL) return null
        return Challenge(game, item.optInt("bonus"), item.optBoolean("done"))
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
        for (game in Brain.ALL) {
            if (local.has(game)) levels[game] = local.optInt(game).coerceIn(1, Brain.MAX_LEVEL)
        }
        val day = today(context)
        val sameDay = json.optString("day") == day
        return State(
            enabled = json.optBoolean("enabled", true),
            dailyPoints = json.optInt("daily_points", 20),
            pointsToday = if (sameDay) json.optInt("points_today") else 0,
            age = if (json.isNull("age") || !json.has("age")) null else json.optInt("age"),
            levels = levels,
            rounds = rounds,
            challenge = challenge(json, day),
            family = if (sameDay) places(json.optJSONArray("family")) else emptyList(),
            hidden = json.optJSONArray("hidden")?.let { list -> (0 until list.length()).map { list.optString(it) }.toSet() }.orEmpty(),
        )
    }

    /** GET device/games/. A game with rounds still waiting keeps this phone's own level. */
    fun server(context: Context, json: JSONObject) {
        val before = Queues.parse(Store.getString(context, Store.GAMES))?.optJSONObject("challenge")
        val now = json.optJSONObject("challenge")
        // A bonus round still waiting to be sent: the server does not know of it yet.
        if (before != null && now != null && before.optBoolean("done") &&
            before.optString("date") == now.optString("date") && before.optString("game") == now.optString("game")
        ) now.put("done", true)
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
        if (reply.optInt("bonus") > 0) json.optJSONObject("challenge")?.put("done", true)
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
        val base = if (fast || !state.enabled) 0 else Brain.points(level, correct, total)
        val challenge = state.challenge
        val bonus = if (base > 0 && challenge != null && challenge.game == game && !challenge.done) challenge.bonus else 0
        val worth = minOf(base + bonus, state.pointsLeft)
        val item = JSONObject()
            .put("id", UUID.randomUUID().toString())
            .put("game", game)
            .put("level", level)
            .put("correct", correct)
            .put("total", total)
            .put("seconds", seconds)
            .put("played_at", Instant.ofEpochMilli(now()).toString())
        Queues.add(context, Queues.GAMES, item)
        // A lower level picked for practice leaves the level where it is (as on the server).
        if (!fast && level >= state.level(game)) {
            val local = Queues.parse(Store.getString(context, Store.GAME_LEVELS)) ?: JSONObject()
            local.put(game, Brain.nextLevel(level, correct, total))
            Store.setString(context, Store.GAME_LEVELS, local.toString())
        }
        val json = Queues.parse(Store.getString(context, Store.GAMES)) ?: JSONObject()
        json.put("points_today", state.pointsToday + worth)
        if (bonus > 0) json.optJSONObject("challenge")?.put("done", true)
        json.put("day", today(context))
        Store.setString(context, Store.GAMES, json.toString())
        Sync.games(context)
        return worth
    }
}
