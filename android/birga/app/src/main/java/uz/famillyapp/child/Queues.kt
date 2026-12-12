package uz.famillyapp.child

import android.content.Context
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.File

/**
 * What the phone still has to send, kept in files so nothing is lost when there is no internet,
 * the app is closed or the phone restarts: task hand-ins, locations, SOS presses, doses taken and screen time.
 * Each queue is a JSON array in the app's private folder.
 */
object Queues {
    const val SUBMISSIONS = "queue-submissions.json"
    const val LOCATIONS = "queue-locations.json"
    const val SOS = "queue-sos.json"
    const val DOSES = "queue-doses.json" // "Ichdim" presses (CareReminders)
    const val GAMES = "queue-games.json" // finished brain game rounds (GameActivity)
    const val WORDS = "queue-words.json" // answers to word questions (WordActivity)
    const val LANGUAGES = "queue-languages.json" // finished language lessons (LessonActivity)
    const val DIARY = "queue-diary.json" // homework and marks written down, homework ticked off (Kundalik)

    /** At most this many locations wait (about a week of points every 10 minutes); the oldest go first. */
    private const val MAX_LOCATIONS = 1000

    /**
     * At most this many rounds, answers, lessons, diary notes or doses wait: they stay while the
     * server cannot take them (Sync.refused), and a queue must not grow without an end.
     */
    private const val MAX_RESULTS = 500
    private val RESULTS = setOf(DOSES, GAMES, WORDS, LANGUAGES, DIARY)

    private val lock = Any()

    private fun file(context: Context, name: String) = File(context.applicationContext.filesDir, name)

    fun items(context: Context, name: String): List<JSONObject> = synchronized(lock) {
        val file = file(context, name)
        if (!file.exists()) return emptyList()
        return try {
            val array = JSONArray(file.readText())
            (0 until array.length()).mapNotNull { array.optJSONObject(it) }
        } catch (e: Exception) {
            emptyList()
        }
    }

    private fun write(context: Context, name: String, items: List<JSONObject>) {
        val array = JSONArray()
        for (item in items) array.put(item)
        val file = file(context, name)
        val temp = File(file.path + ".tmp")
        try {
            temp.writeText(array.toString())
            if (!temp.renameTo(file)) {
                file.delete()
                temp.renameTo(file)
            }
        } catch (e: Exception) {
            // A full disk: the item stays where it was and is tried again later.
        }
    }

    fun add(context: Context, name: String, item: JSONObject) = synchronized(lock) {
        var list = items(context, name) + item
        if (name == LOCATIONS && list.size > MAX_LOCATIONS) list = list.takeLast(MAX_LOCATIONS)
        if (name in RESULTS && list.size > MAX_RESULTS) list = list.takeLast(MAX_RESULTS)
        write(context, name, list)
    }

    /** Replace the item whose "id" matches (or add it). */
    fun put(context: Context, name: String, item: JSONObject) = synchronized(lock) {
        val id = item.optString("id")
        val list = items(context, name).filter { it.optString("id") != id } + item
        write(context, name, list)
    }

    fun remove(context: Context, name: String, ids: Set<String>) = synchronized(lock) {
        if (ids.isEmpty()) return@synchronized
        write(context, name, items(context, name).filter { it.optString("id") !in ids })
    }

    fun size(context: Context, name: String): Int = items(context, name).size

    fun clearAll(context: Context) = synchronized(lock) {
        for (name in listOf(SUBMISSIONS, LOCATIONS, SOS, DOSES, GAMES, WORDS, LANGUAGES, DIARY, uz.famillyapp.health.HealthSync.CHILD_QUEUE)) file(context, name).delete()
        Photos.deleteAll(context)
    }

    fun parse(text: String?): JSONObject? = try {
        if (text.isNullOrEmpty()) null else JSONObject(text)
    } catch (e: JSONException) {
        null
    }
}

/** One task of today's list as the server sent it (GET device/tasks/), with this phone's own state. */
data class TaskItem(
    val id: String,
    val title: String,
    val category: String,
    val points: Int,
    val bonusMinutes: Int,
    val requiresPhoto: Boolean,
    /** null = not handed in; "pending", "approved" or "rejected". */
    val status: String?,
    val note: String,
    val pointsAwarded: Int,
    /** An exercise the phone counts (health.Exercises code), "" for an ordinary task. */
    val exercise: String = "",
    /** Times, or seconds for the plank. */
    val exerciseTarget: Int = 0,
)

/** One reward of the child (GET device/rewards/). */
data class RewardItem(
    val title: String,
    val cost: Int,
    /** "active", "reached" or "given". */
    val status: String,
    val needed: Int,
)

object Lists {
    fun tasks(json: JSONObject?): List<TaskItem> {
        val array = json?.optJSONArray("tasks") ?: return emptyList()
        return (0 until array.length()).mapNotNull { i ->
            val task = array.optJSONObject(i) ?: return@mapNotNull null
            val submission = task.optJSONObject("submission")
            TaskItem(
                id = task.optString("id"),
                title = task.optString("title"),
                category = task.optString("category"),
                points = task.optInt("points"),
                bonusMinutes = task.optInt("bonus_minutes"),
                requiresPhoto = task.optBoolean("requires_photo"),
                status = submission?.optString("status")?.takeIf { it.isNotEmpty() },
                note = submission?.optString("review_note").orEmpty(),
                pointsAwarded = submission?.optInt("points_awarded") ?: 0,
                exercise = task.optString("exercise"),
                exerciseTarget = task.optInt("exercise_target"),
            )
        }
    }

    fun rewards(json: JSONObject?): List<RewardItem> {
        val array = json?.optJSONArray("rewards") ?: return emptyList()
        return (0 until array.length()).mapNotNull { i ->
            val reward = array.optJSONObject(i) ?: return@mapNotNull null
            RewardItem(
                title = reward.optString("title"),
                cost = reward.optInt("cost_points"),
                status = reward.optString("status"),
                needed = reward.optInt("points_needed"),
            )
        }
    }
}
