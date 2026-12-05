package uz.famillyapp.health

import uz.famillyapp.BaseActivity
import uz.famillyapp.R
import uz.famillyapp.Ui

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import org.json.JSONObject
import java.time.OffsetDateTime
import java.time.ZoneId
import java.util.concurrent.Executors

/**
 * One day (0.10): the runs' routes on the map, the day's steps, metres walked and run, calories,
 * and every run and exercise with its time. Opened from Kunlar tarixi or from today's card; a
 * parent sees a child's (who = PARENT), and from there the day's whole trail of places.
 */
class DayActivity : BaseActivity() {

    companion object {
        const val EXTRA_WHO = "who"
        const val EXTRA_CHILD = "child"
        const val EXTRA_DATE = "date"
        const val EXTRA_NAME = "name"
        const val EXTRA_FAMILY = "family"

        /** [date] "" = today. [family]: a parent's, for the trail of places (its plan). */
        fun open(activity: Activity, who: String, child: String, date: String, name: String = "", family: String = "") {
            activity.startActivity(
                Intent(activity, DayActivity::class.java)
                    .putExtra(EXTRA_WHO, who).putExtra(EXTRA_CHILD, child).putExtra(EXTRA_DATE, date)
                    .putExtra(EXTRA_NAME, name).putExtra(EXTRA_FAMILY, family),
            )
        }
    }

    private val who by lazy { intent.getStringExtra(EXTRA_WHO) ?: HealthSync.CHILD }
    private val child by lazy { intent.getStringExtra(EXTRA_CHILD).orEmpty() }
    private val date by lazy { intent.getStringExtra(EXTRA_DATE).orEmpty() }
    private val name by lazy { intent.getStringExtra(EXTRA_NAME).orEmpty() }
    private val family by lazy { intent.getStringExtra(EXTRA_FAMILY).orEmpty() }
    private val network = Executors.newSingleThreadExecutor()
    private val maps by lazy { MapSlot(this) }
    private lateinit var body: LinearLayout
    private var alive = false
    private var drawn = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val page = Ui.page(this)
        val title = if (date.isEmpty()) "Bugun" else Days.label(date)
        page.addView(Days.head(this, if (name.isEmpty()) title else "$name · $title"))
        page.addView(Ui.gap(this, 14))
        body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        page.addView(body)
        if (date.isEmpty()) draw(HealthSync.cachedDay(this, who, child))
    }

    override fun onResume() {
        super.onResume()
        alive = true
        maps.resume()
        if (!network.isShutdown) {
            network.execute {
                val day = HealthSync.day(this, who, child, date)
                runOnUiThread { if (alive) draw(day) }
            }
        }
    }

    override fun onPause() {
        alive = false
        maps.pause()
        super.onPause()
    }

    override fun onDestroy() {
        network.shutdown()
        maps.destroy()
        super.onDestroy()
    }

    override fun onLowMemory() {
        super.onLowMemory()
        maps.lowMemory()
    }

    private fun draw(day: JSONObject?) {
        val key = day?.toString() ?: "none"
        if (key == drawn) return
        drawn = key
        body.removeAllViews()
        if (day == null) {
            body.addView(Ui.label(this, "Internet yoʻq: bu kun internet boʻlganda chiqadi.", 15f, R.color.text_second))
            return
        }
        val routes = HealthSync.routes(day)
        if (routes.isNotEmpty()) {
            val surface = maps.make(lite = false)
            val card = Ui.card(this, radiusDp = 28)
            card.setPadding(Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 8))
            val frame = FrameLayout(this).apply {
                background = Ui.rounded(this@DayActivity, R.color.map_ground, 20)
                clipToOutline = true
            }
            frame.addView(surface.view, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
            card.addView(frame, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 260)))
            surface.show(routes, live = false)
            body.addView(card)
        } else {
            val card = Ui.card(this, R.color.brand_tint)
            card.addView(Ui.label(this, "Bu kuni yurish yoki yugurish yozilmagan. Xaritaga yoʻl yoziladi: Sogʻlom hayot → Yurish yoki Yugurish → Boshlash.", 14f))
            body.addView(card)
        }
        body.addView(Ui.gap(this, 10))

        fun tile(label: String, value: String, tint: Int = R.color.card, color: Int = R.color.text): View {
            val box = Ui.card(this, tint)
            box.addView(Ui.label(this, label, 13f, R.color.text_second, weight = 600))
            box.addView(Ui.label(this, value, 21f, color, heading = true))
            return box
        }
        body.addView(Ui.pair(this, tile("Qadam", Format.number(day.optInt("steps"))), tile("Yurdi", "${Format.km(day.optInt("walk_m").toDouble())} km", R.color.brand_tint), 8))
        body.addView(Ui.gap(this, 8))
        body.addView(Ui.pair(this,
            tile("Yugurdi", "${Format.km(day.optInt("run_m").toDouble())} km", R.color.teal_tint),
            tile("Sarfladi", "${Format.number(day.optInt("kcal"))} kkal", R.color.saffron_tint, R.color.saffron_text), 8))
        body.addView(Ui.gap(this, 12))

        val workouts = day.optJSONArray("workouts")?.let { list -> (0 until list.length()).map { list.getJSONObject(it) } }.orEmpty()
        val list = Ui.card(this, radiusDp = 28)
        list.addView(Ui.label(this, "Yurish, yugurish va mashqlar", 16f, weight = 700))
        if (workouts.isEmpty()) list.addView(Ui.label(this, "Bu kuni yozilmagan.", 14f, R.color.text_second))
        for (workout in workouts) list.addView(row(workout))
        body.addView(list)
        body.addView(Ui.gap(this, 10))
        val known = day.optBoolean("body_known", true)
        body.addView(Ui.label(this,
            "Hisob uchun: vazn ${day.optInt("weight_kg")} kg, boʻy ${day.optInt("height_cm")} sm" + if (known) "." else " (yoshga koʻra oʻrtacha).",
            13f, R.color.text_second))
        if (!known) body.addView(Ui.label(this, Days.bodyNote(who), 13f, R.color.text_second))
        if (who == HealthSync.PARENT) {
            body.addView(Ui.gap(this, 12))
            body.addView(Ui.button(this, "Kun davomidagi yoʻl (joylashuv)", primary = false) {
                startActivity(Intent(this, uz.famillyapp.parent.RouteActivity::class.java).putExtra("child", child).putExtra("name", name).putExtra("family", family))
            })
        }
    }

    private fun clockOf(startedAt: String): String = try {
        val local = OffsetDateTime.parse(startedAt).atZoneSameInstant(ZoneId.systemDefault())
        "%02d:%02d".format(local.hour, local.minute)
    } catch (e: Exception) {
        ""
    }

    private fun row(workout: JSONObject): View {
        val kind = workout.optString("kind")
        val run = kind == RunService.RUN || kind == RunService.WALK
        val exercise = Exercises.byCode(kind)
        val title = if (run) RunService.title(kind) else exercise?.name ?: kind
        val seconds = workout.optInt("seconds")
        val metres = workout.optInt("distance_m").toDouble()
        val line = when {
            run -> "${Format.km(metres)} km · ${Format.clock(seconds)} · ${Format.pace(seconds, metres)} /km"
            exercise?.timed == true -> "$seconds soniya"
            else -> "${workout.optInt("count")} marta"
        } + when (workout.optString("method")) {
            "camera" -> " · kamera sanadi"
            "manual" -> " · qoʻlda"
            else -> ""
        }
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = Ui.dp(this@DayActivity, 52)
        }
        row.addView(Ui.label(this, clockOf(workout.optString("started_at")), 14f, if (run) R.color.brand else R.color.text, weight = 700),
            LinearLayout.LayoutParams(Ui.dp(this, 54), LinearLayout.LayoutParams.WRAP_CONTENT))
        val words = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, Ui.dp(this@DayActivity, 8), 0)
        }
        words.addView(Ui.label(this, title, 15f, weight = 700))
        words.addView(Ui.label(this, line, 13f, R.color.text_second))
        row.addView(words, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(Ui.label(this, "${workout.optInt("kcal")} kkal", 14f, R.color.saffron_text, weight = 700))
        row.contentDescription = "$title. $line. ${workout.optInt("kcal")} kilokaloriya"
        return row
    }
}
