package uz.famillyapp.parent

import uz.famillyapp.tr

import uz.famillyapp.R
import uz.famillyapp.Ui

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import org.json.JSONArray
import org.json.JSONObject

/**
 * One child: the phone, today's screen time with the limit and the lock, where the child is,
 * today's tasks, and the ways to points, rewards and blocked apps.
 */
class ChildActivity : Screen() {
    private val child by lazy { intent.getStringExtra("child").orEmpty() }
    private val family by lazy { intent.getStringExtra("family").orEmpty() }

    /** A guardian (grandparent) sees everything but changes nothing: the server refuses it anyway. */
    private val parent by lazy { intent.getStringExtra("parent") != "0" }

    /** Phones one child may have on the family's plan; null = no limit. Not told = one, the free plan. */
    private val phones: Int? by lazy {
        val told = intent.getStringExtra("phones")
        if (told != null && told.isEmpty()) null else told?.toIntOrNull() ?: 1
    }
    private var drawn = false

    /** The part on the screen: the overview, or a section of the side menu (a tile of the home screen asks for "time", "place"). */
    private var section = HOME

    private class Data(
        val child: JSONObject?,
        val devices: JSONArray,
        val rule: JSONObject?,
        val usage: JSONObject?,
        val location: JSONObject?,
        val day: JSONObject?,
        val problem: Reply?,
        /** This child in the family's Sogʻlom hayot table (families/<id>/health/). */
        val health: JSONObject? = null,
        /** The Kundalik (subjects and their marks) for the overview; null when it did not come. */
        val diary: JSONObject? = null,
    )

    override fun onCreate(savedInstanceState: android.os.Bundle?) {
        super.onCreate(savedInstanceState)
        section = when (intent.getStringExtra("show")) {
            "time" -> TIME
            "place" -> PLACE
            "health" -> HEALTH
            "tasks" -> TASKS
            else -> savedInstanceState?.getString("section") ?: HOME
        }
        loading(tr("Bola"))
        // Android 13 and newer: Back closes the menu, then goes from a section to the overview.
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            onBackInvokedDispatcher.registerOnBackInvokedCallback(android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT) { back() }
        }
    }

    override fun onResume() {
        super.onResume()
        maps.resume()
        load()
        // Jonli kuzatuv: the child's phone is asked now and again every 35 seconds while this page
        // is in front; its places come about every 10 seconds and are read every 10.
        liveSince = android.os.SystemClock.elapsedRealtime()
        liveFrom = ""
        waiter.post(liveAsk)
        waiter.postDelayed(watchPlace, WATCH_MS)
    }

    override fun onPause() {
        waiter.removeCallbacks(liveAsk)
        waiter.removeCallbacks(watchPlace)
        maps.pause()
        super.onPause()
    }

    override fun onDestroy() {
        maps.destroy()
        super.onDestroy()
    }

    /** The child's last place on the map of streets (0.12.1). */
    private val maps by lazy { uz.famillyapp.health.MapSlot(this) }

    // --- Jonli kuzatuv: while this page is open, the child's place every 10 seconds ---------------

    private val waiter = android.os.Handler(android.os.Looper.getMainLooper())

    override fun onSaveInstanceState(outState: android.os.Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("section", section)
    }

    private companion object {
        const val HOME = "home"
        const val PLACE = "place"
        const val TIME = "time"
        const val TASKS = "tasks"
        const val HEALTH = "health"
        const val ABOUT = "about"

        /** The child's phone is asked this often; each ask keeps its GPS on for 90 seconds more (child/Live). */
        const val ASK_MS = 35_000L

        /** The server is read this often for a newer place. */
        const val WATCH_MS = 10_000L

        /** Asked for this long with nothing newer: the phone is off, offline or without location. */
        const val SILENT_MS = 90_000L
    }

    /** When this page came to the front (elapsedRealtime). */
    private var liveSince = 0L

    /** The time of the place on the card when the page came to the front: a newer one is the phone answering. */
    private var liveFrom = ""

    /** The time of the place on the card. */
    private var placeShownAt = ""

    /** The map and the line under the place's title, changed in place as new places come. */
    private var placeSurface: uz.famillyapp.health.RouteSurface? = null
    private var placeLine: android.widget.TextView? = null
    private var placeStatus: android.widget.TextView? = null

    /** The places that came while this page was open, oldest first: the way the child went. */
    private val trail = ArrayList<uz.famillyapp.health.RoutePoint>()
    private val trailTimes = HashSet<String>()

    private val liveAsk = object : Runnable {
        override fun run() {
            work({ Api.call(this@ChildActivity, "POST", "children/$child/locate/") }) { }
            waiter.postDelayed(this, ASK_MS)
        }
    }

    private val watchPlace = object : Runnable {
        override fun run() {
            if (drawn) {
                work({ Api.call(this@ChildActivity, "GET", "children/$child/location/") }) { reply ->
                    val location = reply.obj?.optJSONObject("location")
                    val at = location?.optString("recorded_at").orEmpty()
                    when {
                        !reply.ok -> {}
                        at.isNotEmpty() && at != placeShownAt && (section == HOME || section == PLACE) ->
                            if (placeSurface != null) moved(location!!) else load()
                        android.os.SystemClock.elapsedRealtime() - liveSince > SILENT_MS && placeShownAt.ifEmpty { "-" } == liveFrom ->
                            placeStatus?.text = tr("Bola telefoni javob bermayapti: u oʻchgan, internetsiz yoki joylashuv oʻchirilgan boʻlishi mumkin. Oxirgi maʼlum joy koʻrsatilmoqda.")
                    }
                }
            }
            waiter.postDelayed(this, WATCH_MS)
        }
    }

    private fun accuracyOf(location: JSONObject): Double = if (location.isNull("accuracy_m")) 0.0 else location.optDouble("accuracy_m")

    /** A place joins the way the child went (a rough one, over 300 m off, would only zigzag it). */
    private fun addToTrail(location: JSONObject) {
        val at = location.optString("recorded_at")
        if (!trailTimes.add(at)) return
        if (location.isNull("accuracy_m") || location.optInt("accuracy_m") <= 300) {
            trail.add(uz.famillyapp.health.RoutePoint(location.optDouble("latitude"), location.optDouble("longitude"), 0))
        }
    }

    /** The last place with its ring, or the way since the page opened, the map following its end. */
    private fun drawPlace(surface: uz.famillyapp.health.RouteSurface, location: JSONObject) {
        if (trail.size >= 2) {
            surface.show(listOf(trail.toList()), live = true)
        } else {
            surface.place(uz.famillyapp.health.RoutePoint(location.optDouble("latitude"), location.optDouble("longitude"), 0), accuracyOf(location))
        }
    }

    private fun placeWords(location: JSONObject): String = buildString {
        append(Texts.ago(location.optString("recorded_at")))
        if (!location.isNull("accuracy_m")) append(tr(" · aniqlik {0} m", location.optInt("accuracy_m")))
        if (!location.isNull("battery_percent")) append(tr(" · batareya {0}%", location.optInt("battery_percent")))
    }

    /** A newer place: the map and its line change, the rest of the page stays as it is. */
    private fun moved(location: JSONObject) {
        placeShownAt = location.optString("recorded_at")
        addToTrail(location)
        placeSurface?.let { drawPlace(it, location) }
        placeLine?.text = placeWords(location)
        placeStatus?.text = tr("Jonli: bola telefoni joyini har 10 soniyada yuboryapti.")
    }

    private fun load() {
        work({
            val info = Api.call(this, "GET", "children/$child/")
            if (!info.ok) return@work Data(null, JSONArray(), null, null, null, null, info)
            // Every part or none. With one answer missing the page used to say what is not true:
            // "Kunlik limit: cheklovsiz" without the rule (and its button then set 2 hours over the
            // real limit), "Telefon ulanmagan" without the phones.
            val parts = ArrayList<Reply>()
            for (path in listOf("devices", "screen-rule", "usage", "location", "day")) {
                val reply = Api.call(this, "GET", "children/$child/$path/")
                if (!reply.ok) return@work Data(null, JSONArray(), null, null, null, null, reply)
                parts.add(reply)
            }
            Data(
                info.obj,
                parts[0].arr,
                parts[1].obj,
                parts[2].obj,
                parts[3].obj?.optJSONObject("location"),
                parts[4].obj,
                null,
                Api.call(this, "GET", "families/$family/health/").obj?.optJSONArray("people")?.let { people ->
                    (0 until people.length()).map { people.getJSONObject(it) }.firstOrNull { it.optString("kind") == "child" && it.optString("id") == child }
                },
                Api.call(this, "GET", "children/$child/diary/").takeIf { it.ok }?.obj,
            )
        }) { show(it) }
    }

    /**
     * Sogʻlom hayot of this child: today's steps, run and calories, the morning exercises (exercise
     * tasks) with what the camera counted, the week, the days' history and today's routes on the
     * map (0.10), and what the parent sets: goals, weight and height (for the calories).
     */
    private fun health(person: JSONObject?, tasks: JSONArray, name: String, info: JSONObject?): android.view.View {
        val card = Ui.card(this, radiusDp = 20)
        card.addView(Ui.label(this, tr("Sogʻlom hayot: bugun"), 18f, heading = true))
        card.addView(Ui.gap(this, 10))
        val tiles = android.widget.LinearLayout(this).apply { orientation = android.widget.LinearLayout.HORIZONTAL }
        fun tile(label: String, value: String, under: String): android.view.View {
            val box = Ui.card(this, R.color.teal_tint, 14)
            box.setPadding(Ui.dp(this, 14), Ui.dp(this, 12), Ui.dp(this, 14), Ui.dp(this, 12))
            box.addView(text(label, 13f, R.color.text, 600))
            box.addView(Ui.label(this, value, 20f, heading = true))
            box.addView(text(under, 12f, R.color.text))
            return box
        }
        val steps = person?.optInt("steps_today") ?: 0
        val stepsGoal = person?.optInt("steps_goal") ?: 6000
        val run = person?.optInt("run_m_today") ?: 0
        val runGoal = person?.optInt("run_goal_m") ?: 2000
        tiles.addView(tile(tr("Qadam"), uz.famillyapp.health.Format.number(steps), tr("{0} dan", uz.famillyapp.health.Format.number(stepsGoal))),
            android.widget.LinearLayout.LayoutParams(0, android.widget.LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        tiles.addView(android.view.View(this), android.widget.LinearLayout.LayoutParams(Ui.dp(this, 10), 1))
        tiles.addView(tile(tr("Yugurish"), tr("{0} km", uz.famillyapp.health.Format.km(run.toDouble())), tr("{0} km dan", uz.famillyapp.health.Format.km(runGoal.toDouble()))),
            android.widget.LinearLayout.LayoutParams(0, android.widget.LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        card.addView(tiles)
        if (person != null) {
            card.addView(Ui.gap(this, 10))
            val burnt = Ui.card(this, R.color.saffron_tint, 14)
            burnt.setPadding(Ui.dp(this, 14), Ui.dp(this, 12), Ui.dp(this, 14), Ui.dp(this, 12))
            burnt.addView(text(tr("Bugun sarfladi: {0} kkal", uz.famillyapp.health.Format.number(person.optInt("kcal_today"))), 16f, R.color.saffron_text, 700))
            burnt.addView(text(
                tr("Yurdi {0} km · hafta {1} kkal", uz.famillyapp.health.Format.km(person.optInt("walk_m_today").toDouble()), uz.famillyapp.health.Format.number(person.optInt("kcal_week"))) +
                    if (person.optBoolean("body_known", true)) "" else tr(" · taxminan, yoshga koʻra"),
                13f, R.color.text))
            card.addView(burnt)
        }
        card.addView(Ui.gap(this, 10))
        val ways = android.widget.LinearLayout(this).apply { orientation = android.widget.LinearLayout.HORIZONTAL }
        ways.addView(Ui.button(this, tr("Bugungi yoʻl"), primary = false) {
            uz.famillyapp.health.DayActivity.open(this, uz.famillyapp.health.HealthSync.PARENT, child, "", name, family)
        }, android.widget.LinearLayout.LayoutParams(0, android.widget.LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        ways.addView(android.view.View(this), android.widget.LinearLayout.LayoutParams(Ui.dp(this, 8), 1))
        ways.addView(Ui.button(this, tr("Kunlar tarixi"), primary = false) {
            uz.famillyapp.health.HistoryActivity.open(this, uz.famillyapp.health.HealthSync.PARENT, child, name, family)
        }, android.widget.LinearLayout.LayoutParams(0, android.widget.LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        card.addView(ways)

        // The morning exercises: the exercise tasks of today, with what the phone counted.
        val exercises = (0 until tasks.length()).map { tasks.getJSONObject(it) }.filter { it.optString("exercise").isNotEmpty() }
        val counted = person?.optJSONArray("workouts_today") ?: JSONArray()
        card.addView(Ui.gap(this, 14))
        val done = exercises.count { it.optJSONObject("submission") != null }
        card.addView(text(tr("Ertalabki mashqlar") + if (exercises.isNotEmpty()) " · $done / ${exercises.size}" else "", 15f, weight = 700))
        if (exercises.isEmpty()) card.addView(text(tr("Mashq berilmagan. Bola telefonining kamerasi adjimaniya, oʻtirib-turish va boshqalarni koʻrib sanaydi."), 14f, R.color.text_second))
        for (task in exercises) {
            val code = task.optString("exercise")
            val exercise = uz.famillyapp.health.Exercises.byCode(code)
            val best = (0 until counted.length()).map { counted.getJSONObject(it) }.filter { it.optString("kind") == code }
                .maxOfOrNull { if (code == "plank") it.optInt("seconds") else it.optInt("count") }
            val target = task.optInt("exercise_target")
            val status = task.optJSONObject("submission")?.optString("status")
            val line = when {
                status == "approved" -> tr("{0} / {1} · tasdiqlangan", target, target)
                status == "pending" -> tr("{0} / {1} · tekshirish kutmoqda", best ?: target, target)
                best != null -> "$best / $target"
                else -> tr("hali yoʻq")
            }
            val row = android.widget.LinearLayout(this).apply {
                orientation = android.widget.LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = Ui.dp(this@ChildActivity, 40)
            }
            row.addView(text(task.optString("title").ifEmpty { exercise?.name.orEmpty() }, 15f, weight = 600),
                android.widget.LinearLayout.LayoutParams(0, android.widget.LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            row.addView(text(line, 14f, if (status == "approved") R.color.teal else R.color.text_second, 600))
            card.addView(row)
        }
        // Exercises done without a task (practice) are shown too: the parent sees the effort.
        val free = (0 until counted.length()).map { counted.getJSONObject(it) }.filter { it.optString("kind") !in setOf("run", "walk") && it.isNull("task") }
        for (workout in free) {
            val exercise = uz.famillyapp.health.Exercises.byCode(workout.optString("kind")) ?: continue
            val amount = if (exercise.timed) workout.optInt("seconds") else workout.optInt("count")
            card.addView(text(tr("{0}: {1} {2} (oʻzi)", exercise.name, amount, exercise.unit), 14f, R.color.text_second))
        }

        person?.optJSONArray("week")?.let { week ->
            card.addView(Ui.gap(this, 14))
            card.addView(text(tr("Shu hafta qadamlar"), 15f, weight = 700))
            card.addView(Ui.gap(this, 8))
            card.addView(uz.famillyapp.health.Bars.week(this, (0 until week.length()).map { week.getJSONObject(it) }.map { "" to it.optInt("steps") }))
        }
        if (parent) {
            card.addView(Ui.gap(this, 14))
            card.addView(Ui.button(this, tr("Mashq berish")) {
                open(TaskActivity::class.java, "child" to child, "family" to family, "name" to name, "exercise" to "pushup")
            })
            card.addView(Ui.gap(this, 8))
            val weight = info?.optInt("weight_kg")?.takeIf { info.has("weight_kg") && !info.isNull("weight_kg") }
            val height = info?.optInt("height_cm")?.takeIf { info.has("height_cm") && !info.isNull("height_cm") }
            card.addView(Ui.gap(this, 4))
            card.addView(text(
                if (weight != null && height != null) tr("Vazn {0} kg, boʻy {1} sm: kaloriya va yurilgan masofa shu bilan hisoblanadi.", weight, height)
                else tr("Vazn va boʻyni yuqorida, «Bola haqida»da kiriting: hozir kaloriya yoshga koʻra taxminan hisoblanadi."),
                13f, R.color.text_second))
            card.addView(Ui.gap(this, 8))
            card.addView(choices(listOf("steps" to tr("Qadam maqsadi"), "run" to tr("Yugurish maqsadi")), "") { which ->
                if (which == "steps") {
                    ask(tr("Kunlik qadam maqsadi"), "6000", tr("Saqlash"), Kind.NUMBER, stepsGoal.toString()) { value ->
                        val goal = value.toIntOrNull()?.coerceIn(500, 50_000) ?: return@ask
                        call("PATCH", "children/$child/", JSONObject().put("steps_goal", goal)) { reply -> if (!failed(reply)) load() }
                    }
                } else {
                    ask(tr("Kunlik yugurish maqsadi, metr"), "2000", tr("Saqlash"), Kind.NUMBER, runGoal.toString()) { value ->
                        val goal = value.toIntOrNull()?.coerceIn(100, 42_195) ?: return@ask
                        call("PATCH", "children/$child/", JSONObject().put("run_goal_m", goal)) { reply -> if (!failed(reply)) load() }
                    }
                }
            })
        }
        page.addView(card)
        gap(12)
        return card
    }

    /**
     * Bola haqida: the name, the age, the height and the weight, kept in one place. The age decides
     * which games come first and how hard they start, the class the video lessons are for and, with
     * the height and the weight, the calories and the distance walked.
     */
    private fun profile(info: JSONObject, name: String) {
        val year = info.optInt("birth_year").takeIf { info.has("birth_year") && !info.isNull("birth_year") && it > 0 }
        val age = year?.let { java.util.Calendar.getInstance().get(java.util.Calendar.YEAR) - it }
        val weight = info.optInt("weight_kg").takeIf { info.has("weight_kg") && !info.isNull("weight_kg") }
        val height = info.optInt("height_cm").takeIf { info.has("height_cm") && !info.isNull("height_cm") }
        groupTitle(tr("Bola haqida"))
        val box = group()
        fun patch(body: JSONObject) = call("PATCH", "children/$child/", body) { reply -> if (!failed(reply)) load() }
        box.addView(line(R.drawable.ic_person, R.color.brand_tint, tr("Ismi"), value = name, onTap = if (parent) ({
            ask(tr("Bolaning ismi"), tr("Ism"), tr("Saqlash"), Kind.NAME, name, max = 60) { value ->
                if (value.isNotEmpty() && value != name) patch(JSONObject().put("name", value.take(60)))
            }
        }) else null))
        box.addView(line(R.drawable.ic_star, if (age == null) R.color.rose_tint else R.color.teal_tint, tr("Yoshi"),
            hint = if (age == null) tr("Kiritilmagan: oʻyinlar va darslar yoshga moslanmaydi") else tr("Oʻyinlar, video darslar va kaloriya shu yoshga moslanadi"),
            value = age?.let { tr("{0} yosh", it) } ?: "", onTap = if (parent) ({ pickAge(name, age) }) else null))
        box.addView(line(R.drawable.ic_run, R.color.saffron_tint, tr("Boʻyi"), hint = tr("Yurilgan masofa va kaloriya uchun"),
            value = height?.let { tr("{0} sm", it) } ?: tr("Kiritilmagan"), onTap = if (parent) ({
                ask(tr("{0} boʻyi, sm", name), "138", tr("Saqlash"), Kind.NUMBER, height?.toString().orEmpty()) { text ->
                    val cm = text.toIntOrNull()?.takeIf { it in 50..230 } ?: return@ask notice(tr("Boʻy 50 dan 230 sm gacha boʻlsin."), error = true)
                    patch(JSONObject().put("height_cm", cm))
                }
            }) else null))
        box.addView(line(R.drawable.ic_heart, R.color.rose_tint, tr("Vazni"), hint = tr("Kaloriya hisobi uchun"),
            value = weight?.let { tr("{0} kg", it) } ?: tr("Kiritilmagan"), last = true, onTap = if (parent) ({
                ask(tr("{0} vazni, kg", name), "32", tr("Saqlash"), Kind.NUMBER, weight?.toString().orEmpty()) { text ->
                    val kg = text.toIntOrNull()?.takeIf { it in 5..200 } ?: return@ask notice(tr("Vazn 5 dan 200 kg gacha boʻlsin."), error = true)
                    patch(JSONObject().put("weight_kg", kg))
                }
            }) else null))
        page.addView(box)
        gap(16)
    }

    /** The age as a birth year (this year less the age), as the server keeps it. */
    private fun pickAge(name: String, age: Int?) {
        val ages = (3..17).toList()
        android.app.AlertDialog.Builder(this)
            .setTitle(tr("{0} necha yoshda?", name))
            .setSingleChoiceItems(ages.map { tr("{0} yosh", it) }.toTypedArray(), ages.indexOf(age)) { dialog, which ->
                dialog.dismiss()
                val year = java.util.Calendar.getInstance().get(java.util.Calendar.YEAR) - ages[which]
                call("PATCH", "children/$child/", JSONObject().put("birth_year", year)) { reply -> if (!failed(reply)) load() }
            }
            .setNegativeButton(tr("Bekor qilish"), null)
            .show()
    }

    // --- The page: an overview first, every other part one tap away in the side menu -------------

    /** The last answers, so a section of the side menu opens at once, without asking the server again. */
    private var last: Data? = null

    private val menu by lazy { SideMenu(this) }

    /** Opens [part] of this child's page (HOME, PLACE, TIME, TASKS, HEALTH, ABOUT) from the top. */
    private fun go(part: String) {
        if (part == section) return
        section = part
        val data = last
        if (data == null) {
            load()
            return
        }
        show(data)
        (page.parent as? android.widget.ScrollView)?.scrollTo(0, 0)
    }

    /** Back: the menu closes, a section goes back to the overview, the overview closes the page. */
    private fun back() {
        when {
            menu.isOpen -> menu.close()
            section != HOME -> go(HOME)
            else -> finish()
        }
    }

    @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
    override fun onBackPressed() = back()

    private fun sectionName(part: String): String = when (part) {
        PLACE -> tr("Joylashuv")
        TIME -> tr("Ekran vaqti")
        TASKS -> tr("Vazifalar")
        HEALTH -> tr("Sogʻlik")
        ABOUT -> tr("Bola haqida va telefon")
        else -> tr("Umumiy koʻrinish")
    }

    /** The top of every part: the menu button at the left, the name, the way back at the right. */
    private fun header(name: String) {
        val row = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        fun button(icon: Int, words: String, onTap: () -> Unit) = android.widget.ImageView(this).apply {
            setImageResource(icon)
            imageTintList = android.content.res.ColorStateList.valueOf(getColor(R.color.text))
            scaleType = android.widget.ImageView.ScaleType.CENTER
            background = Ui.rounded(this@ChildActivity, R.color.card, 16)
            contentDescription = words
            Ui.tap(this, 16) { onTap() }
        }
        row.addView(button(R.drawable.ic_menu, tr("Menyu: {0}ning boʻlimlari", name)) { openMenu() },
            android.widget.LinearLayout.LayoutParams(Ui.dp(this, 44), Ui.dp(this, 44)))
        val words = android.widget.LinearLayout(this).apply { orientation = android.widget.LinearLayout.VERTICAL }
        if (section == HOME) {
            words.addView(Ui.label(this, name, 22f, heading = true))
        } else {
            words.addView(text(name, 13f, R.color.text_second, 600))
            words.addView(Ui.label(this, sectionName(section), 20f, heading = true))
        }
        row.addView(words, android.widget.LinearLayout.LayoutParams(0, android.widget.LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
            leftMargin = Ui.dp(this@ChildActivity, 12)
            rightMargin = Ui.dp(this@ChildActivity, 12)
        })
        if (section == HOME) {
            row.addView(button(R.drawable.ic_back, tr("Orqaga")) { finish() }, android.widget.LinearLayout.LayoutParams(Ui.dp(this, 44), Ui.dp(this, 44)))
        } else {
            row.addView(button(R.drawable.ic_home, tr("Umumiy koʻrinishga qaytish")) { go(HOME) }, android.widget.LinearLayout.LayoutParams(Ui.dp(this, 44), Ui.dp(this, 44)))
        }
        page.addView(row)
        gap(16)
    }

    /** The side menu: this child's parts, grouped, the one on the screen marked. */
    private fun openMenu() {
        val data = last ?: return
        val info = data.child ?: return
        val name = info.optString("name")
        val role = "parent" to if (parent) "1" else "0"
        fun screen(target: Class<*>) = open(target, "child" to child, "name" to name, role)
        val column = android.widget.LinearLayout(this).apply { orientation = android.widget.LinearLayout.VERTICAL }
        val top = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(Ui.dp(this@ChildActivity, 6), 0, 0, Ui.dp(this@ChildActivity, 8))
        }
        top.addView(avatar(name, R.color.saffron_tint, 48))
        val who = android.widget.LinearLayout(this).apply { orientation = android.widget.LinearLayout.VERTICAL }
        who.addView(Ui.label(this, name, 19f, heading = true))
        ageOf(info)?.let { who.addView(text(tr("{0} yosh", it), 13f, R.color.text_second)) }
        top.addView(who, android.widget.LinearLayout.LayoutParams(0, android.widget.LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
            leftMargin = Ui.dp(this@ChildActivity, 12)
        })
        column.addView(top)
        fun inPage(icon: Int, tint: Int, target: String) = column.addView(menu.item(icon, tint, sectionName(target), current = section == target) { go(target) })
        fun outside(icon: Int, tint: Int, words: String, onTap: () -> Unit) = column.addView(menu.item(icon, tint, words) { onTap() })

        column.addView(menu.caption(tr("Kuzatish")))
        inPage(R.drawable.ic_home, R.color.brand_tint, HOME)
        inPage(R.drawable.ic_place, R.color.teal_tint, PLACE)
        inPage(R.drawable.ic_time, R.color.brand_tint, TIME)
        outside(R.drawable.ic_shield, R.color.teal_tint, tr("Xavfsiz zonalar")) {
            open(ZonesActivity::class.java, "family" to family, role, "plan" to intent.getStringExtra("plan").orEmpty())
        }

        column.addView(menu.caption(tr("Kundalik hayot")))
        inPage(R.drawable.ic_tasks, R.color.saffron_tint, TASKS)
        outside(R.drawable.ic_gift, R.color.saffron_tint, tr("Ball va sovgʻalar")) { screen(RewardsActivity::class.java) }
        inPage(R.drawable.ic_heart, R.color.rose_tint, HEALTH)
        outside(R.drawable.ic_pill, R.color.rose_tint, tr("Dori va shifokor")) { screen(CareActivity::class.java) }

        column.addView(menu.caption(tr("Oʻqish")))
        outside(R.drawable.ic_doc, R.color.teal_tint, tr("Fanlar va baholar")) { screen(DiaryReportActivity::class.java) }
        outside(R.drawable.ic_school, R.color.violet_tint, tr("Bogʻcha va maktab: oʻqituvchiga xabar")) { screen(uz.famillyapp.kinder.KinderActivity::class.java) }
        outside(R.drawable.ic_puzzle, R.color.violet_tint, tr("Aql oʻyinlari")) { screen(GamesReportActivity::class.java) }
        outside(R.drawable.ic_book, R.color.brand_tint, tr("Soʻz yodlash")) { screen(WordsReportActivity::class.java) }
        outside(R.drawable.ic_language, R.color.violet_tint, tr("Tillar")) { screen(LanguagesReportActivity::class.java) }

        column.addView(menu.caption(tr("Telefon va qoidalar")))
        outside(R.drawable.ic_apps, R.color.brand_tint, tr("Ilovalar")) { screen(AppsActivity::class.java) }
        outside(R.drawable.ic_globe, R.color.teal_tint, tr("Saytlar va YouTube")) { screen(InternetActivity::class.java) }
        inPage(R.drawable.ic_person, R.color.saffron_tint, ABOUT)
        menu.open(column)
    }

    private fun ageOf(info: JSONObject): Int? =
        info.optInt("birth_year").takeIf { info.has("birth_year") && !info.isNull("birth_year") && it > 0 }
            ?.let { java.util.Calendar.getInstance().get(java.util.Calendar.YEAR) - it }

    private fun show(view: Data) {
        if (view.problem != null) {
            if (view.problem.status == 404) {
                finishWith(tr("Bu bola oʻchirilgan"))
            } else if (!drawn) {
                trouble(tr("Bola"), view.problem) { load() }
            } else {
                toast(Texts.problem(view.problem))
            }
            return
        }
        val info = view.child ?: return
        last = view
        val name = info.optString("name")
        clear()
        drawn = true
        header(name)
        // Only the part on the screen keeps a map: the others let theirs go.
        if (section != HOME && section != PLACE) {
            maps.destroy()
            placeSurface = null
            placeLine = null
            placeStatus = null
        }
        when (section) {
            PLACE -> placePart(view, name)
            TIME -> timePart(view)
            TASKS -> tasksPart(view, name, info)
            HEALTH -> {
                health(view.health, view.day?.optJSONArray("tasks") ?: JSONArray(), name, view.child)
                val more = group()
                more.addView(line(R.drawable.ic_pill, R.color.rose_tint, tr("Dori va shifokor"), hint = tr("Dori jadvali, shifokor va emlash eslatmalari"), last = true) {
                    open(CareActivity::class.java, "child" to child, "name" to name, "parent" to if (parent) "1" else "0")
                })
                page.addView(more)
            }
            ABOUT -> aboutPart(view, info, name)
            else -> overview(view, info, name)
        }
    }

    /**
     * The overview: who, where now, today's screen time, tasks, points and steps, the subjects, and
     * what waits for the parent (a phone to connect or approve). Each block opens its part.
     */
    private fun overview(view: Data, info: JSONObject, name: String) {
        // --- Who, and the phone ---
        val devices = (0 until view.devices.length()).map { view.devices.getJSONObject(it) }
        val active = devices.filter { it.optString("status") == "active" }
        val waiting = devices.count { it.optString("status") == "pending" }
        val rule = view.rule
        val lockedUntil = rule?.optString("locked_until").orEmpty()
        val locked = lockedUntil.isNotEmpty() && lockedUntil != "null" && isFuture(lockedUntil)
        val who = Ui.card(this, radiusDp = 20)
        val head = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        head.addView(avatar(name, R.color.saffron_tint, 52))
        val words = android.widget.LinearLayout(this).apply { orientation = android.widget.LinearLayout.VERTICAL }
        words.addView(text(listOfNotNull(ageOf(info)?.let { tr("{0} yosh", it) }, tr("{0} ball", info.optInt("points_balance"))).joinToString(" · "), 15f, weight = 600))
        val seen = active.mapNotNull { it.optString("last_seen_at").takeIf { at -> at.isNotEmpty() && at != "null" } }.maxOrNull()
        words.addView(text(when {
            active.isEmpty() -> tr("Telefon ulanmagan")
            seen != null -> tr("Telefon: {0}", Texts.ago(seen))
            else -> tr("Telefon ulangan")
        }, 14f, R.color.text_second))
        if (locked) words.addView(text(tr("Telefon {0} gacha qulflangan", Texts.time(lockedUntil)), 14f, R.color.danger, 700))
        head.addView(words, android.widget.LinearLayout.LayoutParams(0, android.widget.LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
            leftMargin = Ui.dp(this@ChildActivity, 14)
        })
        head.addView(Ui.chevron(this))
        who.addView(head)
        Ui.tap(who, 20) { go(ABOUT) }
        page.addView(who)
        gap(12)

        // What waits for the parent comes before the rest.
        if (parent && waiting > 0) {
            val card = Ui.card(this, R.color.saffron_tint)
            card.addView(text(tr("Telefon tasdiqlashingizni kutmoqda"), 17f, weight = 700))
            card.addView(text(tr("Bola telefonida kod yozilgan. Tasdiqlamaguningizcha u oila haqida hech narsa koʻrmaydi."), 14f, R.color.text_second))
            card.addView(Ui.gap(this, 12))
            card.addView(Ui.button(this, tr("Koʻrish va tasdiqlash")) { open(PairActivity::class.java, "child" to child, "name" to name) })
            page.addView(card)
            gap(12)
        } else if (parent && active.isEmpty()) {
            val none = Ui.card(this)
            none.addView(text(tr("Telefon ulanmagan"), 17f, weight = 700))
            none.addView(text(tr("Bola telefoniga Birga ilovasini oʻrnating, «Bolaniki»ni tanlang va shu yerda kod oling."), 14f, R.color.text_second))
            none.addView(Ui.gap(this, 12))
            none.addView(Ui.button(this, tr("Telefon ulash")) { open(PairActivity::class.java, "child" to child, "name" to name) })
            page.addView(none)
            gap(12)
        }

        // --- Where now: the map, small; the exact place and the day's way in Joylashuv ---
        placeCard(view, name, mapDp = 170, full = false)

        // --- Today in four numbers, each one tap from its part ---
        val usage = view.usage
        val used = usage?.optInt("total_seconds") ?: 0
        val limit = if (rule == null || rule.isNull("daily_limit_minutes")) null else rule.optInt("daily_limit_minutes")
        val tasks = view.day?.optJSONArray("tasks") ?: JSONArray()
        val all = (0 until tasks.length()).map { tasks.getJSONObject(it) }
        val done = all.count { it.optJSONObject("submission")?.optString("status") == "approved" }
        val checking = all.count { it.optJSONObject("submission")?.optString("status") == "pending" }
        val steps = view.health?.optInt("steps_today") ?: 0
        val stepsGoal = view.health?.optInt("steps_goal") ?: 6000
        page.addView(Ui.pair(this,
            stat(R.drawable.ic_time, R.color.brand_tint, tr("Ekran vaqti"), Texts.hm(used),
                when {
                    locked -> tr("qulflangan")
                    limit == null -> tr("limitsiz")
                    used >= limit * 60 -> tr("bugungi vaqt tugadi")
                    else -> tr("{0} dan", Texts.hm(limit * 60))
                }) { go(TIME) },
            stat(R.drawable.ic_tasks, R.color.saffron_tint, tr("Vazifalar"), if (all.isEmpty()) "0" else "$done/${all.size}",
                when {
                    all.isEmpty() -> tr("bugun vazifa yoʻq")
                    checking > 0 -> tr("{0} ta tekshiruvda", checking)
                    else -> tr("bugun bajarildi")
                }) { go(TASKS) },
            10))
        gap(10)
        page.addView(Ui.pair(this,
            stat(R.drawable.ic_walk, R.color.teal_tint, tr("Qadam"), uz.famillyapp.health.Format.number(steps),
                tr("{0} dan", uz.famillyapp.health.Format.number(stepsGoal))) { go(HEALTH) },
            stat(R.drawable.ic_gift, R.color.saffron_tint, tr("Ball"), info.optInt("points_balance").toString(), tr("sovgʻalarga")) {
                open(RewardsActivity::class.java, "child" to child, "name" to name, "parent" to if (parent) "1" else "0")
            },
            10))
        gap(14)

        // --- The subjects and their marks ---
        val subjects = view.diary?.optJSONArray("subjects") ?: JSONArray()
        val school = Ui.card(this, radiusDp = 20)
        val schoolHead = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        schoolHead.addView(text(tr("Fanlar va baholar"), 16f, weight = 700), android.widget.LinearLayout.LayoutParams(0, android.widget.LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        schoolHead.addView(Ui.chevron(this))
        school.addView(schoolHead)
        if (subjects.length() == 0) {
            school.addView(text(if (parent) tr("Fanlarni roʻyxatdan tanlang va har biriga baho qoʻying: zaif fanlarga koʻproq video dars va oʻyin chiqadi.") else tr("Hali fan qoʻshilmagan."), 14f, R.color.text_second))
        } else {
            for (i in 0 until minOf(subjects.length(), 5)) {
                val subject = subjects.getJSONObject(i)
                val mark = if (subject.isNull("mark") || !subject.has("mark")) null else subject.optInt("mark")
                val average = if (subject.isNull("average")) null else subject.optDouble("average")
                val value = mark?.toString() ?: average?.let { uz.famillyapp.child.Diary.averageText(it) } ?: tr("baho yoʻq")
                val row = android.widget.LinearLayout(this).apply {
                    orientation = android.widget.LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    minimumHeight = Ui.dp(this@ChildActivity, 34)
                }
                row.addView(text(subject.optString("name"), 15f), android.widget.LinearLayout.LayoutParams(0, android.widget.LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                row.addView(text(value, 15f, if (mark == null && average == null) R.color.text_second else R.color.text, 700))
                school.addView(row)
            }
            if (subjects.length() > 5) school.addView(text(tr("yana {0} ta fan", subjects.length() - 5), 13f, R.color.text_second))
        }
        Ui.tap(school, 20) { open(DiaryReportActivity::class.java, "child" to child, "name" to name, "parent" to if (parent) "1" else "0") }
        page.addView(school)
        gap(14)

        if (parent) {
            page.addView(Ui.button(this, tr("Vazifa berish")) { open(TaskActivity::class.java, "child" to child, "family" to family, "name" to name) })
            gap(10)
        }
        page.addView(text(tr("Boshqa boʻlimlar (sogʻlik, oʻqituvchiga xabar, ilovalar, saytlar, oʻyinlar) chap tepadagi menyuda."), 13f, R.color.text_second).apply {
            gravity = Gravity.CENTER
            Ui.tap(this, 12) { openMenu() }
        })
    }

    /** One number of the overview: an icon, a name, the number big and a line under it. */
    private fun stat(icon: Int, tint: Int, name: String, value: String, under: String, onTap: () -> Unit): android.view.View {
        val card = Ui.card(this, radiusDp = 18)
        card.setPadding(Ui.dp(this, 14), Ui.dp(this, 12), Ui.dp(this, 14), Ui.dp(this, 12))
        val top = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        top.addView(iconBox(icon, tint, 30))
        top.addView(text(name, 13f, R.color.text_second, 600), android.widget.LinearLayout.LayoutParams(0, android.widget.LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
            leftMargin = Ui.dp(this@ChildActivity, 8)
        })
        card.addView(top)
        card.addView(Ui.gap(this, 6))
        card.addView(Ui.label(this, value, 24f, heading = true))
        card.addView(text(under, 13f, R.color.text_second))
        card.contentDescription = "$name: $value, $under"
        Ui.tap(card, 18) { onTap() }
        return card
    }

    /**
     * Where the child is: the last place on the map with the way since the page opened. [full]
     * (Joylashuv): a bigger map, the map app, the day's way and how the live place works.
     */
    private fun placeCard(view: Data, name: String, mapDp: Int, full: Boolean) {
        val place = Ui.card(this, radiusDp = 20)
        val location = view.location
        if (location == null) {
            maps.destroy()
            place.addView(text(tr("Joylashuv hali kelmagan"), 16f, weight = 700))
            place.addView(text(tr("Bola telefonida joylashuvga «har doim» ruxsati berilsa, har 10 daqiqada keladi, siz shu sahifani ochganingizda esa har 10 soniyada."), 14f, R.color.text_second))
        } else {
            val lat = location.optDouble("latitude")
            val lon = location.optDouble("longitude")
            place.addView(text(if (location.optBoolean("is_sos")) tr("SOS paytidagi joy") else tr("Hozir qayerda"), 16f, weight = 700))
            val address = text(addresses[addressKey(lat, lon)] ?: tr("Manzil aniqlanmoqda…"), 15f, R.color.text, 600)
            place.addView(address)
            findAddress(lat, lon, address)
            placeLine = text(placeWords(location), 14f, R.color.text_second)
            place.addView(placeLine)
            place.addView(Ui.gap(this, 10))
            // The place with a ring for how far off it may be, or the way the child went since the
            // page opened; a tap opens Joylashuv (on the overview) or the day's route.
            val surface = maps.make(lite = true)
            placeSurface = surface
            addToTrail(location)
            drawPlace(surface, location)
            val holder = android.widget.FrameLayout(this).apply {
                background = Ui.rounded(this@ChildActivity, R.color.map_ground, 20)
                clipToOutline = true
                contentDescription = tr("Xaritada: {0}", name)
                addView(surface.view, android.widget.FrameLayout.LayoutParams(android.widget.FrameLayout.LayoutParams.MATCH_PARENT, android.widget.FrameLayout.LayoutParams.MATCH_PARENT))
            }
            Ui.tap(holder, 20) {
                if (full) open(RouteActivity::class.java, "child" to child, "name" to name, "family" to family) else go(PLACE)
            }
            place.addView(holder, android.widget.LinearLayout.LayoutParams(android.widget.LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, mapDp)))
            if (full) {
                place.addView(Ui.gap(this, 10))
                place.addView(text(tr("Aniq joy: {0}, {1}", String.format(java.util.Locale.US, "%.5f", lat), String.format(java.util.Locale.US, "%.5f", lon)), 14f, R.color.text, 600))
                place.addView(Ui.gap(this, 10))
                place.addView(Ui.button(this, tr("Xarita ilovasida ochish (manzili bilan)"), primary = false) { showOnMap(lat, lon, name) })
            }
        }
        place.addView(Ui.gap(this, 8))
        val shownAt = location?.optString("recorded_at").orEmpty()
        placeShownAt = shownAt
        if (location == null) {
            placeSurface = null
            placeLine = null
        }
        if (liveFrom.isEmpty()) liveFrom = shownAt.ifEmpty { "-" }
        placeStatus = text(tr("Bola telefonidan hozirgi joyi soʻraldi…"), 13f, R.color.brand_text, 600)
        place.addView(placeStatus)
        if (full) {
            place.addView(Ui.gap(this, 8))
            place.addView(Ui.button(this, tr("Kun davomidagi yoʻl"), primary = false) {
                open(RouteActivity::class.java, "child" to child, "name" to name, "family" to family)
            })
            place.addView(Ui.gap(this, 8))
            place.addView(text(tr("Bu sahifa ochiq turganda bola telefoni joyini har 10 soniyada yuboradi, xaritada yurgan yoʻli chiziladi. Yopilgach, yana har 10 daqiqada."), 13f, R.color.text_second))
        } else if (location != null) {
            place.addView(Ui.gap(this, 8))
            place.addView(Ui.button(this, tr("Aniq joy va kun davomidagi yoʻl"), primary = false) { go(PLACE) })
        }
        page.addView(place)
        gap(12)
    }

    /** Addresses already found, by the place rounded to about 10 m: a redraw asks no one again. */
    private val addresses = HashMap<String, String>()

    private fun addressKey(lat: Double, lon: Double) = String.format(java.util.Locale.US, "%.4f,%.4f", lat, lon)

    /**
     * The street address of a place, from the phone's own geocoder (Android's, no key, no library),
     * into [into]. Without one, or without an answer, the coordinates stay.
     */
    private fun findAddress(lat: Double, lon: Double, into: android.widget.TextView) {
        val key = addressKey(lat, lon)
        if (addresses.containsKey(key)) return
        val fallback = tr("Manzil topilmadi: {0}", key.replace(",", ", "))
        if (!android.location.Geocoder.isPresent()) {
            into.text = fallback
            return
        }
        work({
            try {
                @Suppress("DEPRECATION")
                android.location.Geocoder(this, uz.famillyapp.Lang.locale(this)).getFromLocation(lat, lon, 1)
                    ?.firstOrNull()?.getAddressLine(0)
            } catch (e: Exception) {
                null
            }
        }) { found ->
            val words = found?.takeIf { it.isNotBlank() } ?: fallback
            if (found != null) addresses[key] = words
            into.text = words
        }
    }

    private fun placePart(view: Data, name: String) {
        placeCard(view, name, mapDp = 280, full = true)
        val more = group()
        more.addView(line(R.drawable.ic_shield, R.color.teal_tint, tr("Xavfsiz zonalar"), hint = tr("Uy, maktab: kirib-chiqqanda xabar keladi"), last = true) {
            open(ZonesActivity::class.java, "family" to family, "parent" to if (parent) "1" else "0", "plan" to intent.getStringExtra("plan").orEmpty())
        })
        page.addView(more)
    }

    /** Ekran vaqti: today's time by app, the limit, the lock, the time for tasks, the apps and sites. */
    private fun timePart(view: Data) {
        val rule = view.rule
        val usage = view.usage
        val time = Ui.card(this, radiusDp = 20)
        time.addView(text(tr("Bugungi ekran vaqti"), 14f, R.color.text_second, 600))
        time.addView(Ui.label(this, Texts.minutes(usage?.optInt("total_seconds") ?: 0), 30f, heading = true))
        val apps = usage?.optJSONArray("apps") ?: JSONArray()
        for (i in 0 until minOf(apps.length(), 6)) {
            val app = apps.getJSONObject(i)
            val label = when (app.optString("package_name")) {
                "birga.web" -> tr("Birga: saytlar va videolar")
                "birga.games" -> tr("Birga: aql oʻyinlari")
                "birga.words" -> tr("Birga: soʻz yodlash")
                "birga.languages" -> tr("Birga: til darslari")
                else -> app.optString("label")
            }
            time.addView(text("${Texts.minutes(app.optInt("seconds"))}  $label", 14f, R.color.text_second))
        }
        time.addView(Ui.gap(this, 12))
        val limit = if (rule == null || rule.isNull("daily_limit_minutes")) null else rule.optInt("daily_limit_minutes")
        time.addView(text(if (limit == null) tr("Kunlik limit: cheklovsiz") else tr("Kunlik limit: {0}", Texts.minutes(limit * 60)), 16f, weight = 600))
        val lockedUntil = rule?.optString("locked_until").orEmpty()
        val locked = lockedUntil.isNotEmpty() && lockedUntil != "null" && isFuture(lockedUntil)
        if (locked) {
            time.addView(Ui.gap(this, 6))
            time.addView(text(tr("Telefon {0} gacha qulflangan", Texts.time(lockedUntil)), 15f, R.color.danger, 700))
        }
        val studyUntil = rule?.optString("study_until").orEmpty()
        if (studyUntil.isNotEmpty() && studyUntil != "null" && isFuture(studyUntil)) {
            val subject = rule?.optString("study_subject").orEmpty().takeIf { it != "null" }.orEmpty()
            time.addView(Ui.gap(this, 6))
            time.addView(text(tr("Dars vaqti: {0}, {1} gacha", subject.ifEmpty { tr("barcha darslar") }, Texts.time(studyUntil)), 15f, R.color.brand_text, 700))
        }
        if (parent) {
            time.addView(Ui.gap(this, 8))
            if (limit == null) {
                time.addView(Ui.button(this, tr("Kunlik limit qoʻyish: 2 soat"), primary = false) {
                    patchRule(JSONObject().put("daily_limit_minutes", 120))
                })
            } else {
                time.addView(choices(listOf("-15" to tr("−15 daq"), "+15" to tr("+15 daq"), "off" to tr("Cheklovsiz")), "") { pick ->
                    val next: Any = when (pick) {
                        "-15" -> (limit - 15).coerceAtLeast(0)
                        "+15" -> (limit + 15).coerceAtMost(1440)
                        else -> JSONObject.NULL
                    }
                    patchRule(JSONObject().put("daily_limit_minutes", next))
                })
            }
            time.addView(Ui.gap(this, 12))
            if (locked) {
                time.addView(Ui.button(this, tr("Qulfni ochish"), primary = false) { patchRule(JSONObject().put("locked_until", JSONObject.NULL)) })
            } else {
                time.addView(text(tr("Hozir qulflash"), 14f, R.color.text_second, 600))
                time.addView(Ui.gap(this, 6))
                time.addView(choices(listOf("30" to tr("30 daq"), "60" to tr("1 soat"), "120" to tr("2 soat")), "") { pick ->
                    val until = Api.now().plusSeconds(pick.toLong() * 60).toString()
                    patchRule(JSONObject().put("locked_until", until))
                })
            }
            time.addView(Ui.gap(this, 10))
            time.addView(text(tr("Qoidalar bola telefoniga 2 daqiqa ichida yetadi."), 13f, R.color.text_second))
        }
        page.addView(time)
        gap(12)

        // --- Screen time for tasks ---
        if (parent && rule != null) {
            val bonus = Ui.card(this)
            bonus.addView(text(tr("Vazifa uchun ekran vaqti"), 16f, weight = 700))
            bonus.addView(text(tr("Tasdiqlangan vazifaning bonus daqiqalari oʻsha kunning limitiga qoʻshiladi."), 14f, R.color.text_second))
            bonus.addView(Ui.gap(this, 10))
            val on = rule.optBoolean("task_bonus_enabled", true)
            bonus.addView(choices(listOf("on" to tr("Qoʻshilsin"), "off" to tr("Qoʻshilmasin")), if (on) "on" else "off") { pick ->
                if ((pick == "on") != on) patchRule(JSONObject().put("task_bonus_enabled", pick == "on"))
            })
            if (on) {
                bonus.addView(Ui.gap(this, 12))
                bonus.addView(text(tr("Kuniga koʻpi bilan"), 14f, R.color.text_second, 600))
                bonus.addView(Ui.gap(this, 6))
                val cap = rule.optInt("bonus_daily_cap_minutes", 60).toString()
                bonus.addView(choices(listOf("30" to tr("30 daq"), "60" to tr("1 soat"), "120" to tr("2 soat")), cap) { pick ->
                    if (pick != cap) patchRule(JSONObject().put("bonus_daily_cap_minutes", pick.toInt()))
                })
            }
            page.addView(bonus)
            gap(12)
        }
        val name = view.child?.optString("name").orEmpty()
        val role = "parent" to if (parent) "1" else "0"
        val more = group()
        more.addView(line(R.drawable.ic_apps, R.color.brand_tint, tr("Ilovalar"), hint = tr("Yopiq, doim ochiq va limitli ilovalar")) {
            open(AppsActivity::class.java, "child" to child, "name" to name, role)
        })
        more.addView(line(R.drawable.ic_globe, R.color.teal_tint, tr("Saytlar va YouTube"), hint = tr("Ruxsat berilgan saytlar va videolar, dars vaqti"), last = true) {
            open(InternetActivity::class.java, "child" to child, "name" to name, role)
        })
        page.addView(more)
    }

    /** Vazifalar: today's tasks with where each stands, a new task, points and rewards. */
    private fun tasksPart(view: Data, name: String, info: JSONObject) {
        val tasks = view.day?.optJSONArray("tasks") ?: JSONArray()
        if (tasks.length() == 0) page.addView(text(tr("Bugun vazifa yoʻq."), 15f, R.color.text_second))
        for (i in 0 until tasks.length()) {
            val task = tasks.getJSONObject(i)
            val submission = task.optJSONObject("submission")
            val (state, color) = when (submission?.optString("status")) {
                "pending" -> tr("Tekshirish kutmoqda") to R.color.brand_text
                "approved" -> tr("Tasdiqlangan · +{0} ball", submission.optInt("points_awarded")) to R.color.text_second
                "rejected" -> tr("Qaytarilgan") to R.color.danger
                else -> tr("Bajarilmagan") to R.color.text_second
            }
            val card = Ui.card(this)
            card.addView(text(task.optString("title"), 16f, weight = 600))
            card.addView(text(tr("+{0} ball · {1} · {2}", task.optInt("points"), Texts.repeat(task.optString("repeat")), state), 14f, color))
            page.addView(card)
            gap(8)
        }
        gap(4)
        if (parent) {
            page.addView(Ui.button(this, tr("Vazifa berish")) { open(TaskActivity::class.java, "child" to child, "family" to family, "name" to name) })
            gap(12)
        }
        val more = group()
        more.addView(line(R.drawable.ic_gift, R.color.saffron_tint, tr("Ball va sovgʻalar"), value = tr("{0} ball", info.optInt("points_balance")), last = true) {
            open(RewardsActivity::class.java, "child" to child, "name" to name, "parent" to if (parent) "1" else "0")
        })
        page.addView(more)
    }

    /** Bola haqida va telefon: the name, age, height and weight, the phones, and removing the child. */
    private fun aboutPart(view: Data, info: JSONObject, name: String) {
        profile(info, name)
        groupTitle(tr("Telefon"))
        val devices = (0 until view.devices.length()).map { view.devices.getJSONObject(it) }
        val active = devices.filter { it.optString("status") == "active" }
        val waiting = devices.count { it.optString("status") == "pending" }
        val room = phones
        for (device in active) {
            val card = Ui.card(this)
            val model = "${device.optString("manufacturer")} ${device.optString("model")}".trim().ifEmpty { tr("Android") }
            card.addView(text(model, 17f, weight = 700))
            card.addView(text(tr("Oxirgi aloqa: ") + Texts.ago(device.optString("last_seen_at")) + tr(" · ilova ") + device.optString("app_version"), 14f, R.color.text_second))
            if (parent) {
                card.addView(Ui.gap(this, 10))
                val id = device.optString("id")
                card.addView(Ui.button(this, tr("Telefonni uzish"), primary = false) {
                    confirm(tr("{0} uzilsinmi? Qoidalar bu telefonda ishlamay qoladi.", model), tr("Uzish")) {
                        call("DELETE", "devices/$id/") { reply -> if (!failed(reply)) load() }
                    }
                })
            }
            page.addView(card)
            gap(10)
        }
        if (active.isEmpty()) {
            val none = Ui.card(this)
            none.addView(text(tr("Telefon ulanmagan"), 17f, weight = 700))
            if (parent && waiting == 0) {
                none.addView(text(tr("Bola telefoniga Birga ilovasini oʻrnating, «Bolaniki»ni tanlang va shu yerda kod oling."), 14f, R.color.text_second))
                none.addView(Ui.gap(this, 12))
                none.addView(Ui.button(this, tr("Telefon ulash")) { open(PairActivity::class.java, "child" to child, "name" to name) })
            }
            page.addView(none)
            gap(10)
        }
        if (parent && waiting > 0) {
            val card = Ui.card(this, R.color.saffron_tint)
            card.addView(text(tr("Telefon tasdiqlashingizni kutmoqda"), 17f, weight = 700))
            card.addView(text(tr("Bola telefonida kod yozilgan. Tasdiqlamaguningizcha u oila haqida hech narsa koʻrmaydi."), 14f, R.color.text_second))
            card.addView(Ui.gap(this, 12))
            card.addView(Ui.button(this, tr("Koʻrish va tasdiqlash")) { open(PairActivity::class.java, "child" to child, "name" to name) })
            page.addView(card)
            gap(10)
        } else if (parent && active.isNotEmpty() && (room == null || active.size < room)) {
            page.addView(Ui.button(this, tr("Yana telefon ulash"), primary = false) { open(PairActivity::class.java, "child" to child, "name" to name) })
            gap(10)
        }
        if (!parent) return
        gap(20)
        page.addView(text(tr("Bolani oʻchirish"), 15f, R.color.danger, 600).apply {
            gravity = Gravity.CENTER
            minHeight = Ui.dp(this@ChildActivity, 44)
            Ui.tap(this, 12) {
                confirm(tr("{0} oʻchirilsinmi? Vazifalar, ball va telefon ulanishi ham oʻchadi.", name), tr("Oʻchirish")) {
                    call("DELETE", "children/$child/") { reply -> if (!failed(reply)) finishWith(tr("{0} oʻchirildi", name)) }
                }
            }
        })
    }

    private fun patchRule(body: JSONObject) {
        call("PATCH", "children/$child/screen-rule/", body) { reply -> if (!failed(reply)) load() }
    }

    private fun isFuture(text: String): Boolean = try {
        java.time.OffsetDateTime.parse(text).toInstant().isAfter(Api.now())
    } catch (e: Exception) {
        false
    }

    private fun showOnMap(lat: Double, lon: Double, label: String) {
        val point = "$lat,$lon"
        val geo = Intent(Intent.ACTION_VIEW, Uri.parse("geo:$point?q=$point(${Uri.encode(label)})"))
        try {
            startActivity(geo)
        } catch (e: Exception) {
            try {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://maps.google.com/?q=$point")))
            } catch (ignored: Exception) {
                toast(tr("Xarita ilovasi topilmadi"))
            }
        }
    }
}
