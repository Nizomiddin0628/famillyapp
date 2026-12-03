package uz.famillyapp

import android.app.Activity
import android.content.Context
import android.content.pm.ApplicationInfo
import android.os.Build
import android.os.Bundle
import android.widget.LinearLayout
import android.widget.TextView
import org.json.JSONObject
import uz.famillyapp.child.HeartbeatReceiver
import uz.famillyapp.child.Journal
import uz.famillyapp.child.Store
import uz.famillyapp.child.Sync
import uz.famillyapp.parent.Api
import uz.famillyapp.parent.Config
import uz.famillyapp.parent.Reply
import uz.famillyapp.parent.Screen
import uz.famillyapp.parent.Session
import uz.famillyapp.parent.Texts

/**
 * The developer's mode: both parts of the app on one phone, to try everything without a second
 * phone. Families never see it. It is on in a debug build (the APK made on the developer's
 * computer) and for a signed-in adult marked as staff in the admin ("Staff status"), so the team
 * keeps it in the build that comes from Google Play too.
 *
 * With it a phone may be a parent's (signed in) and a child's (connected) at once, and the app
 * opens in the part it was left in. Without it the rule of [Role.screen] stands: a connected
 * child's phone is always the child's.
 */
object Dev {
    fun on(context: Context): Boolean = debugBuild(context) || Session.staff(context)

    fun debugBuild(context: Context): Boolean = (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0

    /** From a screen of the child part: to the parent part (its sign-in when no adult is signed in here). */
    fun toParent(activity: Activity) = Role.switchTo(activity, Role.PARENT)
}

/**
 * "Sinov rejimi": go to the parent part or to the child part. The child part needs this phone to
 * be a child's phone, so one tap connects it: the pairing code, its use and the parent's approval
 * all happen here, with the same requests the two parts send on two phones.
 */
class DevActivity : Screen() {
    private var connecting = false
    private var progress: TextView? = null

    private class State(val me: JSONObject?, val family: JSONObject?, val problem: Reply?)

    private class Outcome(val ok: Boolean, val message: String = "")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        loading("Sinov rejimi")
    }

    override fun onResume() {
        super.onResume()
        if (!Session.signedIn(this)) return // the sign-in screen is on its way (see Screen)
        if (!Dev.on(this)) {
            finish()
            return
        }
        if (!connecting) load()
    }

    private fun load() {
        work({
            val me = Api.call(this, "GET", "me/")
            val families = Api.call(this, "GET", "families/")
            if (!families.ok) return@work State(null, null, families)
            val list = (0 until families.arr.length()).map { families.arr.getJSONObject(it) }
            val saved = Session.family(this)
            State(me.obj, list.firstOrNull { it.optString("id") == saved } ?: list.firstOrNull(), null)
        }) { show(it) }
    }

    private fun show(state: State) {
        if (state.problem != null) {
            trouble("Sinov rejimi", state.problem) { load() }
            return
        }
        state.me?.let { Session.setStaff(this, it.optBoolean("is_staff")) }
        clear()
        title("Sinov rejimi")
        page.addView(text("Bu ekranni faqat ishlab chiquvchi koʻradi, oilalarda u yoʻq. Bitta telefonda ikkala boʻlimni sinash uchun.", 15f, R.color.text_second))
        gap(16)

        page.addView(choice("Ota-ona boʻlimi", "Oila, vazifalar, qoidalar, tekshirish, sovgʻalar.", R.color.brand, R.color.on_brand) {
            Role.switchTo(this, Role.PARENT)
        })
        gap(12)

        when (Store.status(this)) {
            Store.ACTIVE -> {
                val name = Store.childName(this).ifEmpty { "bola" }
                page.addView(choice("Bola boʻlimi", "Bu telefon «$name»ning telefoni sifatida ulangan.", R.color.saffron, R.color.on_saffron) {
                    Role.switchTo(this, Role.CHILD)
                })
                gap(10)
                page.addView(text("Limit, qulf va yopiq ilovalar shu telefonning oʻziga ham taʼsir qiladi. Uzish: Ota-ona boʻlimi, bola, «Telefonni uzish».", 14f, R.color.text_second))
            }
            Store.PENDING -> {
                page.addView(choice("Bola boʻlimi", "Ulash boshlangan, ota-ona tasdigʻi kutilmoqda.", R.color.saffron, R.color.on_saffron) {
                    Role.switchTo(this, Role.CHILD)
                })
            }
            else -> connectCard(state.family)
        }

        gap(20)
        section("Holat")
        val me = state.me
        val who = listOf(me?.optString("full_name").orEmpty(), me?.optString("phone").orEmpty()).filter { it.isNotEmpty() }.joinToString(" · ")
        val reason = listOfNotNull(
            "sinov uchun yigʻilgan ilova (debug)".takeIf { Dev.debugBuild(this) },
            "xodim hisobi".takeIf { Session.staff(this) },
        ).joinToString(", ")
        val info = Ui.card(this)
        info.addView(text("Kirgan: $who", 14f))
        info.addView(text("Sinov rejimi sababi: $reason", 14f))
        info.addView(text("Server: ${Config.HOST.removePrefix("https://")}", 14f))
        info.addView(text("Versiya: $APP_VERSION", 14f))
        page.addView(info)
    }

    /** This phone is not a child's yet: a button for every child of the family. */
    private fun connectCard(family: JSONObject?) {
        val card = Ui.card(this, R.color.saffron_tint, 28)
        card.addView(Ui.label(this, "Bola boʻlimi", 20f, heading = true, weight = 600))
        card.addView(Ui.gap(this, 4))
        val children = family?.optJSONArray("children")
        val parent = family?.optString("role") == "parent"
        when {
            family == null || children == null || children.length() == 0 ->
                card.addView(text("Avval Ota-ona boʻlimida oila yarating va bola qoʻshing: bu telefon oʻsha bolaning telefoni sifatida ulanadi.", 14f))
            !parent ->
                card.addView(text("Telefonni faqat ota-ona ulay oladi. Bu hisob oilada kuzatuvchi.", 14f))
            else -> {
                card.addView(text("Bola boʻlimini koʻrish uchun shu telefon bolaning telefoni sifatida ulanadi. Kod va tasdiq oʻzi bajariladi.", 14f))
                progress = text("", 14f, R.color.text, 600).apply { visibility = android.view.View.GONE }
                card.addView(progress)
                for (i in 0 until children.length()) {
                    val child = children.getJSONObject(i)
                    val name = child.optString("name")
                    card.addView(Ui.gap(this, 10))
                    card.addView(Ui.button(this, "«$name» sifatida ulash") {
                        confirm(
                            "Bu telefon «$name»ning telefoni sifatida ulanadi. Unga qoʻyilgan limit, qulf va yopiq ilovalar shu telefonga ham taʼsir qiladi. Keyin Ota-ona boʻlimida uzsa boʻladi.",
                            "Ulash",
                        ) { connect(child.optString("id")) }
                    })
                }
            }
        }
        page.addView(card)
    }

    private fun connect(child: String) {
        if (connecting) return
        connecting = true
        progress?.apply {
            this.text = "Ulanmoqda…"
            visibility = android.view.View.VISIBLE
        }
        work({ pair(child) }) { outcome ->
            connecting = false
            if (!outcome.ok) {
                notice(outcome.message, error = true)
                load()
                return@work
            }
            if (Store.status(this) == Store.ACTIVE) {
                HeartbeatReceiver.schedule(this)
                Sync.all(this)
            }
            // The child part goes on from here: the permissions, then its home screen.
            Role.switchTo(this, Role.CHILD)
        }
    }

    private fun refused(step: String, reply: Reply): Outcome {
        val detail = Texts.detail(reply)
        return Outcome(false, "$step. " + Texts.problem(reply) + if (detail.isNotEmpty()) "\n$detail" else "")
    }

    private fun pendingIds(reply: Reply): Set<String> =
        (0 until reply.arr.length()).map { reply.arr.getJSONObject(it) }
            .filter { it.optString("status") == "pending" }
            .map { it.optString("id") }
            .toSet()

    /**
     * The three steps of pairing, one after another, on a background thread: the parent takes a
     * code, the child part uses it, the parent approves the phone that used it.
     */
    private fun pair(child: String): Outcome {
        val before = Api.call(this, "GET", "children/$child/devices/")
        if (!before.ok) return refused("Telefonlar roʻyxati olinmadi", before)
        val code = Api.call(this, "POST", "children/$child/pairing-code/")
        if (!code.ok) return refused("Ulash kodi olinmadi", code)

        val body = JSONObject()
            .put("code", code.obj?.optString("code").orEmpty())
            .put("platform", "android")
            .put("manufacturer", Build.MANUFACTURER.orEmpty().take(40))
            .put("model", Build.MODEL.orEmpty().take(60))
            .put("os_version", (Build.VERSION.RELEASE ?: "").take(20))
            .put("app_version", APP_VERSION)
        val used = uz.famillyapp.child.Api.call("POST", "pair/", body = body)
        val token = used.json?.optString("device_token").orEmpty()
        if (used.status != 201 || token.isEmpty()) {
            val why = if (used.offline) "serverdan javob kelmadi" else "server javobi ${used.status} ${used.code}".trim()
            return Outcome(false, "Bola qismi kodni ishlata olmadi: $why.")
        }
        Store.setPending(this, token)
        Journal.add(this, "PAIR", "developer mode: code accepted")

        val after = Api.call(this, "GET", "children/$child/devices/")
        val mine = (pendingIds(after) - pendingIds(before)).firstOrNull()
        if (!after.ok || mine == null) {
            Store.clearPairing(this)
            return if (after.ok) Outcome(false, "Ulangan telefon roʻyxatda topilmadi. Qayta urinib koʻring.") else refused("Telefonlar roʻyxati olinmadi", after)
        }
        val approved = Api.call(this, "POST", "devices/$mine/approve/")
        if (!approved.ok) {
            // Most often the plan's limit: the child already has a phone. Nothing is left half-done.
            Api.call(this, "DELETE", "devices/$mine/")
            Store.clearPairing(this)
            return refused("Telefon tasdiqlanmadi", approved)
        }

        // When this last answer does not come, the phone stays "waiting" and the child part's
        // own pairing screen finishes the job the moment it opens.
        val me = uz.famillyapp.child.Api.call("GET", "device/me/", token)
        val json = me.json
        if (me.status == 200 && json != null && json.optString("status") == Store.ACTIVE) {
            val family = json.optJSONObject("family")
            Store.setActive(
                this,
                json.optJSONObject("child")?.optString("name").orEmpty(),
                family?.optString("name").orEmpty(),
                family?.optString("timezone").orEmpty(),
            )
            Journal.add(this, "PAIR", "developer mode: approved")
        }
        return Outcome(true)
    }

    /** A big coloured card, as on the start screen. */
    private fun choice(title: String, line: String, surface: Int, ink: Int, onPick: () -> Unit): LinearLayout {
        val card = Ui.card(this, surface, 28)
        card.setPadding(Ui.dp(this, 22), Ui.dp(this, 20), Ui.dp(this, 22), Ui.dp(this, 20))
        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
        }
        head.addView(Ui.label(this, title, 20f, ink, heading = true, weight = 600), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        head.addView(Ui.label(this, "›", 28f, ink, weight = 600))
        card.addView(head)
        card.addView(Ui.gap(this, 4))
        card.addView(Ui.label(this, line, 15f, ink))
        card.contentDescription = "$title. $line"
        Ui.tap(card, 28, onDark = surface == R.color.brand) { onPick() }
        return card
    }
}
