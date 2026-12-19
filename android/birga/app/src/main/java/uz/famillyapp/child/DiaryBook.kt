package uz.famillyapp.child

import android.content.Context
import android.os.SystemClock
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * The phone's side of Kundalik: the diary the server last sent, with what was written down or ticked
 * off here on top of it until it is sent. Notes wait in [Queues.DIARY], so the diary works without
 * the internet. The rules are in [Diary].
 */
object DiaryBook {

    const val HOMEWORK = "homework"
    const val DONE = "done"
    const val GRADE = "grade"

    data class State(
        val loaded: Boolean,
        val today: String,
        val subjects: List<DiarySubject>,
        val timetable: List<DiaryLesson>,
        val homework: List<DiaryHomework>,
        val grades: List<DiaryGrade>,
    ) {
        fun name(subject: String): String = subjects.firstOrNull { it.id == subject }?.name.orEmpty()
    }

    fun today(context: Context): String =
        Decider.today(Store.zone(context), TrueTime.now(System.currentTimeMillis(), SystemClock.elapsedRealtime()))

    private fun stored(context: Context): JSONObject? = Queues.parse(Store.getString(context, Store.DIARY))

    private fun objects(json: JSONObject, key: String): List<JSONObject> {
        val array = json.optJSONArray(key) ?: JSONArray()
        return (0 until array.length()).mapNotNull { array.optJSONObject(it) }
    }

    private fun homework(item: JSONObject, waiting: Boolean = false) = DiaryHomework(
        id = item.optString("id"),
        subject = item.optString("subject"),
        due = item.optString("due_date"),
        text = item.optString("text"),
        done = item.optBoolean("done"),
        byChild = item.optBoolean("by_child", waiting),
        waiting = waiting,
        fromClass = item.optString("from_class"),
    )

    private fun grade(item: JSONObject, waiting: Boolean = false) = DiaryGrade(
        id = item.optString("id"),
        subject = item.optString("subject"),
        date = item.optString("date"),
        value = item.optInt("value"),
        note = item.optString("note"),
        byChild = item.optBoolean("by_child", waiting),
        waiting = waiting,
    )

    fun state(context: Context): State {
        val json = stored(context)
        val subjects = if (json == null) emptyList() else objects(json, "subjects").map {
            DiarySubject(
                it.optString("id"), it.optString("name"), if (it.isNull("average")) null else it.optDouble("average"), it.optInt("grades"),
                mark = if (it.isNull("mark") || !it.has("mark")) null else it.optInt("mark"),
                lowInterest = it.optBoolean("low_interest"),
                topic = it.optString("topic", "other").ifEmpty { "other" },
                level = it.optDouble("level", Focus.DEFAULT_LEVEL),
                share = it.optInt("share"),
            )
        }
        val timetable = if (json == null) emptyList() else objects(json, "timetable").map {
            DiaryLesson(it.optInt("weekday"), it.optInt("position"), it.optString("subject"))
        }
        val homework = (if (json == null) emptyList() else objects(json, "homework").map { homework(it) }).toMutableList()
        val grades = (if (json == null) emptyList() else objects(json, "grades").map { grade(it) }).toMutableList()
        for (note in Queues.items(context, Queues.DIARY)) {
            when (note.optString("kind")) {
                HOMEWORK -> if (homework.none { it.id == note.optString("id") }) homework.add(homework(note, waiting = true))
                DONE -> {
                    val at = homework.indexOfFirst { it.id == note.optString("homework") }
                    if (at >= 0) homework[at] = homework[at].copy(done = note.optBoolean("done"))
                }
                GRADE -> if (grades.none { it.id == note.optString("id") }) grades.add(0, grade(note, waiting = true))
            }
        }
        return State(json != null, today(context), subjects, timetable, homework, grades)
    }

    /** GET device/diary/. */
    fun server(context: Context, json: JSONObject) {
        Store.setString(context, Store.DIARY, json.toString())
    }

    /**
     * The server took a note. Homework and marks go into the stored diary at once (the next fetch
     * may not come soon); a tick still waiting for homework sent just now gets its new id.
     */
    fun sent(context: Context, note: JSONObject, reply: JSONObject) {
        val json = stored(context) ?: return
        val key = if (note.optString("kind") == GRADE) "grades" else "homework"
        val array = json.optJSONArray(key) ?: JSONArray()
        val kept = JSONArray()
        for (i in 0 until array.length()) {
            val row = array.optJSONObject(i) ?: continue
            if (row.optString("id") != reply.optString("id")) kept.put(row)
        }
        kept.put(reply)
        json.put(key, kept)
        Store.setString(context, Store.DIARY, json.toString())
        if (note.optString("kind") == HOMEWORK) {
            for (tick in Queues.items(context, Queues.DIARY)) {
                if (tick.optString("kind") == DONE && tick.optString("homework") == note.optString("id")) {
                    Queues.put(context, Queues.DIARY, tick.put("homework", reply.optString("id")))
                }
            }
        }
    }

    fun addHomework(context: Context, subject: String, due: String, text: String) {
        Queues.add(context, Queues.DIARY, JSONObject()
            .put("id", UUID.randomUUID().toString())
            .put("kind", HOMEWORK)
            .put("subject", subject)
            .put("due_date", due)
            .put("text", text.trim().take(500)))
    }

    fun tick(context: Context, homework: String, done: Boolean) {
        Queues.add(context, Queues.DIARY, JSONObject()
            .put("id", UUID.randomUUID().toString())
            .put("kind", DONE)
            .put("homework", homework)
            .put("done", done))
    }

    fun addGrade(context: Context, subject: String, date: String, value: Int, note: String) {
        Queues.add(context, Queues.DIARY, JSONObject()
            .put("id", UUID.randomUUID().toString())
            .put("kind", GRADE)
            .put("subject", subject)
            .put("date", date)
            .put("value", value)
            .put("note", note.trim().take(200)))
    }
}
