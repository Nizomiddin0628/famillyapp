package uz.famillyapp.health

import uz.famillyapp.tr

import uz.famillyapp.BaseActivity
import uz.famillyapp.R
import uz.famillyapp.Ui

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import org.json.JSONArray
import org.json.JSONObject
import uz.famillyapp.child.ChildMenu
import uz.famillyapp.child.Lists
import uz.famillyapp.child.Queues
import uz.famillyapp.child.Store
import uz.famillyapp.child.TaskItem
import uz.famillyapp.parent.Ring
import java.time.DayOfWeek
import java.time.LocalDate
import java.util.concurrent.Executors

/**
 * Sogʻlom hayot, the same page for a child and for an adult: today's steps on a ring with the
 * metres walked and run and the calories, today's run on the map with the way to the days'
 * history (0.10), the morning exercises a parent gave (the child's), every exercise to do on
 * one's own, the run, the week's steps and the family's table. The child reaches it from the
 * bottom menu, an adult from "Nima qila olasiz" on the home screen.
 */
class HealthActivity : BaseActivity() {

    companion object {
        const val EXTRA_WHO = "who"
        const val EXTRA_FAMILY = "family"

        /** The adult's user id, to find "me" in the family's table. */
        const val EXTRA_ME = "me"
        private const val ASK_STEPS = 21
        private const val REFRESH_MS = 30_000L
    }

    private val who by lazy { intent.getStringExtra(EXTRA_WHO) ?: HealthSync.CHILD }
    private val family by lazy { intent.getStringExtra(EXTRA_FAMILY).orEmpty() }
    private val me by lazy { intent.getStringExtra(EXTRA_ME).orEmpty() }
    private val child get() = who == HealthSync.CHILD

    private val handler = Handler(Looper.getMainLooper())
    private val network = Executors.newSingleThreadExecutor()
    private val maps by lazy { MapSlot(this) }
    private lateinit var body: LinearLayout
    private var shown = ""
    private var alive = false

    private val refresher = object : Runnable {
        override fun run() {
            refresh()
            handler.postDelayed(this, REFRESH_MS)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val page = Ui.page(this)
        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        if (!child) {
            val back = ImageView(this).apply {
                setImageResource(R.drawable.ic_back)
                scaleType = ImageView.ScaleType.CENTER
                background = Ui.rounded(this@HealthActivity, R.color.card, 16)
                contentDescription = tr("Orqaga")
            }
            Ui.tap(back, 16) { finish() }
            head.addView(back, LinearLayout.LayoutParams(Ui.dp(this, 44), Ui.dp(this, 44)))
            head.addView(View(this), LinearLayout.LayoutParams(Ui.dp(this, 12), 1))
        }
        head.addView(Ui.label(this, tr("Sogʻlom hayot"), 22f, heading = true), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        page.addView(head)
        page.addView(Ui.gap(this, 16))
        body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        page.addView(body)
        if (child) ChildMenu.show(this, page, ChildMenu.HEALTH)
    }

    override fun onResume() {
        super.onResume()
        alive = true
        shown = ""
        maps.resume()
        draw(HealthSync.cached(this, who))
        handler.post(refresher)
    }

    override fun onPause() {
        alive = false
        handler.removeCallbacks(refresher)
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

    private fun refresh() {
        if (network.isShutdown) return
        // The child's exercise tasks come with the task list: a hand-in shows as "Tekshirilmoqda".
        if (child) uz.famillyapp.child.Sync.lists(this) { runOnUiThread { if (alive) draw(HealthSync.cached(this, who)) } }
        network.execute {
            HealthSync.stepsNow(this, who)
            HealthSync.flushNow(this, who)
            val page = HealthSync.load(this, who, family)
            // Today's walks and runs on the map: the routes come with the day, fetched only when there was one.
            if (moved(mine(page))) HealthSync.day(this, who, "", "")
            runOnUiThread { if (alive) draw(page ?: HealthSync.cached(this, who)) }
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != ASK_STEPS) return
        if (!child) HealthSync.scheduleAdultSteps(this)
        shown = ""
        refresh()
    }

    // --- Drawing ---------------------------------------------------------------------------------

    private fun mine(page: JSONObject?): JSONObject? {
        if (page == null) return null
        if (child) return page.optJSONObject("me")
        val people = page.optJSONArray("people") ?: return null
        return (0 until people.length()).map { people.getJSONObject(it) }.firstOrNull { it.optString("kind") == "adult" && it.optString("id") == me }
    }

    /** A walk or run with a route today (the server's numbers). */
    private fun moved(mine: JSONObject?): Boolean = (mine?.optInt("run_m_today") ?: 0) > 0 || (mine?.optInt("walk_gps_m_today") ?: 0) > 0

    private fun exerciseTasks(): List<TaskItem> =
        if (child) Lists.tasks(Queues.parse(Store.getString(this, Store.TASKS))).filter { it.exercise.isNotEmpty() } else emptyList()

    private fun draw(page: JSONObject?) {
        val tasks = if (child) Store.getString(this, Store.TASKS) else ""
        val today = HealthSync.cachedDay(this, who, "")
        val key = "${page}|${Steps.today(this)}|${Steps.allowed(this)}|$tasks|${RunService.running}|${today?.optString("date")}|${today?.optInt("run_m")}|${today?.optInt("walks")}"
        if (key == shown) return
        shown = key
        body.removeAllViews()
        val mine = mine(page)
        mine?.optInt("weight_kg")?.let { HealthSync.rememberWeight(this, who, it) }
        body.addView(stepsCard(mine))
        body.addView(Ui.gap(this, 12))
        // Walking and running right under the steps: the two buttons are used most, so no scrolling to them.
        body.addView(moveCard(mine))
        body.addView(Ui.gap(this, 12))
        body.addView(todayCard(mine, today?.takeIf { it.optString("date") == page?.optString("date") }))
        body.addView(Ui.gap(this, 12))
        // The parents' exercises only when there are some: an empty card only pushed the list down.
        val given = if (child) exerciseTasks() else emptyList()
        if (given.isNotEmpty()) {
            body.addView(morningCard(given))
            body.addView(Ui.gap(this, 12))
        }
        body.addView(exercisesCard())
        body.addView(Ui.gap(this, 12))
        mine?.optJSONArray("week")?.let {
            body.addView(weekCard(it))
            body.addView(Ui.gap(this, 12))
        }
        page?.optJSONArray("people")?.let { if (it.length() > 1) body.addView(tableCard(it, mine?.optString("id").orEmpty())) }
        if (page == null) {
            body.addView(Ui.label(this, tr("Internet boʻlganda oila jadvali va haftalik qadamlar ham chiqadi."), 14f, R.color.text_second))
        }
    }

    private fun stepsCard(mine: JSONObject?): View {
        val card = Ui.card(this, radiusDp = 20)
        val steps = maxOf(Steps.today(this), mine?.optInt("steps_today") ?: 0)
        val goal = mine?.optInt("steps_goal")?.takeIf { it > 0 } ?: if (child) 6000 else 8000
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val box = FrameLayout(this)
        box.addView(Ring(this).apply {
            trackColor = getColor(R.color.teal_tint)
            arcColor = getColor(R.color.teal)
            strokePx = Ui.dp(this@HealthActivity, 12).toFloat()
            fraction = steps / goal.toFloat()
        }, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        val inside = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
        }
        inside.addView(Ui.label(this, Format.number(steps), 20f, heading = true).apply { gravity = Gravity.CENTER })
        inside.addView(Ui.label(this, tr("qadam"), 12f, R.color.text_second, weight = 600).apply { gravity = Gravity.CENTER })
        box.addView(inside, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        box.contentDescription = tr("Bugun {0} qadam, maqsad {1}", Format.number(steps), Format.number(goal))
        row.addView(box, LinearLayout.LayoutParams(Ui.dp(this, 120), Ui.dp(this, 120)))
        val words = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dp(this@HealthActivity, 18), 0, 0, 0)
        }
        words.addView(Ui.label(this, tr("Bugungi maqsad: {0}", Format.number(goal)), 14f, R.color.text_second, weight = 600))
        words.addView(
            Ui.label(
                this,
                if (steps >= goal) tr("Maqsad bajarildi!") else tr("Yana {0} qadam", Format.number(goal - steps)),
                18f,
                weight = 700,
            ),
        )
        row.addView(words, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        card.addView(row)
        // Walked, run and burnt today: the server works them out from the steps, the runs and the weight.
        if (mine != null) {
            card.addView(Ui.gap(this, 14))
            val tiles = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            fun tile(label: String, value: String, tint: Int, color: Int): View {
                val box = Ui.card(this, tint, 14)
                box.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 10))
                box.addView(Ui.label(this, label, 12f, color, weight = 600))
                box.addView(Ui.label(this, value, 17f, heading = true))
                return box
            }
            tiles.addView(tile(tr("Yurdi"), tr("{0} km", Format.km(mine.optInt("walk_m_today").toDouble())), R.color.brand_tint, R.color.brand_text), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            tiles.addView(View(this), LinearLayout.LayoutParams(Ui.dp(this, 8), 1))
            tiles.addView(tile(tr("Yugurdi"), tr("{0} km", Format.km(mine.optInt("run_m_today").toDouble())), R.color.teal_tint, R.color.text), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            tiles.addView(View(this), LinearLayout.LayoutParams(Ui.dp(this, 8), 1))
            tiles.addView(tile(tr("Sarfladi"), tr("{0} kkal", Format.number(mine.optInt("kcal_today"))), R.color.saffron_tint, R.color.saffron_text), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            card.addView(tiles)
            if (!mine.optBoolean("body_known", true)) {
                card.addView(Ui.gap(this, 8))
                card.addView(Ui.label(this, Days.bodyNote(who), 13f, R.color.text_second))
            }
        }
        when {
            !Steps.available(this) -> {
                card.addView(Ui.gap(this, 12))
                card.addView(Ui.label(this, tr("Bu telefonda qadam sensori yoʻq: qadamlar sanalmaydi."), 14f, R.color.text_second))
            }
            !Steps.allowed(this) -> {
                card.addView(Ui.gap(this, 12))
                card.addView(Ui.label(this, tr("Telefon qadamlarni oʻzi sanaydi: buning uchun ruxsat bering."), 14f, R.color.text_second))
                card.addView(Ui.gap(this, 10))
                card.addView(Ui.button(this, tr("Qadamlarni sanashni yoqish")) {
                    if (Build.VERSION.SDK_INT >= 29) requestPermissions(arrayOf(Manifest.permission.ACTIVITY_RECOGNITION), ASK_STEPS)
                })
            }
        }
        return card
    }

    /** Today's run on the map (when there was one) and the way to the days' history. */
    private fun todayCard(mine: JSONObject?, today: JSONObject?): View {
        val card = Ui.card(this, radiusDp = 20)
        card.addView(Ui.label(this, tr("Bugungi yoʻlim"), 17f, heading = true))
        card.addView(Ui.gap(this, 10))
        val routes = HealthSync.routes(today)
        if (routes.isNotEmpty()) {
            val surface = maps.make(lite = true)
            val frame = FrameLayout(this).apply {
                background = Ui.rounded(this@HealthActivity, R.color.map_ground, 20)
                clipToOutline = true
            }
            frame.addView(surface.view, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
            card.addView(frame, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 170)))
            surface.show(routes, live = false)
            card.addView(Ui.gap(this, 6))
            card.addView(Ui.label(this, tr("Xaritadagi yoʻl: {0} km", Format.km(routes.sumOf { Route.length(it) })), 13f, R.color.text_second))
        } else {
            maps.destroy()
            card.addView(Ui.label(this, if (moved(mine)) tr("Yoʻl internet boʻlganda chiqadi.") else tr("Yurish yoki yugurishni boshlasang, yoʻling shu yerda xaritada chiqadi."), 14f, R.color.text_second))
        }
        card.addView(Ui.gap(this, 10))
        val buttons = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        buttons.addView(Ui.button(this, tr("Bugun batafsil"), primary = false) { DayActivity.open(this, who, "", "") },
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        buttons.addView(View(this), LinearLayout.LayoutParams(Ui.dp(this, 8), 1))
        buttons.addView(Ui.button(this, tr("Kunlar tarixi"), primary = false) { HistoryActivity.open(this, who) },
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        card.addView(buttons)
        return card
    }

    /** A tinted box with the exercise's first picture. */
    private fun picture(code: String, tint: Int): View = ImageView(this).apply {
        setImageResource(Pictures.of(code).first().first)
        scaleType = ImageView.ScaleType.FIT_CENTER
        val inset = Ui.dp(this@HealthActivity, 5)
        setPadding(inset, inset, inset, inset)
        background = Ui.rounded(this@HealthActivity, tint, 14)
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        layoutParams = LinearLayout.LayoutParams(Ui.dp(this@HealthActivity, 64), Ui.dp(this@HealthActivity, 48))
    }

    private fun exerciseRow(code: String, name: String, line: String, state: String, stateColor: Int, tint: Int, onTap: (() -> Unit)?): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = Ui.dp(this@HealthActivity, 64)
            setPadding(0, Ui.dp(this@HealthActivity, 4), 0, Ui.dp(this@HealthActivity, 4))
        }
        row.addView(picture(code, tint))
        val words = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dp(this@HealthActivity, 12), 0, Ui.dp(this@HealthActivity, 8), 0)
        }
        words.addView(Ui.label(this, name, 16f, weight = 700))
        words.addView(Ui.label(this, line, 13f, R.color.text_second))
        row.addView(words, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        // No state yet: the arrow that says the row opens the exercise.
        row.addView(if (state.isEmpty()) Ui.chevron(this, stateColor) else Ui.label(this, state, 14f, stateColor, weight = 700))
        row.contentDescription = if (state.isEmpty()) "$name. $line" else "$name. $line. $state"
        if (onTap != null) Ui.tap(row, 16) { onTap() }
        return row
    }

    private fun openExercise(code: String, target: Int, task: TaskItem?) {
        val open = Intent(this, ExerciseActivity::class.java)
            .putExtra(ExerciseActivity.EXTRA_CODE, code)
            .putExtra(ExerciseActivity.EXTRA_TARGET, target)
            .putExtra(ExerciseActivity.EXTRA_WHO, who)
        if (task != null) {
            open.putExtra(ExerciseActivity.EXTRA_TASK, task.id)
                .putExtra(ExerciseActivity.EXTRA_TITLE, task.title)
                .putExtra(ExerciseActivity.EXTRA_POINTS, task.points)
        }
        startActivity(open)
    }

    /** The exercises a parent gave as tasks: the phone counts them and hands them in itself. */
    private fun morningCard(tasks: List<TaskItem>): View {
        val card = Ui.card(this, radiusDp = 20)
        val done = tasks.count { it.status == "approved" || it.status == "pending" }
        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        head.addView(Ui.label(this, tr("Ertalabki mashqlar"), 18f, heading = true), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        if (tasks.isNotEmpty()) head.addView(Ui.label(this, "$done / ${tasks.size}", 14f, R.color.text_second, weight = 600))
        card.addView(head)
        card.addView(Ui.gap(this, 4))
        if (tasks.isEmpty()) {
            card.addView(Ui.label(this, tr("Ota-onang hali mashq bermagan. Pastdagi mashqlardan istaganingni qil."), 14f, R.color.text_second))
            return card
        }
        card.addView(Ui.label(this, tr("Ota-onang bergan mashqlar: kamera koʻrib sanaydi."), 14f, R.color.text_second))
        card.addView(Ui.gap(this, 6))
        for (task in tasks) {
            val exercise = Exercises.byCode(task.exercise) ?: continue
            val (state, color) = when (task.status) {
                "approved" -> tr("+{0} ball", task.pointsAwarded) to R.color.teal
                "pending" -> tr("Tekshirilmoqda") to R.color.brand_text
                "rejected" -> tr("Qaytarildi") to R.color.danger
                else -> "" to R.color.brand_text
            }
            val canDo = task.status == null || task.status == "rejected"
            val line = tr("{0} {1} · +{2} ball", task.exerciseTarget, exercise.unit, task.points)
            card.addView(exerciseRow(exercise.code, task.title, line, state, color, if (canDo) R.color.brand_tint else R.color.teal_tint, if (canDo) {
                { openExercise(exercise.code, task.exerciseTarget, task) }
            } else {
                null
            }))
        }
        return card
    }

    private fun exercisesCard(): View {
        val card = Ui.card(this, radiusDp = 20)
        card.addView(Ui.label(this, if (child) tr("Boshqa mashqlar") else tr("Mashqlar"), 17f, heading = true))
        card.addView(Ui.label(this, tr("Mashqni tanla: qanday qilinishini koʻrsatadi, kamera sanaydi."), 14f, R.color.text_second))
        card.addView(Ui.gap(this, 6))
        for (exercise in Exercises.all) {
            card.addView(exerciseRow(exercise.code, exercise.name, "${exercise.defaultTarget} ${exercise.unit}", "", R.color.brand_text, R.color.bg) {
                openExercise(exercise.code, exercise.defaultTarget, null)
            })
        }
        return card
    }

    /** Walking and running with the map: two buttons, or "Ochish" while one is going on. */
    private fun moveCard(mine: JSONObject?): View {
        val card = Ui.card(this, R.color.teal, 20)
        card.addView(Ui.label(this, tr("Yurish va yugurish"), 18f, R.color.on_teal, heading = true))
        val today = mine?.optInt("run_m_today") ?: 0
        val walked = mine?.optInt("walk_gps_m_today") ?: 0
        val goal = mine?.optInt("run_goal_m") ?: 0
        val line = when {
            RunService.running -> tr("{0} davom etmoqda: {1} km", RunService.title(RunService.kind), Format.km(RunService.distanceM))
            today > 0 || walked > 0 -> listOfNotNull(
                if (walked > 0) tr("yurdi {0} km", Format.km(walked.toDouble())) else null,
                if (today > 0) tr("yugurdi {0} km", Format.km(today.toDouble())) + if (goal > 0) tr(" / {0} km", Format.km(goal.toDouble())) else "" else null,
            ).joinToString(", ").replaceFirstChar { it.uppercase() }.let { tr("Bugun: {0}", it) }
            goal > 0 -> tr("Bugungi yugurish maqsadi: {0} km", Format.km(goal.toDouble()))
            else -> tr("Yoʻl xaritaga chiziladi, ekran oʻchsa ham sanaydi")
        }
        card.addView(Ui.label(this, line, 14f, R.color.on_teal, weight = 500))
        card.addView(Ui.gap(this, 12))
        fun go(kind: String?, text: String): View = Ui.label(this, text, 16f, R.color.teal, weight = 700).apply {
            gravity = Gravity.CENTER
            minHeight = Ui.dp(this@HealthActivity, 48)
            background = Ui.rounded(this@HealthActivity, R.color.card, 14)
            Ui.tap(this, 14) {
                val open = Intent(this@HealthActivity, RunActivity::class.java).putExtra(RunActivity.EXTRA_WHO, who).putExtra(RunActivity.EXTRA_GOAL, goal)
                if (kind != null) open.putExtra(RunActivity.EXTRA_KIND, kind)
                startActivity(open)
            }
        }
        if (RunService.running) {
            card.addView(go(null, tr("Ochish")))
        } else {
            card.addView(Ui.pair(this, go(RunService.WALK, tr("Yurish")), go(RunService.RUN, tr("Yugurish")), 10))
        }
        card.contentDescription = tr("Yurish va yugurish. {0}", line)
        return card
    }

    private fun dayName(date: String): String = try {
        when (LocalDate.parse(date).dayOfWeek) {
            DayOfWeek.MONDAY -> tr("Du")
            DayOfWeek.TUESDAY -> tr("Se")
            DayOfWeek.WEDNESDAY -> tr("Ch")
            DayOfWeek.THURSDAY -> tr("Pa")
            DayOfWeek.FRIDAY -> tr("Ju")
            DayOfWeek.SATURDAY -> tr("Sh")
            else -> tr("Ya")
        }
    } catch (e: Exception) {
        ""
    }

    private fun weekCard(week: JSONArray): View {
        val card = Ui.card(this, radiusDp = 20)
        val days = (0 until week.length()).map { week.getJSONObject(it) }
        val total = days.sumOf { it.optInt("steps") }
        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        head.addView(Ui.label(this, tr("Shu hafta qadamlar"), 16f, weight = 700), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        head.addView(Ui.label(this, tr("oʻrtacha {0}", Format.number(if (days.isEmpty()) 0 else total / days.size)), 13f, R.color.text_second, weight = 600))
        card.addView(head)
        card.addView(Ui.gap(this, 12))
        card.addView(Bars.week(this, days.map { dayName(it.optString("date")) to it.optInt("steps") }))
        return card
    }

    private fun tableCard(people: JSONArray, mineId: String): View {
        val card = Ui.card(this, radiusDp = 20)
        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        head.addView(Ui.label(this, tr("Oila reytingi"), 17f, heading = true), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        head.addView(Ui.label(this, tr("bugungi qadamlar"), 13f, R.color.text_second, weight = 600))
        card.addView(head)
        card.addView(Ui.gap(this, 8))
        val list = (0 until people.length()).map { people.getJSONObject(it) }
        val most = maxOf(1, list.maxOf { it.optInt("steps_today") })
        for ((index, person) in list.withIndex()) {
            val isMe = person.optString("id") == mineId
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = Ui.dp(this@HealthActivity, 48)
            }
            row.addView(Ui.label(this, "${index + 1}", 15f, if (index == 0) R.color.on_saffron else R.color.text_second, weight = 700).apply {
                gravity = Gravity.CENTER
                background = Ui.rounded(this@HealthActivity, if (index == 0) R.color.saffron else R.color.bg, 14)
            }, LinearLayout.LayoutParams(Ui.dp(this, 28), Ui.dp(this, 28)))
            val words = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(Ui.dp(this@HealthActivity, 12), 0, Ui.dp(this@HealthActivity, 8), 0)
            }
            words.addView(Ui.label(this, person.optString("name") + if (isMe) tr(" (siz)") else "", 15f, weight = if (isMe) 700 else 600))
            words.addView(Bars.line(this, person.optInt("steps_today") / most.toFloat(), if (isMe) R.color.brand else R.color.brand_tint))
            row.addView(words, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            row.addView(Ui.label(this, Format.number(person.optInt("steps_today")), 15f, weight = 700))
            card.addView(row)
        }
        return card
    }
}

/** Simple bars made of views (no drawing code): the week's steps, and one line in the family's table. */
object Bars {
    fun week(activity: Activity, days: List<Pair<String, Int>>): View {
        val row = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            contentDescription = tr("Hafta kunlari boʻyicha qadamlar: ") + days.joinToString(", ") { "${it.first} ${it.second}" }
        }
        val most = maxOf(1, days.maxOfOrNull { it.second } ?: 1)
        for ((index, day) in days.withIndex()) {
            val column = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
            }
            val box = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
            val filled = (day.second * 100 / most).coerceIn(if (day.second > 0) 4 else 0, 100)
            box.addView(View(activity), LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, (100 - filled).toFloat()))
            box.addView(View(activity).apply {
                background = Ui.rounded(activity, if (index == days.size - 1) R.color.brand else R.color.brand_tint, 8)
            }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, filled.toFloat()))
            column.addView(box, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(activity, 70)))
            column.addView(Ui.label(activity, day.first, 12f, R.color.text_second, weight = 600).apply {
                gravity = Gravity.CENTER
                setPadding(0, Ui.dp(activity, 6), 0, 0)
            })
            row.addView(column, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                leftMargin = Ui.dp(activity, 4)
                rightMargin = Ui.dp(activity, 4)
            })
        }
        return row
    }

    fun line(activity: Activity, fraction: Float, color: Int): View {
        val track = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            background = Ui.rounded(activity, R.color.bg, 3)
        }
        val part = (fraction * 100).toInt().coerceIn(0, 100)
        track.addView(View(activity).apply { background = Ui.rounded(activity, color, 3) }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, part.toFloat()))
        track.addView(View(activity), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, (100 - part).toFloat()))
        track.layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(activity, 6)).apply { topMargin = Ui.dp(activity, 6) }
        return track
    }
}
