package uz.famillyapp.parent

import uz.famillyapp.R
import uz.famillyapp.Ui

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import org.json.JSONArray
import org.json.JSONObject

/**
 * The home screen of design v2: a big coloured card for every child with today's screen time on
 * a ring, tasks and points; what waits for the parent above them; the bottom menu. With no
 * family yet: make one, or join one with an invite code.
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

    /** What the bottom menu hands on: set at every drawing. */
    private var familyId = ""
    private var role = "0"
    private var phones = "1"
    private var me = ""
    private var plan = "free"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        loading("Birga", back = false)
        tabs(Tab.HOME) {
            listOf("family" to familyId, "parent" to role, "phones" to phones, "me" to me, "plan" to plan)
        }
    }

    override fun onResume() {
        super.onResume()
        // Back from another screen something may have changed (a phone approved, a review done).
        shown = ""
        if (Session.signedIn(this)) handler.post(refresher)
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
        if (home.problem != null) {
            // A failed refresh keeps what is on the screen; only an empty screen shows the reason.
            if (!drawn) trouble("Birga", home.problem, back = false) { load() }
            return
        }
        if (home.fingerprint == shown) return
        shown = home.fingerprint
        drawn = true
        val family = pick(home.families)
        me = home.me?.optString("id").orEmpty()
        home.me?.let { Session.setStaff(this, it.optBoolean("is_staff")) }
        clear()
        val name = home.me?.optString("full_name").orEmpty().trim().substringBefore(' ')
        title(if (name.isNotEmpty()) "Salom, $name!" else "Salom!", back = false)
        if (family == null) {
            familyId = ""
            noFamily()
            devEntry()
            return
        }
        val id = family.optString("id")
        val parent = family.optString("role") == "parent"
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
            Ui.tap(card, 22) { open(ReviewActivity::class.java, "family" to id) }
            card.addView(text("Tekshirish kutmoqda: $pending", 17f, R.color.text, 700))
            card.addView(text("Bolalar topshirgan vazifalar. Tasdiqlasangiz ball va bonus daqiqa beriladi  ›", 14f, R.color.text_second))
            page.addView(card)
            gap(12)
        }
        val unseen = overview.optInt("unseen_alerts")
        if (unseen > 0) {
            val card = Ui.card(this, R.color.card)
            Ui.tap(card, 22) { open(AlertsActivity::class.java, "family" to id, "parent" to role, "phones" to phones) }
            card.addView(text("Yangi ogohlantirish: $unseen", 17f, R.color.danger, 700))
            card.addView(text("SOS, jim qolgan telefon yoki oʻchirilgan himoya  ›", 14f, R.color.text_second))
            page.addView(card)
            gap(12)
        }

        // --- The children ---
        section("Bolalar")
        val children = overview.optJSONArray("children") ?: JSONArray()
        for (i in 0 until children.length()) {
            page.addView(childCard(children.getJSONObject(i), i, id))
            gap(12)
        }
        if (children.length() == 0) {
            val empty = Ui.card(this, radiusDp = 28)
            empty.addView(text("Hali bola qoʻshilmagan", 17f, weight = 700))
            empty.addView(text("Bolani qoʻshing va uning telefonini ulang: shunda vazifa, ekran vaqti va joylashuv shu yerda koʻrinadi.", 14f, R.color.text_second))
            page.addView(empty)
            gap(12)
        }
        if (parent) page.addView(Ui.button(this, "Bola qoʻshish", primary = children.length() == 0) { addChild(id) })
        devEntry()
    }

    /** The foot of the home screen: the version, and for a developer the way to the other part (see Dev). */
    private fun devEntry() {
        gap(20)
        if (uz.famillyapp.Dev.on(this)) {
            page.addView(Ui.button(this, "Sinov rejimi", primary = false) { open(uz.famillyapp.DevActivity::class.java) })
            gap(10)
        }
        page.addView(text("Versiya ${Config.APP_VERSION}", 12f, R.color.text_second).apply { gravity = Gravity.CENTER })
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
     * One child: the card's colour by turn (brand blue, teal, saffron, as in design v2), the
     * screen time on the ring, today's tasks, points, the phone and the lock.
     */
    private fun childCard(child: JSONObject, index: Int, family: String): View {
        val colors = listOf(R.color.brand, R.color.teal, R.color.saffron)
        val surface = colors[index % colors.size]
        // White on the blue card; the dark ink on teal and saffron, where white cannot be read.
        val ink = getColor(if (surface == R.color.brand) R.color.on_brand else R.color.on_saffron)
        val faint = (ink and 0x00FFFFFF) or 0x2E000000
        val card = Ui.card(this, surface, 28)
        Ui.tap(card, 28, onDark = surface == R.color.brand) {
            open(ChildActivity::class.java, "child" to child.optString("id"), "family" to family, "parent" to role, "phones" to phones, "plan" to plan)
        }

        val name = child.optString("name")
        val avatar = Ui.label(this, name.take(1).uppercase(), 22f, heading = true).apply {
            setTextColor(ink)
            gravity = Gravity.CENTER
            background = android.graphics.drawable.GradientDrawable().apply {
                shape = android.graphics.drawable.GradientDrawable.OVAL
                setColor(faint)
            }
        }
        val words = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dp(this@MainActivity, 14), 0, Ui.dp(this@MainActivity, 8), 0)
        }
        words.addView(Ui.label(this, name, 20f, heading = true).apply { setTextColor(ink) })
        val locked = child.optString("locked_until").takeIf { it.isNotEmpty() && it != "null" }
        val status = when {
            locked != null -> "Qulflangan: ${Texts.clock(locked)} gacha"
            child.optBoolean("is_paired") -> "Telefon: " + Texts.ago(child.optString("last_seen_at"))
            else -> "Telefon ulanmagan"
        }
        words.addView(Ui.label(this, status, 14f, weight = 500).apply { setTextColor(ink) })

        // The ring: today's screen time against today's limit (with the bonus for tasks).
        val used = child.optInt("used_seconds")
        val limit = if (child.isNull("limit_minutes")) null else child.optInt("limit_minutes")
        val ringBox = FrameLayout(this)
        val ring = Ring(this).apply {
            trackColor = faint
            arcColor = ink
            fraction = if (limit == null || limit == 0) (if (limit == 0) 1f else 0f) else used / (limit * 60f)
        }
        ringBox.addView(ring, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        val inside = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
        }
        inside.addView(Ui.label(this, "${used / 60}", 18f, heading = true).apply {
            setTextColor(ink)
            gravity = Gravity.CENTER
        })
        val under = when {
            limit == null -> "daq"
            used >= limit * 60 -> "tugadi"
            else -> "/ ${Texts.minutes(limit * 60)}"
        }
        inside.addView(Ui.label(this, under, 10f, weight = 600).apply {
            setTextColor(ink)
            gravity = Gravity.CENTER
        })
        ringBox.addView(inside, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        ringBox.contentDescription = "Bugun ${Texts.minutes(used)} ekran vaqti" + if (limit != null) ", limit ${Texts.minutes(limit * 60)}" else ", limitsiz"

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
        val taskLine = if (total == 0) "Bugun vazifa yoʻq" else "Vazifalar $done/$total" + if (waiting > 0) " · $waiting tekshiruvda" else ""
        chips.addView(chip(taskLine, faint, ink))
        chips.addView(View(this), LinearLayout.LayoutParams(Ui.dp(this, 8), 1))
        chips.addView(chip("${child.optInt("points_balance")} ball", faint, ink))
        if (limit == null) {
            chips.addView(View(this), LinearLayout.LayoutParams(Ui.dp(this, 8), 1))
            chips.addView(chip("Limitsiz", faint, ink))
        }
        card.addView(chips)
        return card
    }

    private fun addChild(family: String) {
        ask("Bolaning ismi", "Masalan, Amir", "Qoʻshish", Kind.NAME) { name ->
            if (name.isEmpty()) return@ask
            call("POST", "families/$family/children/", JSONObject().put("name", name.take(60))) { reply ->
                if (failed(reply)) return@call
                openWith("$name qoʻshildi. Endi uning telefonini ulang.", PairActivity::class.java, "child" to reply.obj?.optString("id").orEmpty(), "name" to name)
            }
        }
    }

    /** First start: make a family (with the first child), or join one with an invite code. */
    private fun noFamily() {
        val card = Ui.card(this, radiusDp = 28)
        card.addView(Ui.label(this, "Oila yarating", 20f, heading = true))
        card.addView(Ui.gap(this, 4))
        card.addView(text("Vazifa, sovgʻa va qoidalar oilaga tegishli. Ikkinchi ota-ona va buvi-bobo keyin taklif kodi bilan qoʻshiladi.", 14f, R.color.text_second))
        card.addView(Ui.gap(this, 14))
        val familyName = field("Oila nomi, masalan Xalilovlar", kind = Kind.NAME)
        card.addView(familyName)
        card.addView(Ui.gap(this, 10))
        val childName = field("Birinchi bolaning ismi", kind = Kind.NAME)
        card.addView(childName)
        card.addView(Ui.gap(this, 14))
        card.addView(Ui.button(this, "Yaratish") {
            val family = familyName.text.toString().trim()
            val child = childName.text.toString().trim()
            if (family.isEmpty()) {
                notice("Oila nomini yozing", error = true)
                return@button
            }
            if (creating) return@button
            creating = true
            work({
                val made = Api.call(this, "POST", "families/", JSONObject().put("name", family.take(80)))
                val id = made.obj?.optString("id").orEmpty()
                if (made.ok && child.isNotEmpty()) Api.call(this, "POST", "families/$id/children/", JSONObject().put("name", child.take(60)))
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
        val join = Ui.card(this, R.color.brand_tint, 28)
        join.addView(text("Taklif kodingiz bormi?", 17f, weight = 700))
        join.addView(text("Oilangizdagi ota-ona bergan 8 belgili kod.", 14f, R.color.text_second))
        join.addView(Ui.gap(this, 10))
        val code = field("K7MX2QPA", kind = Kind.INVITE, fill = R.color.card)
        join.addView(code)
        join.addView(Ui.gap(this, 10))
        join.addView(Ui.button(this, "Qoʻshilish") {
            val value = code.text.toString().filter { it.isLetterOrDigit() }.uppercase()
            if (value.length != 8) {
                notice("Kod 8 ta belgidan iborat", error = true)
                return@button
            }
            call("POST", "invites/accept/", JSONObject().put("code", value)) { reply ->
                if (failed(reply)) return@call
                Session.setFamily(this, reply.obj?.optString("family").orEmpty())
                notice("Oilaga qoʻshildingiz")
                shown = ""
                load()
            }
        })
        page.addView(join)
    }
}
