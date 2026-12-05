package uz.famillyapp.parent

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
        loading("Bola")
    }

    override fun onResume() {
        super.onResume()
        load()
    }

    override fun onPause() {
        waiter.removeCallbacks(checkPlace)
        super.onPause()
    }

    // --- "Hozir yangilash": the child's phone is asked where it is; the card waits for the answer ---

    private val waiter = android.os.Handler(android.os.Looper.getMainLooper())

    /** When the ask was made (elapsedRealtime); 0 = not waiting. */
    private var askedAt = 0L

    /** The time of the location on the card when the ask was made: a newer one is the answer. */
    private var askedOver = ""
    private var placeStatus: android.widget.TextView? = null
    private val checkPlace = Runnable { pollPlace() }

    private fun locateNow(shownAt: String) {
        if (askedAt != 0L) return
        askedAt = android.os.SystemClock.elapsedRealtime()
        askedOver = shownAt
        placeStatus?.text = "Soʻraldi. Bola telefoni joylashuvni odatda bir necha soniyada yuboradi; internet yoki push boʻlmasa, 2 daqiqagacha."
        call("POST", "children/$child/locate/") { reply ->
            if (failed(reply)) {
                askedAt = 0L
                placeStatus?.text = ""
                return@call
            }
            waiter.postDelayed(checkPlace, 5_000L)
        }
    }

    private fun pollPlace() {
        if (askedAt == 0L) return
        work({ Api.call(this, "GET", "children/$child/location/").obj?.optJSONObject("location") }) { location ->
            val at = location?.optString("recorded_at").orEmpty()
            if (at.isNotEmpty() && at != askedOver) {
                askedAt = 0L
                notice("Joylashuv yangilandi")
                load()
                return@work
            }
            if (android.os.SystemClock.elapsedRealtime() - askedAt > 3 * 60_000L) {
                askedAt = 0L
                placeStatus?.text = "Bola telefoni javob bermadi: u oʻchgan, internetsiz yoki joylashuv oʻchirilgan boʻlishi mumkin. Keyinroq yana urinib koʻring."
                return@work
            }
            waiter.postDelayed(checkPlace, 5_000L)
        }
    }

    private fun load() {
        work({
            val info = Api.call(this, "GET", "children/$child/")
            if (!info.ok) return@work Data(null, JSONArray(), null, null, null, null, info)
            Data(
                info.obj,
                Api.call(this, "GET", "children/$child/devices/").arr,
                Api.call(this, "GET", "children/$child/screen-rule/").obj,
                Api.call(this, "GET", "children/$child/usage/").obj,
                Api.call(this, "GET", "children/$child/location/").obj?.optJSONObject("location"),
                Api.call(this, "GET", "children/$child/day/").obj,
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
        val card = Ui.card(this, radiusDp = 28)
        card.addView(Ui.label(this, "Sogʻlom hayot: bugun", 18f, heading = true))
        card.addView(Ui.gap(this, 10))
        val tiles = android.widget.LinearLayout(this).apply { orientation = android.widget.LinearLayout.HORIZONTAL }
        fun tile(label: String, value: String, under: String): android.view.View {
            val box = Ui.card(this, R.color.teal_tint, 18)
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
        tiles.addView(tile("Qadam", uz.famillyapp.health.Format.number(steps), "${uz.famillyapp.health.Format.number(stepsGoal)} dan"),
            android.widget.LinearLayout.LayoutParams(0, android.widget.LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        tiles.addView(android.view.View(this), android.widget.LinearLayout.LayoutParams(Ui.dp(this, 10), 1))
        tiles.addView(tile("Yugurish", "${uz.famillyapp.health.Format.km(run.toDouble())} km", "${uz.famillyapp.health.Format.km(runGoal.toDouble())} km dan"),
            android.widget.LinearLayout.LayoutParams(0, android.widget.LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        card.addView(tiles)
        if (person != null) {
            card.addView(Ui.gap(this, 10))
            val burnt = Ui.card(this, R.color.saffron_tint, 18)
            burnt.setPadding(Ui.dp(this, 14), Ui.dp(this, 12), Ui.dp(this, 14), Ui.dp(this, 12))
            burnt.addView(text("Bugun sarfladi: ${uz.famillyapp.health.Format.number(person.optInt("kcal_today"))} kkal", 16f, R.color.saffron_text, 700))
            burnt.addView(text(
                "Yurdi ${uz.famillyapp.health.Format.km(person.optInt("walk_m_today").toDouble())} km · hafta ${uz.famillyapp.health.Format.number(person.optInt("kcal_week"))} kkal" +
                    if (person.optBoolean("body_known", true)) "" else " · taxminan, yoshga koʻra",
                13f, R.color.text))
            card.addView(burnt)
        }
        card.addView(Ui.gap(this, 10))
        val ways = android.widget.LinearLayout(this).apply { orientation = android.widget.LinearLayout.HORIZONTAL }
        ways.addView(Ui.button(this, "Bugungi yoʻl", primary = false) {
            uz.famillyapp.health.DayActivity.open(this, uz.famillyapp.health.HealthSync.PARENT, child, "", name, family)
        }, android.widget.LinearLayout.LayoutParams(0, android.widget.LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        ways.addView(android.view.View(this), android.widget.LinearLayout.LayoutParams(Ui.dp(this, 8), 1))
        ways.addView(Ui.button(this, "Kunlar tarixi", primary = false) {
            uz.famillyapp.health.HistoryActivity.open(this, uz.famillyapp.health.HealthSync.PARENT, child, name, family)
        }, android.widget.LinearLayout.LayoutParams(0, android.widget.LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        card.addView(ways)

        // The morning exercises: the exercise tasks of today, with what the phone counted.
        val exercises = (0 until tasks.length()).map { tasks.getJSONObject(it) }.filter { it.optString("exercise").isNotEmpty() }
        val counted = person?.optJSONArray("workouts_today") ?: JSONArray()
        card.addView(Ui.gap(this, 14))
        val done = exercises.count { it.optJSONObject("submission") != null }
        card.addView(text("Ertalabki mashqlar" + if (exercises.isNotEmpty()) " · $done / ${exercises.size}" else "", 15f, weight = 700))
        if (exercises.isEmpty()) card.addView(text("Mashq berilmagan. Bola telefonining kamerasi adjimaniya, oʻtirib-turish va boshqalarni koʻrib sanaydi.", 14f, R.color.text_second))
        for (task in exercises) {
            val code = task.optString("exercise")
            val exercise = uz.famillyapp.health.Exercises.byCode(code)
            val best = (0 until counted.length()).map { counted.getJSONObject(it) }.filter { it.optString("kind") == code }
                .maxOfOrNull { if (code == "plank") it.optInt("seconds") else it.optInt("count") }
            val target = task.optInt("exercise_target")
            val status = task.optJSONObject("submission")?.optString("status")
            val line = when {
                status == "approved" -> "$target / $target · tasdiqlangan"
                status == "pending" -> "${best ?: target} / $target · tekshirish kutmoqda"
                best != null -> "$best / $target"
                else -> "hali yoʻq"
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
            card.addView(text("${exercise.name}: $amount ${exercise.unit} (oʻzi)", 14f, R.color.text_second))
        }

        person?.optJSONArray("week")?.let { week ->
            card.addView(Ui.gap(this, 14))
            card.addView(text("Shu hafta qadamlar", 15f, weight = 700))
            card.addView(Ui.gap(this, 8))
            card.addView(uz.famillyapp.health.Bars.week(this, (0 until week.length()).map { week.getJSONObject(it) }.map { "" to it.optInt("steps") }))
        }
        if (parent) {
            card.addView(Ui.gap(this, 14))
            card.addView(Ui.button(this, "Mashq berish") {
                open(TaskActivity::class.java, "child" to child, "family" to family, "name" to name, "exercise" to "pushup")
            })
            card.addView(Ui.gap(this, 8))
            val weight = info?.optInt("weight_kg")?.takeIf { info.has("weight_kg") && !info.isNull("weight_kg") }
            val height = info?.optInt("height_cm")?.takeIf { info.has("height_cm") && !info.isNull("height_cm") }
            card.addView(Ui.gap(this, 4))
            card.addView(text(
                if (weight != null && height != null) "Vazn $weight kg, boʻy $height sm: kaloriya va yurilgan masofa shu bilan hisoblanadi."
                else "Vazn va boʻy kiritilmagan: kaloriya yoshga koʻra taxminan hisoblanadi.",
                13f, R.color.text_second))
            card.addView(Ui.gap(this, 8))
            card.addView(choices(listOf("steps" to "Qadam maqsadi", "run" to "Yugurish maqsadi", "body" to "Vazn va boʻy"), "") { which ->
                if (which == "body") {
                    ask("$name vazni, kg", "32", "Keyingisi", Kind.NUMBER, weight?.toString().orEmpty()) { kgText ->
                        val kg = kgText.toIntOrNull()?.takeIf { it in 5..200 }
                        if (kg == null) return@ask notice("Vazn 5 dan 200 kg gacha boʻlsin.", error = true)
                        ask("$name boʻyi, sm", "138", "Saqlash", Kind.NUMBER, height?.toString().orEmpty()) { cmText ->
                            val cm = cmText.toIntOrNull()?.takeIf { it in 50..230 }
                            if (cm == null) return@ask notice("Boʻy 50 dan 230 sm gacha boʻlsin.", error = true)
                            call("PATCH", "children/$child/", JSONObject().put("weight_kg", kg).put("height_cm", cm)) { reply -> if (!failed(reply)) load() }
                        }
                    }
                } else if (which == "steps") {
                    ask("Kunlik qadam maqsadi", "6000", "Saqlash", Kind.NUMBER, stepsGoal.toString()) { value ->
                        val goal = value.toIntOrNull()?.coerceIn(500, 50_000) ?: return@ask
                        call("PATCH", "children/$child/", JSONObject().put("steps_goal", goal)) { reply -> if (!failed(reply)) load() }
                    }
                } else {
                    ask("Kunlik yugurish maqsadi, metr", "2000", "Saqlash", Kind.NUMBER, runGoal.toString()) { value ->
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

    private fun show(view: Data) {
        if (view.problem != null) {
            if (view.problem.status == 404) {
                finishWith("Bu bola oʻchirilgan")
            } else if (!drawn) {
                trouble("Bola", view.problem) { load() }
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
        if (parent) {
            page.addView(text("Ismini oʻzgartirish", 14f, R.color.brand, 600).apply {
                minHeight = Ui.dp(this@ChildActivity, 40)
                gravity = Gravity.CENTER_VERTICAL
                Ui.tap(this, 8) {
                    ask("Bolaning ismi", "Ism", "Saqlash", Kind.NAME, name) { value ->
                        if (value.isNotEmpty() && value != name) {
                            call("PATCH", "children/$child/", JSONObject().put("name", value.take(60))) { reply -> if (!failed(reply)) load() }
                        }
                    }
                }
            })
            gap(4)
        }

        // --- Phones: one on the free plan, up to three with Premium ---
        val devices = (0 until view.devices.length()).map { view.devices.getJSONObject(it) }
        val active = devices.filter { it.optString("status") == "active" }
        val waiting = devices.count { it.optString("status") == "pending" }
        val room = phones
        for (device in active) {
            val card = Ui.card(this)
            val model = "${device.optString("manufacturer")} ${device.optString("model")}".trim().ifEmpty { "Android" }
            card.addView(text(model, 17f, weight = 700))
            card.addView(text("Oxirgi aloqa: " + Texts.ago(device.optString("last_seen_at")) + " · ilova " + device.optString("app_version"), 14f, R.color.text_second))
            if (parent) {
                card.addView(Ui.gap(this, 10))
                val id = device.optString("id")
                card.addView(Ui.button(this, "Telefonni uzish", primary = false) {
                    confirm("$model uzilsinmi? Qoidalar bu telefonda ishlamay qoladi.", "Uzish") {
                        call("DELETE", "devices/$id/") { reply -> if (!failed(reply)) load() }
                    }
                })
            }
            page.addView(card)
            gap(10)
        }
        if (active.isEmpty()) {
            val none = Ui.card(this)
            none.addView(text("Telefon ulanmagan", 17f, weight = 700))
            if (parent && waiting == 0) {
                none.addView(text("Bola telefoniga Birga ilovasini oʻrnating, «Bolaniki»ni tanlang va shu yerda kod oling.", 14f, R.color.text_second))
                none.addView(Ui.gap(this, 12))
                none.addView(Ui.button(this, "Telefon ulash") { open(PairActivity::class.java, "child" to child, "name" to name) })
            }
            page.addView(none)
            gap(10)
        }
        if (parent && waiting > 0) {
            // The code was typed on a phone, but the parent left the pairing screen before approving it.
            val card = Ui.card(this, R.color.saffron_tint)
            card.addView(text("Telefon tasdiqlashingizni kutmoqda", 17f, weight = 700))
            card.addView(text("Bola telefonida kod yozilgan. Tasdiqlamaguningizcha u oila haqida hech narsa koʻrmaydi.", 14f, R.color.text_second))
            card.addView(Ui.gap(this, 12))
            card.addView(Ui.button(this, "Koʻrish va tasdiqlash") { open(PairActivity::class.java, "child" to child, "name" to name) })
            page.addView(card)
            gap(10)
        } else if (parent && active.isNotEmpty() && (room == null || active.size < room)) {
            page.addView(Ui.button(this, "Yana telefon ulash", primary = false) { open(PairActivity::class.java, "child" to child, "name" to name) })
            gap(10)
        }
        gap(2)

        // --- Screen time, limit and lock ---
        val rule = view.rule
        val usage = view.usage
        val time = Ui.card(this, radiusDp = 28)
        time.addView(text("Bugungi ekran vaqti", 14f, R.color.text_second, 600))
        time.addView(Ui.label(this, Texts.minutes(usage?.optInt("total_seconds") ?: 0), 30f, heading = true))
        val apps = usage?.optJSONArray("apps") ?: JSONArray()
        for (i in 0 until minOf(apps.length(), 4)) {
            val app = apps.getJSONObject(i)
            time.addView(text("${Texts.minutes(app.optInt("seconds"))}  ${app.optString("label")}", 14f, R.color.text_second))
        }
        time.addView(Ui.gap(this, 12))
        val limit = if (rule == null || rule.isNull("daily_limit_minutes")) null else rule.optInt("daily_limit_minutes")
        time.addView(text(if (limit == null) "Kunlik limit: cheklovsiz" else "Kunlik limit: ${Texts.minutes(limit * 60)}", 16f, weight = 600))
        val lockedUntil = rule?.optString("locked_until").orEmpty()
        val locked = lockedUntil.isNotEmpty() && lockedUntil != "null" && isFuture(lockedUntil)
        if (locked) {
            time.addView(Ui.gap(this, 6))
            time.addView(text("Telefon ${Texts.time(lockedUntil)} gacha qulflangan", 15f, R.color.danger, 700))
        }
        if (parent) {
            time.addView(Ui.gap(this, 8))
            if (limit == null) {
                time.addView(Ui.button(this, "Kunlik limit qoʻyish: 2 soat", primary = false) {
                    patchRule(JSONObject().put("daily_limit_minutes", 120))
                })
            } else {
                time.addView(choices(listOf("-15" to "−15 daq", "+15" to "+15 daq", "off" to "Cheklovsiz"), "") { pick ->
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
                time.addView(Ui.button(this, "Qulfni ochish", primary = false) { patchRule(JSONObject().put("locked_until", JSONObject.NULL)) })
            } else {
                time.addView(text("Hozir qulflash", 14f, R.color.text_second, 600))
                time.addView(Ui.gap(this, 6))
                time.addView(choices(listOf("30" to "30 daq", "60" to "1 soat", "120" to "2 soat"), "") { pick ->
                    val until = Api.now().plusSeconds(pick.toLong() * 60).toString()
                    patchRule(JSONObject().put("locked_until", until))
                })
            }
            time.addView(Ui.gap(this, 10))
            time.addView(text("Qoidalar bola telefoniga 2 daqiqa ichida yetadi.", 13f, R.color.text_second))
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
            bonus.addView(text("Vazifa uchun ekran vaqti", 16f, weight = 700))
            bonus.addView(text("Tasdiqlangan vazifaning bonus daqiqalari oʻsha kunning limitiga qoʻshiladi.", 14f, R.color.text_second))
            bonus.addView(Ui.gap(this, 10))
            val on = rule.optBoolean("task_bonus_enabled", true)
            bonus.addView(choices(listOf("on" to "Qoʻshilsin", "off" to "Qoʻshilmasin"), if (on) "on" else "off") { pick ->
                if ((pick == "on") != on) patchRule(JSONObject().put("task_bonus_enabled", pick == "on"))
            })
            if (on) {
                bonus.addView(Ui.gap(this, 12))
                bonus.addView(text("Kuniga koʻpi bilan", 14f, R.color.text_second, 600))
                bonus.addView(Ui.gap(this, 6))
                val cap = rule.optInt("bonus_daily_cap_minutes", 60).toString()
                bonus.addView(choices(listOf("30" to "30 daq", "60" to "1 soat", "120" to "2 soat"), cap) { pick ->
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
            place.addView(text("Joylashuv hali kelmagan", 16f, weight = 700))
            place.addView(text("Bola telefonida joylashuvga ruxsat berilsa, har 10 daqiqada keladi.", 14f, R.color.text_second))
        } else {
            val lat = location.optDouble("latitude")
            val lon = location.optDouble("longitude")
            place.addView(text(if (location.optBoolean("is_sos")) "SOS paytidagi joy" else "Oxirgi joylashuv", 16f, weight = 700))
            val extra = buildString {
                append(Texts.ago(location.optString("recorded_at")))
                if (!location.isNull("accuracy_m")) append(" · aniqlik ${location.optInt("accuracy_m")} m")
                if (!location.isNull("battery_percent")) append(" · batareya ${location.optInt("battery_percent")}%")
            }
            place.addView(text(extra, 14f, R.color.text_second))
            place.addView(Ui.gap(this, 10))
            place.addView(Ui.button(this, "Xaritada ochish") { showOnMap(lat, lon, name) })
        }
        place.addView(Ui.gap(this, 8))
        val shownAt = location?.optString("recorded_at").orEmpty()
        place.addView(Ui.button(this, "Hozir yangilash", primary = false) { locateNow(shownAt) })
        placeStatus = text(if (askedAt != 0L) "Soʻraldi. Bola telefonining javobi kutilmoqda…" else "", 13f, R.color.text_second)
        place.addView(placeStatus)
        place.addView(Ui.gap(this, 8))
        place.addView(Ui.button(this, "Kun davomidagi yoʻl", primary = false) {
            open(RouteActivity::class.java, "child" to child, "name" to name, "family" to family)
        })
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
        section("Bugungi vazifalar")
        val tasks = view.day?.optJSONArray("tasks") ?: JSONArray()
        if (tasks.length() == 0) page.addView(text("Bugun vazifa yoʻq.", 15f, R.color.text_second))
        for (i in 0 until tasks.length()) {
            val task = tasks.getJSONObject(i)
            val submission = task.optJSONObject("submission")
            val (state, color) = when (submission?.optString("status")) {
                "pending" -> "Tekshirish kutmoqda" to R.color.brand
                "approved" -> "Tasdiqlangan · +${submission.optInt("points_awarded")} ball" to R.color.text_second
                "rejected" -> "Qaytarilgan" to R.color.danger
                else -> "Bajarilmagan" to R.color.text_second
            }
            val card = Ui.card(this)
            card.addView(text(task.optString("title"), 16f, weight = 600))
            card.addView(text("+${task.optInt("points")} ball · ${Texts.repeat(task.optString("repeat"))} · $state", 14f, color))
            page.addView(card)
            gap(8)
        }
        gap(4)
        val role = "parent" to if (parent) "1" else "0"
        if (parent) {
            page.addView(Ui.button(this, "Vazifa berish") { open(TaskActivity::class.java, "child" to child, "family" to family, "name" to name) })
            gap(10)
        }
        page.addView(Ui.button(this, "Ball va sovgʻalar · ${info.optInt("points_balance")} ball", primary = false) {
            open(RewardsActivity::class.java, "child" to child, "name" to name, role)
        })
        gap(10)
        page.addView(Ui.button(this, "Ilovalar: yopiq va doim ochiq", primary = false) {
            open(AppsActivity::class.java, "child" to child, "name" to name, role)
        })
        if (!parent) return
        gap(20)
        page.addView(text("Bolani oʻchirish", 15f, R.color.danger, 600).apply {
            gravity = Gravity.CENTER
            minHeight = Ui.dp(this@ChildActivity, 44)
            Ui.tap(this, 12) {
                confirm("$name oʻchirilsinmi? Vazifalar, ball va telefon ulanishi ham oʻchadi.", "Oʻchirish") {
                    call("DELETE", "children/$child/") { reply -> if (!failed(reply)) finishWith("$name oʻchirildi") }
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
                toast("Xarita ilovasi topilmadi")
            }
        }
    }
}
