package uz.famillyapp.parent

import uz.famillyapp.tr

import uz.famillyapp.R
import uz.famillyapp.Splash
import uz.famillyapp.Ui

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.app.AlertDialog
import android.content.res.ColorStateList
import android.graphics.Paint
import android.graphics.drawable.GradientDrawable
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import org.json.JSONArray
import org.json.JSONObject

/**
 * The home screen of design v2: a big coloured card for every child with today's screen time on
 * a ring, tasks and points; what waits for the parent above them; the bottom menu. With no
 * family yet: make one, or join one with an invite code.
 *
 * A new family's home screen has little to show, so it also says what to do and what there is:
 * "Boshlash" (the first steps, until all are done), "Nima qila olasiz" (the app's parts, one tap
 * away instead of inside the child's card). The "Tez orada" card (parts not built yet) is gone in
 * design v3: a home screen shows what the family can do now, not promises.
 */
class MainActivity : Screen() {
    private val handler = Handler(Looper.getMainLooper())
    private val refresher = object : Runnable {
        override fun run() {
            load(asked = false)
            handler.postDelayed(this, Config.HOME_REFRESH_MS)
        }
    }

    private var shown = ""
    private var drawn = false

    /** The last refresh failed and the screen shows what an earlier one brought. */
    private var stale = false

    /** What the bottom menu hands on: set at every drawing. */
    private var familyId = ""
    private var role = "0"
    private var phones = "1"
    private var me = ""
    private var plan = "free"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // The moving logo until the home screen (the last one, or the new answers) is drawn.
        Splash.cover(this, savedInstanceState, waits = true)
        loading(tr("Birga"), back = false)
        tabs(Tab.HOME) {
            listOf("family" to familyId, "parent" to role, "phones" to phones, "me" to me, "plan" to plan)
        }
        // The last home screen at once, while the new answers come: built once the logo moves.
        Splash.after(this) { if (!drawn) remembered()?.let { show(it) } }
    }

    /** The home screen as it was last time (Session.home), or null. */
    private fun remembered(): Home? = try {
        val saved = Session.home(this).takeIf { it.isNotEmpty() }?.let { JSONObject(it) }
        saved?.let {
            val overview = it.optString("overview").takeIf { text -> text.startsWith("{") }?.let { text -> JSONObject(text) }
            val me = it.optString("me").takeIf { text -> text.startsWith("{") }?.let { text -> JSONObject(text) }
            if (overview == null) null else Home(me, JSONArray(it.optString("families", "[]")), overview, null, "saved")
        }
    } catch (e: Exception) {
        null
    }

    override fun onResume() {
        super.onResume()
        // Back from another screen something may have changed (a phone approved, a review done).
        shown = ""
        if (Session.signedIn(this)) {
            handler.post(refresher)
            // The adult's own steps for Sogʻlom hayot, every hour (once the step permission is given).
            uz.famillyapp.health.HealthSync.scheduleAdultSteps(this)
            // Push: the token for this sign-in, and Android's yes to notifications (asked once).
            uz.famillyapp.lib.Push.refresh(this)
            uz.famillyapp.PushInbox.parentCheck(this)
            uz.famillyapp.PushInbox.askOnce(this)
        }
    }

    override fun onPause() {
        handler.removeCallbacks(refresher)
        super.onPause()
    }

    private class Home(
        val me: JSONObject?,
        val families: JSONArray,
        val overview: JSONObject?,
        val problem: Reply?,
        val fingerprint: String = "",
    )

    /** One refresh at a time: on a slow network the 30-second refreshes must not pile up in a queue. */
    private var busy = false
    private var again = false
    private var creating = false

    /** [asked] = after something the parent did (false for the timer, which simply comes again). */
    private fun load(asked: Boolean = true) {
        if (busy) {
            if (asked) again = true
            return
        }
        busy = true
        work({
            val me = Api.call(this, "GET", "me/")
            val families = Api.call(this, "GET", "families/")
            if (!families.ok) return@work Home(null, JSONArray(), null, families)
            val list = families.arr
            val family = pick(list)
            val overview = family?.let { Api.call(this, "GET", "families/${it.optString("id")}/overview/") }
            if (overview != null && !overview.ok) return@work Home(null, JSONArray(), null, overview)
            if (me.ok && overview != null) {
                Session.setHome(this, JSONObject().put("me", me.text).put("families", list.toString()).put("overview", overview.text).toString())
            }
            Home(me.obj, list, overview?.obj, null, me.text + list.toString() + overview?.text)
        }) { home ->
            busy = false
            show(home)
            if (again) {
                again = false
                load()
            }
        }
    }

    /** The family the screens work on: the one chosen before, else the first where this adult is a parent. */
    private fun pick(families: JSONArray): JSONObject? {
        val saved = Session.family(this)
        var first: JSONObject? = null
        for (i in 0 until families.length()) {
            val family = families.getJSONObject(i)
            if (family.optString("id") == saved) return family
            if (first == null || (family.optString("role") == "parent" && first.optString("role") != "parent")) first = family
        }
        first?.let { Session.setFamily(this, it.optString("id")) }
        return first
    }

    private fun show(home: Home) {
        Splash.ready(this)
        if (home.problem != null) {
            // A failed refresh keeps what is on the screen; an empty screen shows the reason. Over a
            // drawn screen the reason is said once, until a refresh works again: without it the old
            // place and screen time looked like the present ones.
            if (!drawn) {
                trouble(tr("Birga"), home.problem, back = false) { load() }
            } else if (!stale) {
                stale = true
                notice(Texts.problem(home.problem) + "\n" + tr("Ekrandagi maʼlumot eskirgan boʻlishi mumkin."), error = true)
            }
            return
        }
        stale = false
        if (home.fingerprint == shown) return
        shown = home.fingerprint
        drawn = true
        val family = pick(home.families)
        me = home.me?.optString("id").orEmpty()
        home.me?.let { Session.setStaff(this, it.optBoolean("is_staff")) }
        clear()
        val name = home.me?.optString("full_name").orEmpty().trim().substringBefore(' ')
        // The profile button at the top right, as in Telegram: Profil, Koʻrinish va til and the
        // account switch (parent, grandparent, each child) in one menu.
        val profile = uz.famillyapp.Accounts.button(this, home.me?.optString("full_name").orEmpty()) {
            uz.famillyapp.Accounts.parentMenu(this, home.me, family,
                listOf("family" to familyId, "parent" to role, "phones" to phones, "me" to me, "plan" to plan))
        }
        title(if (name.isNotEmpty()) tr("Salom, {0}!", name) else tr("Salom!"), back = false, end = profile)
        guardianNote(family)
        if (Api.serverOld) {
            page.addView(text(tr("Server ilovadan eski versiyada: baho, video darslar va boshqa yangi narsalar saqlanmaydi. Serverni yangilash kerak."), 14f, R.color.danger))
            gap(12)
        }
        if (family == null) {
            familyId = ""
            noFamily()
            devEntry()
            return
        }
        val id = family.optString("id")
        // Sinov rejimi: a parent may look at the family as a grandparent does (Dev.guardianView).
        val parent = family.optString("role") == "parent" && !uz.famillyapp.Dev.guardianView(this)
        val planInfo = family.optJSONObject("plan")
        val limits = planInfo?.optJSONObject("limits")
        familyId = id
        role = if (parent) "1" else "0"
        plan = planInfo?.optString("code").orEmpty().ifEmpty { "free" }
        // How many phones one child may have on this plan ("" = no limit): the child's screen
        // offers to connect one more only while there is room.
        phones = when {
            limits == null -> "1"
            limits.isNull("devices_per_child") -> ""
            else -> limits.optInt("devices_per_child").toString()
        }
        val overview = home.overview ?: JSONObject()
        page.addView(text(Texts.day(overview.optString("date")), 15f, R.color.text_second))
        gap(12)

        // A grandparent may be in two families (two sets of grandchildren): a switch between them.
        if (home.families.length() > 1) {
            val names = (0 until home.families.length()).map {
                val item = home.families.getJSONObject(it)
                item.optString("id") to item.optString("name")
            }
            page.addView(choices(names, id) { picked ->
                if (picked == id) return@choices
                Session.setFamily(this, picked)
                shown = ""
                load()
            })
            gap(12)
        }

        // --- The family and its plan ---
        val top = row(
            Ui.label(this, family.optString("name"), 18f, heading = true).also {
                it.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            },
            chip(Texts.plan(plan), getColor(if (plan == "premium") R.color.saffron_tint else R.color.brand_tint), getColor(R.color.text)).also { badge ->
                Ui.tap(badge, 12) { open(PlanActivity::class.java, "family" to id, "plan" to plan) }
            },
        )
        page.addView(top)
        gap(14)

        // --- What waits for the parent ---
        val pending = overview.optInt("pending_reviews")
        if (pending > 0) {
            val card = Ui.card(this, R.color.saffron_tint)
            Ui.tap(card, 16) { open(ReviewActivity::class.java, "family" to id, "parent" to role) }
            card.addView(text(tr("Tekshirish kutmoqda: {0}", pending), 17f, R.color.text, 700))
            card.addView(text(if (parent) tr("Bolalar topshirgan vazifalar. Tasdiqlasangiz ball va bonus daqiqa beriladi") else tr("Bolalar topshirgan vazifalar: ota-ona tekshiradi"), 14f, R.color.text_second))
            page.addView(card)
            gap(12)
        }
        val unseen = overview.optInt("unseen_alerts")
        if (unseen > 0) {
            val card = Ui.card(this, R.color.card)
            Ui.tap(card, 16) { open(AlertsActivity::class.java, "family" to id, "parent" to role, "phones" to phones) }
            card.addView(text(tr("Yangi ogohlantirish: {0}", unseen), 17f, R.color.danger, 700))
            card.addView(text(tr("SOS, jim qolgan telefon yoki oʻchirilgan himoya"), 14f, R.color.text_second))
            page.addView(card)
            gap(12)
        }

        val children = overview.optJSONArray("children") ?: JSONArray()
        // --- Today at a glance: three numbers, each one tap from its screen ---
        if (children.length() > 0) {
            page.addView(today(children, pending, id, parent))
            gap(10)
            page.addView(Ui.button(this, tr("Haftalik hisobot: grafiklar"), primary = false) { open(DashboardActivity::class.java, "family" to id) })
            gap(12)
        }
        if (parent) {
            firstSteps(overview, children, id)?.let {
                page.addView(it)
                gap(12)
            }
        }

        // --- The children ---
        section(tr("Bolalar"))
        for (i in 0 until children.length()) {
            page.addView(childCard(children.getJSONObject(i), i, id))
            gap(12)
        }
        if (children.length() == 0) {
            val empty = Ui.card(this, radiusDp = 20)
            empty.addView(text(tr("Hali bola qoʻshilmagan"), 17f, weight = 700))
            empty.addView(text(tr("Bolani qoʻshing va uning telefonini ulang: shunda vazifa, ekran vaqti va joylashuv shu yerda koʻrinadi."), 14f, R.color.text_second))
            page.addView(empty)
            gap(12)
        }
        if (parent) page.addView(Ui.button(this, tr("Bola qoʻshish"), primary = children.length() == 0) { addChild(id) })
        if (children.length() > 0) {
            gap(12)
            section(tr("Nima qila olasiz"))
            parts(children, id, parent)
        }
        devEntry()
    }

    // --- "Bugun": the family's day in three numbers --------------------------------------------

    /**
     * The first thing under the family's name: today's screen time of all the children together,
     * the tasks done of today's tasks, and what waits to be checked. Each number opens its screen,
     * so the home screen answers "how is today going?" without opening a child.
     */
    private fun today(children: JSONArray, pending: Int, family: String, parent: Boolean): View {
        val list = (0 until children.length()).map { children.getJSONObject(it) }
        val used = list.sumOf { it.optInt("used_seconds") }
        val total = list.sumOf { it.optInt("tasks_total") }
        val done = list.sumOf { it.optInt("tasks_done") }
        val card = Ui.card(this, R.color.brand, 20)
        card.setPadding(Ui.dp(this, 16), Ui.dp(this, 14), Ui.dp(this, 16), Ui.dp(this, 14))
        card.addView(text(tr("Bugun"), 14f, R.color.on_brand_soft, 600))
        card.addView(Ui.gap(this, 6))
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        fun stat(value: String, name: String, onTap: () -> Unit) {
            val box = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(0, Ui.dp(this@MainActivity, 4), Ui.dp(this@MainActivity, 6), Ui.dp(this@MainActivity, 4))
                contentDescription = "$name: $value"
            }
            box.addView(Ui.label(this, value, 22f, R.color.on_brand, heading = true).apply { maxLines = 1 })
            box.addView(Ui.label(this, name, 13f, R.color.on_brand_soft, weight = 500))
            Ui.tap(box, 12, onDark = true) { onTap() }
            row.addView(box, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        }
        // "2:46", not "2 soat 46 daq": the long form did not fit the column and was cut.
        stat(Texts.hm(used), tr("ekran vaqti")) {
            pickChild(children) {
                open(ChildActivity::class.java, "child" to it.optString("id"), "family" to family, "parent" to role, "phones" to phones, "plan" to plan, "show" to "time")
            }
        }
        stat(if (total == 0) "0" else "$done/$total", tr("vazifa bajarildi")) {
            if (parent) {
                pickChild(children) { open(TaskActivity::class.java, "child" to it.optString("id"), "family" to family, "name" to it.optString("name")) }
            } else {
                pickChild(children) { open(ChildActivity::class.java, "child" to it.optString("id"), "family" to family, "parent" to role, "phones" to phones, "plan" to plan) }
            }
        }
        stat("$pending", tr("tekshirishga")) { open(ReviewActivity::class.java, "family" to family, "parent" to role) }
        card.addView(row)
        return card
    }

    /** Under a child's card: the three things a parent opens most, one tap each. */
    private fun quick(child: JSONObject, family: String): View {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        fun action(name: String, icon: Int, onTap: () -> Unit) {
            val box = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                minimumHeight = Ui.dp(this@MainActivity, 44)
                background = Ui.rounded(this@MainActivity, R.color.brand_tint, 12)
                setPadding(Ui.dp(this@MainActivity, 6), 0, Ui.dp(this@MainActivity, 6), 0)
                contentDescription = name
            }
            box.addView(ImageView(this).apply {
                setImageResource(icon)
                imageTintList = ColorStateList.valueOf(getColor(R.color.brand_text))
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }, LinearLayout.LayoutParams(Ui.dp(this, 18), Ui.dp(this, 18)))
            box.addView(Ui.label(this, name, 13f, R.color.brand_text, weight = 600).apply {
                maxLines = 1
                setPadding(Ui.dp(this@MainActivity, 6), 0, 0, 0)
            })
            Ui.tap(box, 12) { onTap() }
            if (row.childCount > 0) row.addView(View(this), LinearLayout.LayoutParams(Ui.dp(this, 8), 1))
            row.addView(box, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        }
        fun childPage(show: String) = open(
            ChildActivity::class.java,
            "child" to child.optString("id"), "family" to family, "parent" to role, "phones" to phones, "plan" to plan, "show" to show,
        )
        action(tr("Vaqt"), R.drawable.ic_time) { childPage("time") }
        action(tr("Qayerda"), R.drawable.ic_place) { childPage("place") }
        if (role == "1") {
            action(tr("Vazifa"), R.drawable.ic_tasks) {
                open(TaskActivity::class.java, "child" to child.optString("id"), "family" to family, "name" to child.optString("name"))
            }
        } else {
            action(tr("Sovgʻalar"), R.drawable.ic_gift) {
                open(RewardsActivity::class.java, "child" to child.optString("id"), "name" to child.optString("name"), "parent" to role)
            }
        }
        return row
    }

    // --- "Boshlash": the first steps -------------------------------------------------------------

    private class Step(val todo: String, val done: String, val hint: String, val isDone: Boolean, val go: () -> Unit)

    /**
     * What a new family does first, in order, with the next step standing out. Null once all of
     * it is done: then the card has nothing more to say and leaves the screen.
     */
    private fun firstSteps(overview: JSONObject, children: JSONArray, family: String): View? {
        val list = (0 until children.length()).map { children.getJSONObject(it) }
        val first = list.firstOrNull()
        val unpaired = list.firstOrNull { !it.optBoolean("is_paired") } ?: first
        // A step that needs a child starts with adding one.
        fun withChild(child: JSONObject?, then: (JSONObject) -> Unit): () -> Unit = { if (child == null) addChild(family) else then(child) }
        val steps = listOf(
            Step(tr("Oila yarating"), tr("Oila yaratildi"), "", true) {},
            Step(tr("Bola qoʻshing"), tr("Bola qoʻshildi"), tr("Faqat ismi kerak"), first != null) { addChild(family) },
            Step(tr("Bola telefonini ulang"), tr("Bola telefoni ulandi"), tr("QR kod yoki 6 raqamli kod bilan"), list.any { it.optBoolean("is_paired") }, withChild(unpaired) {
                open(PairActivity::class.java, "child" to it.optString("id"), "name" to it.optString("name"))
            }),
            Step(tr("Birinchi vazifani bering"), tr("Vazifa berildi"), tr("Tayyor vazifalardan tanlang"), overview.optBoolean("has_tasks"), withChild(first) {
                open(TaskActivity::class.java, "child" to it.optString("id"), "family" to family, "name" to it.optString("name"))
            }),
            Step(tr("Sovgʻa qoʻying"), tr("Sovgʻa qoʻyildi"), tr("Bola yigʻgan ballini shunga almashtiradi"), overview.optBoolean("has_rewards"), withChild(first) {
                open(RewardsActivity::class.java, "child" to it.optString("id"), "name" to it.optString("name"), "parent" to "1")
            }),
        )
        val done = steps.count { it.isDone }
        if (done == steps.size) return null

        val card = Ui.card(this, radiusDp = 20)
        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        head.addView(Ui.label(this, tr("Boshlash"), 18f, heading = true), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        head.addView(text(tr("{0} dan {1} tasi", steps.size, done), 14f, R.color.text_second, 600))
        card.addView(head)
        card.addView(Ui.gap(this, 10))
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = Ui.rounded(this@MainActivity, R.color.brand_tint, 4)
            contentDescription = tr("{0} qadamdan {1} tasi bajarildi", steps.size, done)
        }
        bar.addView(View(this).apply { background = Ui.rounded(this@MainActivity, R.color.teal, 4) }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, done.toFloat()))
        bar.addView(View(this), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, (steps.size - done).toFloat()))
        card.addView(bar, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 8)))
        card.addView(Ui.gap(this, 10))
        val next = steps.first { !it.isDone }
        // Only what is left: the bar and the count already say how many are done, and crossed-out
        // rows made the card twice as long.
        for (step in steps) if (!step.isDone) card.addView(stepRow(step, step === next))
        return card
    }

    private fun stepRow(step: Step, next: Boolean): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = Ui.dp(this@MainActivity, if (next) 60 else 48)
        }
        val mark = Ui.dp(this, 28)
        if (step.isDone) {
            row.addView(ImageView(this).apply {
                setImageResource(R.drawable.ic_check)
                imageTintList = ColorStateList.valueOf(getColor(R.color.on_brand))
                setPadding(Ui.dp(this@MainActivity, 5), Ui.dp(this@MainActivity, 5), Ui.dp(this@MainActivity, 5), Ui.dp(this@MainActivity, 5))
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(getColor(R.color.teal))
                }
            }, LinearLayout.LayoutParams(mark, mark))
            row.addView(text(step.done, 15f, R.color.text_second).apply {
                paintFlags = paintFlags or Paint.STRIKE_THRU_TEXT_FLAG
                setPadding(Ui.dp(this@MainActivity, 12), 0, 0, 0)
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            row.contentDescription = tr("{0}, bajarildi", step.done)
            return row
        }
        row.addView(View(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setStroke(Ui.dp(this@MainActivity, 2), getColor(if (next) R.color.brand else R.color.text_second))
            }
        }, LinearLayout.LayoutParams(mark, mark))
        val words = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dp(this@MainActivity, 12), 0, Ui.dp(this@MainActivity, 8), 0)
        }
        words.addView(text(step.todo, if (next) 16f else 15f, weight = if (next) 700 else 600))
        if (step.hint.isNotEmpty()) words.addView(text(step.hint, 13f, R.color.text_second))
        row.addView(words, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        if (next) {
            // The next step is the one to see first: a tinted row with an arrow.
            row.addView(Ui.chevron(this, R.color.brand_text, 22))
            row.background = Ui.rounded(this, R.color.brand_tint, 16)
            row.setPadding(Ui.dp(this, 12), Ui.dp(this, 8), Ui.dp(this, 12), Ui.dp(this, 8))
            row.layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                setMargins(-Ui.dp(this@MainActivity, 12), Ui.dp(this@MainActivity, 4), -Ui.dp(this@MainActivity, 12), Ui.dp(this@MainActivity, 4))
            }
        }
        Ui.tap(row, 16) { step.go() }
        return row
    }

    // --- "Nima qila olasiz": the app's parts -----------------------------------------------------

    /** With one child the tile goes straight to that child; with more it asks which one. */
    private fun pickChild(children: JSONArray, then: (JSONObject) -> Unit) {
        val list = (0 until children.length()).map { children.getJSONObject(it) }
        if (list.size == 1) {
            then(list[0])
            return
        }
        uz.famillyapp.Ask(this)
            .setTitle(tr("Qaysi bola?"))
            .setItems(list.map { it.optString("name") }.toTypedArray()) { _, which -> then(list[which]) }
            .show()
    }

    private fun parts(children: JSONArray, family: String, parent: Boolean) {
        val role = "parent" to if (parent) "1" else "0"
        fun childPage(child: JSONObject, show: String) = open(
            ChildActivity::class.java,
            "child" to child.optString("id"), "family" to family, role, "phones" to phones, "plan" to plan, "show" to show,
        )
        // A part that belongs to one child: with one child straight to it, with more the question "which one?".
        fun forChild(screen: Class<*>) = pickChild(children) { open(screen, "child" to it.optString("id"), "name" to it.optString("name"), role) }
        // Two in a row, both as tall as the taller one.
        fun grid(tiles: List<View>) {
            for (pair in tiles.chunked(2)) {
                page.addView(Ui.pair(this, pair[0], pair.getOrNull(1), 10))
                gap(10)
            }
        }

        // Every part of the app, one tap from the home screen, in four groups. Until 0.12.1 the
        // newer ones (sites, medicine, games, words, languages, the diary) were eight buttons at the
        // very bottom of a child's page, and the family game four screens deep.
        groupTitle(tr("Nazorat"))
        grid(listOf(
            tile(tr("Ekran vaqti"), tr("Kunlik limit va qulf"), R.drawable.ic_time) { pickChild(children) { childPage(it, "time") } },
            tile(tr("Ilovalar"), tr("Yopish yoki doim ochiq qoldirish"), R.drawable.ic_apps) { forChild(AppsActivity::class.java) },
            tile(tr("Saytlar va YouTube"), tr("Ruxsat etilgan saytlar, videolar va dars vaqti"), R.drawable.ic_globe) { forChild(InternetActivity::class.java) },
            tile(tr("Joylashuv"), tr("Hozir qayerda, kun davomidagi yoʻl"), R.drawable.ic_place) { pickChild(children) { childPage(it, "place") } },
            tile(tr("Xavfsiz zonalar"), tr("Uyga yoki maktabga yetganda xabar"), R.drawable.ic_shield) {
                open(ZonesActivity::class.java, "family" to family, role, "plan" to plan)
            },
        ))

        groupTitle(tr("Vazifa va ragʻbat"))
        val rewards = ArrayList<View>()
        if (parent) {
            rewards.add(tile(tr("Vazifa berish"), tr("Tayyor vazifalar, rasm bilan topshirish"), R.drawable.ic_tasks) {
                pickChild(children) { open(TaskActivity::class.java, "child" to it.optString("id"), "family" to family, "name" to it.optString("name")) }
            })
            rewards.add(tile(tr("Tekshirish"), tr("Topshirilgan vazifalarni tasdiqlash"), R.drawable.ic_review) {
                open(ReviewActivity::class.java, "family" to family)
            })
        }
        rewards.add(tile(tr("Ball va sovgʻalar"), tr("Ball yigʻadi, sovgʻaga almashtiradi"), R.drawable.ic_gift) { forChild(RewardsActivity::class.java) })
        rewards.add(tile(tr("Oila musobaqasi"), tr("{0} ta oʻyinni oʻzingiz oʻynang: bolalar bilan bitta reyting", uz.famillyapp.child.Brain.GAMES.size + uz.famillyapp.child.Brain.PUZZLES.size), R.drawable.ic_star) {
            open(FamilyGamesActivity::class.java)
        })
        grid(rewards)

        groupTitle(tr("Oʻqish va oʻyin"))
        grid(listOf(
            tile(tr("Kundalik"), tr("Dars jadvali, uy vazifasi va baholar"), R.drawable.ic_doc) { forChild(DiaryReportActivity::class.java) },
            tile(tr("Soʻz yodlash"), tr("Soʻz roʻyxatlari va natijalar"), R.drawable.ic_book) { forChild(WordsReportActivity::class.java) },
            tile(tr("Tillar"), tr("Ingliz va rus tili darslari"), R.drawable.ic_language) { forChild(LanguagesReportActivity::class.java) },
            tile(tr("Aql oʻyinlari"), tr("Natijalar, ball va kunning oʻyini"), R.drawable.ic_puzzle) { forChild(GamesReportActivity::class.java) },
        ))

        groupTitle(tr("Sogʻliq, bogʻcha va maslahat"))
        grid(listOf(
            tile(tr("Sogʻlom hayot"), tr("Qadam, mashq, yugurish: butun oila"), R.drawable.ic_heart) {
                open(uz.famillyapp.health.HealthActivity::class.java, "who" to uz.famillyapp.health.HealthSync.ADULT, "family" to family, "me" to me)
            },
            tile(tr("Dori va shifokor"), tr("Dori vaqti, shifokor va emlash kunlari"), R.drawable.ic_pill) { forChild(CareActivity::class.java) },
            tile(tr("Bogʻcha va maktab"), tr("Tarbiyachiga yozish: ovqat, dori, kim olib ketadi"), R.drawable.ic_school) {
                forChild(uz.famillyapp.kinder.KinderActivity::class.java)
            },
            tile(tr("Ota-onaga darslar"), tr("3–5 daqiqalik maslahatlar: ekran, uyqu, maqtov"), R.drawable.ic_book) {
                open(ParentLessonsActivity::class.java, "family" to family, "plan" to plan, role)
            },
        ))
    }

    /** An icon in a tinted, rounded square, on the tiles of "Nima qila olasiz". */
    private fun iconBox(icon: Int, tint: Int, ink: Int, sizeDp: Int): ImageView = ImageView(this).apply {
        setImageResource(icon)
        imageTintList = ColorStateList.valueOf(getColor(ink))
        val inset = Ui.dp(this@MainActivity, sizeDp / 4)
        setPadding(inset, inset, inset, inset)
        background = Ui.rounded(this@MainActivity, tint, 14)
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    private fun tile(name: String, hint: String, icon: Int, onTap: () -> Unit): View {
        val card = Ui.card(this)
        card.setPadding(Ui.dp(this, 14), Ui.dp(this, 14), Ui.dp(this, 14), Ui.dp(this, 14))
        card.minimumHeight = Ui.dp(this, 104)
        card.addView(iconBox(icon, R.color.brand_tint, R.color.brand_text, 40), LinearLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 40)))
        card.addView(Ui.gap(this, 8))
        card.addView(text(name, 15f, weight = 700))
        card.addView(text(hint, 13f, R.color.text_second))
        card.contentDescription = "$name. $hint"
        Ui.tap(card, 16) { onTap() }
        return card
    }

    /** Sinov rejimi: the parent's account seen as a grandparent sees it says so in one line. */
    private fun guardianNote(family: JSONObject?) {
        if (!uz.famillyapp.Dev.guardianView(this) || family?.optString("role") != "parent") return
        page.addView(text(tr("Buvi-bobo koʻrinishi: hamma narsa koʻrinadi, oʻzgartirish tugmalari yoʻq."), 13f, R.color.text_second))
        gap(12)
    }

    /** The foot of the home screen: the version. */
    private fun devEntry() {
        gap(20)
        page.addView(text(tr("Versiya {0}", Config.APP_VERSION), 12f, R.color.text_second).apply { gravity = Gravity.CENTER })
    }

    /** A small rounded label: the plan, a count of tasks, the points. */
    private fun chip(value: String, background: Int, color: Int): TextView =
        Ui.label(this, value, 13f, R.color.text, weight = 600).apply {
            setTextColor(color)
            this.background = android.graphics.drawable.GradientDrawable().apply {
                cornerRadius = Ui.dp(this@MainActivity, 12).toFloat()
                setColor(background)
            }
            setPadding(Ui.dp(this@MainActivity, 10), Ui.dp(this@MainActivity, 5), Ui.dp(this@MainActivity, 10), Ui.dp(this@MainActivity, 5))
        }

    /**
     * One child: a plain card (design v3: the same for every child, no colour by turn), the
     * child's letter on their own tint, the screen time on the ring, today's tasks, points, the
     * phone and the lock.
     */
    private fun childCard(child: JSONObject, index: Int, family: String): View {
        val ink = getColor(R.color.text)
        val faint = getColor(R.color.bg)
        val card = Ui.card(this, R.color.card, 20)
        Ui.tap(card, 20) {
            open(ChildActivity::class.java, "child" to child.optString("id"), "family" to family, "parent" to role, "phones" to phones, "plan" to plan)
        }

        val name = child.optString("name")
        val avatar = Ui.label(this, name.take(1).uppercase(), 22f, heading = true).apply {
            setTextColor(ink)
            gravity = Gravity.CENTER
            background = android.graphics.drawable.GradientDrawable().apply {
                shape = android.graphics.drawable.GradientDrawable.OVAL
                setColor(getColor(Ui.avatarColor(index % Ui.AVATAR_COLORS.size)))
            }
        }
        val words = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dp(this@MainActivity, 14), 0, Ui.dp(this@MainActivity, 8), 0)
        }
        words.addView(Ui.label(this, name, 20f, heading = true).apply { setTextColor(ink) })
        val locked = child.optString("locked_until").takeIf { it.isNotEmpty() && it != "null" }
        val status = when {
            locked != null -> tr("Qulflangan: {0} gacha", Texts.clock(locked))
            child.optBoolean("is_paired") -> tr("Telefon: {0}", Texts.ago(child.optString("last_seen_at")))
            else -> tr("Telefon ulanmagan")
        }
        words.addView(Ui.label(this, status, 14f, if (locked != null) R.color.danger else R.color.text_second, weight = 500))

        // The ring: today's screen time against today's limit (with the bonus for tasks).
        val used = child.optInt("used_seconds")
        val limit = if (child.isNull("limit_minutes")) null else child.optInt("limit_minutes")
        val ringBox = FrameLayout(this)
        val ring = Ring(this).apply {
            trackColor = getColor(R.color.line)
            arcColor = getColor(if (limit != null && used >= limit * 60) R.color.danger else R.color.brand)
            fraction = if (limit == null || limit == 0) (if (limit == 0) 1f else 0f) else used / (limit * 60f)
        }
        ringBox.addView(ring, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        val inside = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
        }
        // "1:05 / 2:00": until now "65 / 2 soat", minutes over hours, which read as a puzzle.
        inside.addView(Ui.label(this, Texts.hm(used), 17f, heading = true).apply {
            setTextColor(ink)
            gravity = Gravity.CENTER
        })
        val under = when {
            limit == null -> tr("limitsiz")
            used >= limit * 60 -> tr("tugadi")
            else -> "/ ${Texts.hm(limit * 60)}"
        }
        inside.addView(Ui.label(this, under, 10f, R.color.text_second, weight = 600).apply {
            gravity = Gravity.CENTER
        })
        ringBox.addView(inside, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        ringBox.contentDescription = tr("Bugun {0} ekran vaqti", Texts.minutes(used)) + if (limit != null) tr(", limit {0}", Texts.minutes(limit * 60)) else tr(", limitsiz")

        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        head.addView(avatar, LinearLayout.LayoutParams(Ui.dp(this, 52), Ui.dp(this, 52)))
        head.addView(words, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        head.addView(ringBox, LinearLayout.LayoutParams(Ui.dp(this, 80), Ui.dp(this, 80)))
        card.addView(head)
        card.addView(Ui.gap(this, 14))

        val total = child.optInt("tasks_total")
        val done = child.optInt("tasks_done")
        val waiting = child.optInt("tasks_waiting")
        val chips = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val taskLine = if (total == 0) tr("Bugun vazifa yoʻq") else tr("Vazifalar {0}/{1}", done, total) + if (waiting > 0) tr(" · {0} tekshiruvda", waiting) else ""
        chips.addView(chip(taskLine, faint, ink))
        chips.addView(View(this), LinearLayout.LayoutParams(Ui.dp(this, 8), 1))
        chips.addView(chip(tr("{0} ball", child.optInt("points_balance")), faint, ink))
        if (limit == null) {
            chips.addView(View(this), LinearLayout.LayoutParams(Ui.dp(this, 8), 1))
            chips.addView(chip(tr("Limitsiz"), faint, ink))
        }
        card.addView(chips)
        card.addView(Ui.gap(this, 12))
        card.addView(quick(child, family))
        return card
    }

    /**
     * A new child: the name, the age, the height and the weight on one form. The age decides the
     * games, the video lessons and the calories; height and weight may be left empty (then the
     * usual for the age is used) and filled in later in Bola haqida.
     */
    private fun addChild(family: String) {
        val nameField = field(tr("Masalan, Amir"), kind = Kind.NAME, max = 60)
        val ageField = field(tr("Masalan, 9"), kind = Kind.NUMBER)
        val heightField = field(tr("Masalan, 138 (ixtiyoriy)"), kind = Kind.NUMBER)
        val weightField = field(tr("Masalan, 32 (ixtiyoriy)"), kind = Kind.NUMBER)
        val form = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dp(this@MainActivity, 20), Ui.dp(this@MainActivity, 8), Ui.dp(this@MainActivity, 20), 0)
        }
        for ((label, input) in listOf(tr("Ismi") to nameField, tr("Yoshi") to ageField, tr("Boʻyi, sm") to heightField, tr("Vazni, kg") to weightField)) {
            form.addView(text(label, 13f, R.color.text_second, 600))
            form.addView(input)
            form.addView(Ui.gap(this, 10))
        }
        form.addView(text(tr("Yosh oʻyinlar, video darslar va kaloriya hisobiga kerak. Boʻy va vaznni keyin ham kiritsa boʻladi."), 12f, R.color.text_second))
        val scroll = android.widget.ScrollView(this).apply { addView(form) }
        val dialog = uz.famillyapp.Ask(this)
            .setTitle(tr("Bola qoʻshish"))
            .setView(scroll)
            .setPositiveButton(tr("Qoʻshish"), null)
            .setNegativeButton(tr("Bekor qilish"), null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val name = nameField.text.toString().trim()
                val age = ageField.text.toString().toIntOrNull()
                val height = heightField.text.toString().takeIf { it.isNotBlank() }?.toIntOrNull()
                val weight = weightField.text.toString().takeIf { it.isNotBlank() }?.toIntOrNull()
                val problem = when {
                    name.isEmpty() -> tr("Bolaning ismini yozing.")
                    age == null || age !in 2..17 -> tr("Yoshini yozing: 2 dan 17 gacha.")
                    heightField.text.isNotBlank() && (height == null || height !in 50..230) -> tr("Boʻy 50 dan 230 sm gacha boʻlsin.")
                    weightField.text.isNotBlank() && (weight == null || weight !in 5..200) -> tr("Vazn 5 dan 200 kg gacha boʻlsin.")
                    else -> null
                }
                if (problem != null) {
                    android.widget.Toast.makeText(this, problem, android.widget.Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                dialog.dismiss()
                val year = java.util.Calendar.getInstance().get(java.util.Calendar.YEAR) - age!!
                val body = JSONObject().put("name", name.take(60)).put("birth_year", year)
                if (height != null) body.put("height_cm", height)
                if (weight != null) body.put("weight_kg", weight)
                call("POST", "families/$family/children/", body) { reply ->
                    if (failed(reply)) return@call
                    openWith(tr("{0} qoʻshildi. Endi uning telefonini ulang.", name), PairActivity::class.java, "child" to reply.obj?.optString("id").orEmpty(), "name" to name)
                }
            }
        }
        dialog.window?.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE)
        nameField.requestFocus()
        dialog.show()
    }

    /** First start: make a family (with the first child), or join one with an invite code. */
    private fun noFamily() {
        val card = Ui.card(this, radiusDp = 20)
        card.addView(Ui.label(this, tr("Oila yarating"), 20f, heading = true))
        card.addView(Ui.gap(this, 4))
        card.addView(text(tr("Vazifa, sovgʻa va qoidalar oilaga tegishli. Ikkinchi ota-ona va buvi-bobo keyin taklif kodi bilan qoʻshiladi."), 14f, R.color.text_second))
        card.addView(Ui.gap(this, 14))
        val familyName = field(tr("Oila nomi, masalan Xalilovlar"), kind = Kind.NAME, max = 80)
        card.addView(familyName)
        card.addView(Ui.gap(this, 10))
        val childName = field(tr("Birinchi bolaning ismi"), kind = Kind.NAME, max = 60)
        card.addView(childName)
        card.addView(Ui.gap(this, 10))
        val childAge = field(tr("Uning yoshi, masalan 9"), kind = Kind.NUMBER)
        card.addView(childAge)
        card.addView(Ui.gap(this, 14))
        card.addView(Ui.button(this, tr("Yaratish")) {
            val family = familyName.text.toString().trim()
            val child = childName.text.toString().trim()
            if (family.isEmpty()) {
                notice(tr("Oila nomini yozing"), error = true)
                return@button
            }
            if (creating) return@button
            creating = true
            work({
                val made = Api.call(this, "POST", "families/", JSONObject().put("name", family.take(80)))
                val id = made.obj?.optString("id").orEmpty()
                val age = childAge.text.toString().toIntOrNull()?.takeIf { it in 2..17 }
                val first = JSONObject().put("name", child.take(60))
                if (age != null) first.put("birth_year", java.util.Calendar.getInstance().get(java.util.Calendar.YEAR) - age)
                if (made.ok && child.isNotEmpty()) Api.call(this, "POST", "families/$id/children/", first)
                made
            }) { made ->
                creating = false
                if (failed(made)) return@work
                Session.setFamily(this, made.obj?.optString("id").orEmpty())
                shown = ""
                load()
            }
        })
        page.addView(card)
        gap(14)
        val join = Ui.card(this, R.color.brand_tint, 20)
        join.addView(text(tr("Taklif kodingiz bormi?"), 17f, weight = 700))
        join.addView(text(tr("Oilangizdagi ota-ona bergan 8 belgili kod."), 14f, R.color.text_second))
        join.addView(Ui.gap(this, 10))
        val code = field("K7MX2QPA", kind = Kind.INVITE, fill = R.color.card)
        join.addView(code)
        join.addView(Ui.gap(this, 10))
        join.addView(Ui.button(this, tr("Qoʻshilish")) {
            val value = code.text.toString().filter { it.isLetterOrDigit() }.uppercase()
            if (value.length != 8) {
                notice(tr("Kod 8 ta belgidan iborat"), error = true)
                return@button
            }
            call("POST", "invites/accept/", JSONObject().put("code", value)) { reply ->
                if (failed(reply)) return@call
                Session.setFamily(this, reply.obj?.optString("family").orEmpty())
                notice(tr("Oilaga qoʻshildingiz"))
                shown = ""
                load()
            }
        })
        page.addView(join)
    }
}
