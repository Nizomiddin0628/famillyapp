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

    /** The part a tile of the home screen asked for ("time", "place"): the page opens scrolled to it, once. */
    private var show = ""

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
    )

    override fun onCreate(savedInstanceState: android.os.Bundle?) {
        super.onCreate(savedInstanceState)
        show = intent.getStringExtra("show").orEmpty()
        loading(tr("Bola"))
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

    private companion object {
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
                        at.isNotEmpty() && at != placeShownAt -> if (placeSurface != null) moved(location!!) else load()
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

    /** One of this child's parts: an icon and a name, two in a row under the phones. */
    private fun partTile(icon: Int, tint: Int, name: String, onTap: () -> Unit): android.view.View {
        val row = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = Ui.dp(this@ChildActivity, 60)
            background = Ui.rounded(this@ChildActivity, R.color.card, 16)
            setPadding(Ui.dp(this@ChildActivity, 12), Ui.dp(this@ChildActivity, 8), Ui.dp(this@ChildActivity, 10), Ui.dp(this@ChildActivity, 8))
            contentDescription = name
        }
        row.addView(iconBox(icon, tint, 36))
        row.addView(text(name, 14f, weight = 600), android.widget.LinearLayout.LayoutParams(0, android.widget.LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
            leftMargin = Ui.dp(this@ChildActivity, 10)
        })
        Ui.tap(row, 16) { onTap() }
        return row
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
            ask(tr("Bolaning ismi"), tr("Ism"), tr("Saqlash"), Kind.NAME, name) { value ->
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
        val name = info.optString("name")
        clear()
        title(name)
        drawn = true
        profile(info, name)

        // --- Phones: one on the free plan, up to three with Premium ---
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
            // The code was typed on a phone, but the parent left the pairing screen before approving it.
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
        gap(2)

        // --- This child's parts: all of them, two in a row, before the long cards. Until 0.12.1 they
        // were eight look-alike buttons at the very bottom of this page. ---
        val role = "parent" to if (parent) "1" else "0"
        fun part(screen: Class<*>) = open(screen, "child" to child, "name" to name, role)
        val parts = listOf(
            partTile(R.drawable.ic_gift, R.color.saffron_tint, tr("Ball va sovgʻalar · {0} ball", info.optInt("points_balance"))) { part(RewardsActivity::class.java) },
            partTile(R.drawable.ic_apps, R.color.brand_tint, tr("Ilovalar")) { part(AppsActivity::class.java) },
            partTile(R.drawable.ic_globe, R.color.teal_tint, tr("Saytlar va YouTube")) { part(InternetActivity::class.java) },
            partTile(R.drawable.ic_shield, R.color.teal_tint, tr("Xavfsiz zonalar")) {
                open(ZonesActivity::class.java, "family" to family, role, "plan" to intent.getStringExtra("plan").orEmpty())
            },
            partTile(R.drawable.ic_pill, R.color.rose_tint, tr("Dori va shifokor")) { part(CareActivity::class.java) },
            partTile(R.drawable.ic_school, R.color.violet_tint, tr("Bogʻcha va maktab")) { part(uz.famillyapp.kinder.KinderActivity::class.java) },
            partTile(R.drawable.ic_doc, R.color.teal_tint, tr("Kundalik")) { part(DiaryReportActivity::class.java) },
            partTile(R.drawable.ic_book, R.color.brand_tint, tr("Soʻz yodlash")) { part(WordsReportActivity::class.java) },
            partTile(R.drawable.ic_language, R.color.violet_tint, tr("Tillar")) { part(LanguagesReportActivity::class.java) },
            partTile(R.drawable.ic_puzzle, R.color.violet_tint, tr("Aql oʻyinlari")) { part(GamesReportActivity::class.java) },
        )
        for (pair in parts.chunked(2)) {
            page.addView(Ui.pair(this, pair[0], pair.getOrNull(1), 10))
            gap(10)
        }
        gap(4)

        // --- Screen time, limit and lock ---
        val rule = view.rule
        val usage = view.usage
        val time = Ui.card(this, radiusDp = 20)
        time.addView(text(tr("Bugungi ekran vaqti"), 14f, R.color.text_second, 600))
        time.addView(Ui.label(this, Texts.minutes(usage?.optInt("total_seconds") ?: 0), 30f, heading = true))
        val apps = usage?.optJSONArray("apps") ?: JSONArray()
        for (i in 0 until minOf(apps.length(), 4)) {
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
        if (show == "time") {
            show = ""
            time.post { (page.parent as? android.widget.ScrollView)?.smoothScrollTo(0, time.top - Ui.dp(this, 12)) }
        }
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

        // --- Location ---
        val place = Ui.card(this)
        val location = view.location
        if (location == null) {
            maps.destroy()
            place.addView(text(tr("Joylashuv hali kelmagan"), 16f, weight = 700))
            place.addView(text(tr("Bola telefonida joylashuvga «har doim» ruxsati berilsa, har 10 daqiqada keladi, siz shu sahifani ochganingizda esa har 10 soniyada."), 14f, R.color.text_second))
        } else {
            val lat = location.optDouble("latitude")
            val lon = location.optDouble("longitude")
            place.addView(text(if (location.optBoolean("is_sos")) tr("SOS paytidagi joy") else tr("Oxirgi joylashuv"), 16f, weight = 700))
            placeLine = text(placeWords(location), 14f, R.color.text_second)
            place.addView(placeLine)
            place.addView(Ui.gap(this, 10))
            // The place with a ring for how far off it may be, or the way the child went since the
            // page opened; a tap opens the day's route.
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
            Ui.tap(holder, 20) { open(RouteActivity::class.java, "child" to child, "name" to name, "family" to family) }
            place.addView(holder, android.widget.LinearLayout.LayoutParams(android.widget.LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 190)))
            place.addView(Ui.gap(this, 10))
            place.addView(Ui.button(this, tr("Xarita ilovasida ochish"), primary = false) { showOnMap(lat, lon, name) })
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
        place.addView(Ui.gap(this, 8))
        place.addView(Ui.button(this, tr("Kun davomidagi yoʻl"), primary = false) {
            open(RouteActivity::class.java, "child" to child, "name" to name, "family" to family)
        })
        place.addView(Ui.gap(this, 8))
        place.addView(text(tr("Bu sahifa ochiq turganda bola telefoni joyini har 10 soniyada yuboradi, xaritada yurgan yoʻli chiziladi. Yopilgach, yana har 10 daqiqada."), 13f, R.color.text_second))
        page.addView(place)
        gap(12)
        if (show == "place") {
            show = ""
            place.post { (page.parent as? android.widget.ScrollView)?.smoothScrollTo(0, place.top - Ui.dp(this, 12)) }
        }

        val healthCard = health(view.health, view.day?.optJSONArray("tasks") ?: JSONArray(), name, view.child)
        if (show == "health") {
            show = ""
            healthCard.post { (page.parent as? android.widget.ScrollView)?.smoothScrollTo(0, healthCard.top - Ui.dp(this, 12)) }
        }

        // --- Today's tasks ---
        section(tr("Bugungi vazifalar"))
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
