package uz.famillyapp.health

import uz.famillyapp.tr

import org.json.JSONObject
import java.util.UUID

/** What both counting screens (CountActivity, CameraCountActivity) do with a finished set. */
object Sets {
    /** The workout for POST device/workouts/ or me/workouts/ (HealthSync.saveWorkout). */
    fun body(exercise: Exercise, method: String, startedAt: String, count: Int, seconds: Int, task: String): JSONObject {
        val body = JSONObject()
            .put("client_id", UUID.randomUUID().toString())
            .put("kind", exercise.code)
            .put("method", method)
            .put("date", Steps.day())
            .put("started_at", startedAt)
            .put("count", if (exercise.timed) 0 else count)
            .put("seconds", seconds)
        if (task.isNotEmpty()) body.put("task", task)
        return body
    }

    /** What the server's answer means for the child (or adult), in one line. */
    fun said(problem: String?, reached: Boolean, task: String, points: Int, target: Int, unit: String): String = when {
        problem == null -> tr("Saqlandi. Internet paydo boʻlganda yuboriladi.")
        task.isEmpty() -> tr("Saqlandi.")
        problem.isEmpty() -> tr("Ota-onangga yuborildi: tasdiqlasa") + (if (points > 0) tr(" +{0} ball.", points) else tr(" ball olasan."))
        problem == "target_not_reached" || !reached -> tr("Maqsadga {0} {1} kerak edi. Yana urinib koʻr!", target, unit)
        problem == "already_approved" -> tr("Bu mashq bugun tasdiqlangan. Barakalla!")
        problem == "task_not_due" -> tr("Bu mashq bugun uchun emas. Natija saqlandi.")
        else -> tr("Natija saqlandi.")
    }
}
