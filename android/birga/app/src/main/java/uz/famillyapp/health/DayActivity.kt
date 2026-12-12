package uz.famillyapp.health

import uz.famillyapp.tr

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
        val title = if (date.isEmpty()) tr("Bugun") else Days.label(date)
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
            body.addView(Ui.label(this, tr("Internet yoʻq: bu kun internet boʻlganda chiqadi."), 15f, R.color.text_second))
            return
        }
        val routes = HealthSync.routes(day)
        if (routes.isNotEmpty()) {
            val surface = maps.make(lite = false)
            val card = Ui.card(this, radiusDp = 20)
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
            card.addView(Ui.label(this, tr("Bu kuni yurish yoki yugurish yozilmagan. Xaritaga yoʻl yoziladi: Sogʻlom hayot → Yurish yoki Yugurish → Boshlash."), 14f))
            body.addView(card)
        }
        body.addView(Ui.gap(this, 10))

        fun tile(label: String, value: String, tint: Int = R.color.card, color: Int = R.color.text): View {
            val box = Ui.card(this, tint)
            box.addView(Ui.label(this, label, 13f, R.color.text_second, weight = 600))
            box.addView(Ui.label(this, value, 21f, color, heading = true))
            return box
        }
        body.addView(Ui.pair(this, tile(tr("Qadam"), Format.number(day.optInt("steps"))), tile(tr("Yurdi"), tr("{0} km", Format.km(day.optInt("walk_m").toDouble())), R.color.brand_tint), 8))
        body.addView(Ui.gap(this, 8))
        body.addView(Ui.pair(this,
            tile(tr("Yugurdi"), tr("{0} km", Format.km(day.optInt("run_m").toDouble())), R.color.teal_tint),
            tile(tr("Sarfladi"), tr("{0} kkal", Format.number(day.optInt("kcal"))), R.color.saffron_tint, R.color.saffron_text), 8))
        body.addView(Ui.gap(this, 12))

        val workouts = day.optJSONArray("workouts")?.let { list -> (0 until list.length()).map { list.getJSONObject(it) } }.orEmpty()
        val list = Ui.card(this, radiusDp = 20)
        list.addView(Ui.label(this, tr("Yurish, yugurish va mashqlar"), 16f, weight = 700))
        if (workouts.isEmpty()) list.addView(Ui.label(this, tr("Bu kuni yozilmagan."), 14f, R.color.text_second))
        for (workout in workouts) list.addView(row(workout))
        body.addView(list)
        body.addView(Ui.gap(this, 10))
        val known = day.optBoolean("body_known", true)
        body.addView(Ui.label(this,
            tr("Hisob uchun: vazn {0} kg, boʻy {1} sm", day.optInt("weight_kg"), day.optInt("height_cm")) + if (known) "." else tr(" (yoshga koʻra oʻrtacha)."),
            13f, R.color.text_second))
        if (!known) body.addView(Ui.label(this, Days.bodyNote(who), 13f, R.color.text_second))
        if (who == HealthSync.PARENT) {
            body.addView(Ui.gap(this, 12))
            body.addView(Ui.button(this, tr("Kun davomidagi yoʻl (joylashuv)"), primary = false) {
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
            run -> tr("{0} km · {1} · {2} /km", Format.km(metres), Format.clock(seconds), Format.pace(seconds, metres))
            exercise?.timed == true -> tr("{0} soniya", seconds)
            else -> tr("{0} marta", workout.optInt("count"))
        } + when (workout.optString("method")) {
            "camera" -> tr(" · kamera sanadi")
            "manual" -> tr(" · qoʻlda")
            else -> ""
        }
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = Ui.dp(this@DayActivity, 52)
        }
        row.addView(Ui.label(this, clockOf(workout.optString("started_at")), 14f, if (run) R.color.brand_text else R.color.text, weight = 700),
            LinearLayout.LayoutParams(Ui.dp(this, 54), LinearLayout.LayoutParams.WRAP_CONTENT))
        val words = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, Ui.dp(this@DayActivity, 8), 0)
        }
        words.addView(Ui.label(this, title, 15f, weight = 700))
        words.addView(Ui.label(this, line, 13f, R.color.text_second))
        row.addView(words, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(Ui.label(this, tr("{0} kkal", workout.optInt("kcal")), 14f, R.color.saffron_text, weight = 700))
        row.contentDescription = tr("{0}. {1}. {2} kilokaloriya", title, line, workout.optInt("kcal"))
        return row
    }
}
