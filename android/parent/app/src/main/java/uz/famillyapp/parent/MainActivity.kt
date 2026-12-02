package uz.famillyapp.parent

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.widget.LinearLayout
import org.json.JSONArray
import org.json.JSONObject

/**
 * The home screen: the family, its children with their phones and points, what waits for a review
 * and new alerts. With no family yet: make one, or join one with an invite code.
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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        loading("Birga", back = false)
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
        val pending: Int,
        val unseen: Int,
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
            // Asked for while one is on its way (the family was switched): one more after it.
            if (asked) again = true
            return
        }
        busy = true
        work({
            val me = Api.call(this, "GET", "me/")
            val families = Api.call(this, "GET", "families/")
            if (!families.ok) return@work Home(null, JSONArray(), 0, 0, families)
            val list = families.arr
            val family = pick(list)
            var pending = 0
            var unseen = 0
            if (family != null) {
                val id = family.optString("id")
                pending = Api.call(this, "GET", "families/$id/submissions/").arr.length()
                unseen = Api.call(this, "GET", "families/$id/alerts/?unseen=true").obj?.optInt("unseen_count") ?: 0
            }
            Home(me.obj, list, pending, unseen, null, me.text + list.toString() + pending + "/" + unseen)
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
        clear()
        val name = home.me?.optString("full_name").orEmpty()
        title(if (name.isNotEmpty()) "Salom, $name!" else "Salom!", back = false)
        if (family == null) {
            noFamily()
            return
        }
        val id = family.optString("id")
        val parent = family.optString("role") == "parent"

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
        val plan = family.optJSONObject("plan")
        // How many phones one child may have on this plan ("" = no limit): the child's screen
        // offers to connect one more only while there is room.
        val limits = plan?.optJSONObject("limits")
        val phones = when {
            limits == null -> "1"
            limits.isNull("devices_per_child") -> ""
            else -> limits.optInt("devices_per_child").toString()
        }
        val role = if (parent) "1" else "0"
        val top = Ui.card(this, R.color.brand, 28)
        top.addView(Ui.label(this, family.optString("name"), 22f, R.color.on_brand, heading = true))
        val until = plan?.optString("ends_at").orEmpty()
        val planLine = (plan?.optString("name") ?: "Bepul") + if (until.isNotEmpty() && until != "null") " · ${Texts.time(until)} gacha" else ""
        top.addView(Ui.label(this, planLine, 14f, R.color.brand_tint, weight = 600))
        page.addView(top)
        gap(12)

        if (home.pending > 0) {
            val card = Ui.card(this, R.color.saffron_tint).apply {
                isClickable = true
                setOnClickListener { open(ReviewActivity::class.java, "family" to id) }
            }
            card.addView(text("Tekshirish kutmoqda: ${home.pending}", 17f, R.color.text, 700))
            card.addView(text("Bolalar topshirgan vazifalar. Tasdiqlasangiz ball va bonus daqiqa beriladi  ›", 14f, R.color.text_second))
            page.addView(card)
            gap(12)
        }
        if (home.unseen > 0) {
            val card = Ui.card(this, R.color.card).apply {
                isClickable = true
                setOnClickListener { open(AlertsActivity::class.java, "family" to id, "parent" to role, "phones" to phones) }
            }
            card.addView(text("Yangi ogohlantirish: ${home.unseen}", 17f, R.color.danger, 700))
            card.addView(text("SOS, jim qolgan telefon yoki oʻchirilgan himoya  ›", 14f, R.color.text_second))
            page.addView(card)
            gap(12)
        }

        section("Bolalar")
        val children = family.optJSONArray("children") ?: JSONArray()
        val tints = listOf(R.color.saffron, R.color.teal_tint, R.color.brand_tint)
        for (i in 0 until children.length()) {
            val child = children.getJSONObject(i)
            val card = Ui.card(this).apply {
                isClickable = true
                setOnClickListener {
                    open(ChildActivity::class.java, "child" to child.optString("id"), "family" to id, "parent" to role, "phones" to phones)
                }
            }
            val words = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(Ui.dp(this@MainActivity, 14), 0, 0, 0)
            }
            words.addView(text(child.optString("name"), 18f, weight = 700))
            val phone = if (child.optBoolean("is_paired")) {
                "Telefon: " + Texts.ago(child.optString("last_seen_at"))
            } else {
                "Telefon ulanmagan"
            }
            words.addView(text(phone, 14f, if (child.optBoolean("is_paired")) R.color.text_second else R.color.danger))
            val points = Ui.label(this, child.optInt("points_balance").toString(), 20f, heading = true).apply {
                gravity = Gravity.CENTER
                background = Ui.rounded(this@MainActivity, R.color.saffron_tint, 14)
                setPadding(Ui.dp(this@MainActivity, 12), Ui.dp(this@MainActivity, 6), Ui.dp(this@MainActivity, 12), Ui.dp(this@MainActivity, 6))
                contentDescription = "Ball"
            }
            card.addView(row(avatar(child.optString("name"), tints[i % tints.size]), words.also {
                it.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }, points))
            page.addView(card)
            gap(10)
        }
        if (children.length() == 0) {
            page.addView(text("Hali bola qoʻshilmagan.", 15f, R.color.text_second))
            gap(10)
        }
        if (parent) {
            page.addView(Ui.button(this, "Bola qoʻshish", primary = false) { addChild(id) })
            gap(10)
        }
        page.addView(Ui.button(this, "Oila, taklif va sozlamalar", primary = false) { open(FamilyActivity::class.java, "family" to id) })
        gap(24)
        page.addView(text("Versiya ${Config.APP_VERSION}", 12f, R.color.text_second).apply { gravity = Gravity.CENTER })
    }

    private fun addChild(family: String) {
        ask("Bolaning ismi", "Masalan, Amir", "Qoʻshish") { name ->
            if (name.isEmpty()) return@ask
            call("POST", "families/$family/children/", JSONObject().put("name", name.take(60))) { reply ->
                if (failed(reply)) return@call
                toast("$name qoʻshildi. Endi uning telefonini ulang.")
                open(PairActivity::class.java, "child" to reply.obj?.optString("id").orEmpty(), "name" to name)
            }
        }
    }

    /** First start: make a family (with the first child), or join one with an invite code. */
    private fun noFamily() {
        val card = Ui.card(this, radiusDp = 28)
        card.addView(text("Oila yarating", 18f, weight = 700))
        card.addView(text("Vazifa, sovgʻa va qoidalar oilaga tegishli. Ikkinchi ota-ona va buvi-bobo keyin taklif kodi bilan qoʻshiladi.", 14f, R.color.text_second))
        card.addView(Ui.gap(this, 12))
        val familyName = field("Oila nomi, masalan Xalilovlar").apply { background = Ui.rounded(this@MainActivity, R.color.bg, 14) }
        card.addView(familyName)
        card.addView(Ui.gap(this, 10))
        val childName = field("Birinchi bolaning ismi").apply { background = Ui.rounded(this@MainActivity, R.color.bg, 14) }
        card.addView(childName)
        card.addView(Ui.gap(this, 14))
        card.addView(Ui.button(this, "Yaratish") {
            val family = familyName.text.toString().trim()
            val child = childName.text.toString().trim()
            if (family.isEmpty()) {
                toast("Oila nomini yozing")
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
        val code = field("K7MX2QPA")
        join.addView(code)
        join.addView(Ui.gap(this, 10))
        join.addView(Ui.button(this, "Qoʻshilish") {
            val value = code.text.toString().filter { it.isLetterOrDigit() }.uppercase()
            if (value.length != 8) {
                toast("Kod 8 ta belgidan iborat")
                return@button
            }
            call("POST", "invites/accept/", JSONObject().put("code", value)) { reply ->
                if (failed(reply)) return@call
                Session.setFamily(this, reply.obj?.optString("family").orEmpty())
                toast("Oilaga qoʻshildingiz")
                shown = ""
                load()
            }
        })
        page.addView(join)
    }
}
