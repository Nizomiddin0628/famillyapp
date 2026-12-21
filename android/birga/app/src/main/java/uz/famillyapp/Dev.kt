package uz.famillyapp

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import org.json.JSONObject
import uz.famillyapp.child.HeartbeatReceiver
import uz.famillyapp.child.Journal
import uz.famillyapp.child.Store
import uz.famillyapp.child.Sync
import uz.famillyapp.parent.Api
import uz.famillyapp.parent.Config
import uz.famillyapp.parent.LoginActivity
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

    /**
     * True on a developer's phone that is a child's phone and was moved to the parent part: the
     * child's rules (GuardService) wait then, so the developer's own phone is never blocked while
     * they act as the parent. Back in the child part, the rules hold again.
     */
    fun parentOnTop(context: Context): Boolean =
        on(context) && Role.get(context) == Role.PARENT && Session.signedIn(context) &&
            Store.status(context) != Store.NONE && parentUnlocked(context)

    /**
     * The adult's code (or fingerprint) was given since the phone moved to the parent part. Until
     * then the child's rules stay on: a child who taps «Ota-ona» and leaves the code screen with
     * the Home key must not get a phone with no rules.
     */
    private fun parentUnlocked(context: Context): Boolean = prefs(context).getBoolean("parent_unlocked", false)

    /** The lock was opened (PinActivity). */
    fun markParentUnlocked(context: Context) {
        prefs(context).edit().putBoolean("parent_unlocked", true).apply()
    }

    /** The phone changed part: the code is needed again before the child's rules wait. */
    fun forgetParentUnlocked(context: Context) {
        prefs(context).edit().putBoolean("parent_unlocked", false).apply()
    }

    fun debugBuild(context: Context): Boolean = (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0

    /** From a screen of the child part: the developer's screen (its sign-in when no adult is signed in here). */
    fun open(activity: Activity) {
        activity.startActivity(Intent(activity, DevActivity::class.java))
    }

    const val AS_PARENT = "parent"
    const val AS_GUARDIAN = "guardian"
    const val AS_CHILD = "child"

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences("dev_view", Context.MODE_PRIVATE)

    /**
     * The parent's own account shown as a grandparent sees it: the same family, nothing to change.
     * Only on this phone and only in the developer's mode; the server still knows a parent.
     */
    fun guardianView(context: Context): Boolean = on(context) && prefs(context).getBoolean("guardian", false)

    private fun setGuardianView(context: Context, value: Boolean) {
        prefs(context).edit().putBoolean("guardian", value).apply()
    }

    // --- The account switch of the profile menu (Accounts), one tap each -------------------------

    /** The parent part with the signed-in account (the sign-in first when there is none). */
    fun asParent(activity: Activity) {
        if (!Session.signedIn(activity)) {
            open(activity)
            return
        }
        setGuardianView(activity, false)
        Role.switchTo(activity, Role.PARENT)
    }

    /** The parent's own account seen as a grandparent sees it: everything, nothing to change. */
    fun asGuardianView(activity: Activity) {
        if (!Session.signedIn(activity)) {
            open(activity)
            return
        }
        setGuardianView(activity, true)
        Role.switchTo(activity, Role.PARENT)
    }

    /**
     * The child part as [name]: at once when this phone is already that child's; else the
     * developer's screen connects it to that child (and lets go of the child it was before).
     */
    fun asChild(activity: Activity, child: String, name: String) {
        val status = Store.status(activity)
        if ((status == Store.ACTIVE && Store.childName(activity) == name) || (status == Store.PENDING && child.isEmpty())) {
            Role.switchTo(activity, Role.CHILD)
            return
        }
        if (child.isEmpty()) {
            Toast.makeText(activity, tr("Avval shu telefonni bolaning telefoni sifatida ulang"), Toast.LENGTH_LONG).show()
            open(activity)
            return
        }
        activity.startActivity(Intent(activity, DevActivity::class.java).putExtra(DevActivity.EXTRA_CHILD, child))
    }

    /** Another adult of the family (a grandparent, the other parent): their kept sign-in or the sign-in with their number. */
    fun asAdult(activity: Activity, phone: String) {
        activity.startActivity(Intent(activity, DevActivity::class.java).putExtra(DevActivity.EXTRA_PHONE, phone))
    }
}

/**
 * The developer's accounts on this phone. The test family's two adults (backend/families/demo.py)
 * sign in with the fixed code the developer gave them on the server (set-test-code.sh --demo).
 * A sign-in is kept here when the developer moves to another account, so moving back is one tap.
 */
object DevAccounts {
    const val PARENT = "+998000000001"
    const val GUARDIAN = "+998000000002"

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences("dev_accounts", Context.MODE_PRIVATE)

    /** Keeps the current sign-in under [phone] (the number it signed in with). */
    fun keep(context: Context, phone: String) {
        if (phone.isEmpty() || !Session.signedIn(context)) return
        prefs(context).edit().putString(phone, Session.snapshot(context).toString()).commit()
    }

    /** Puts back the sign-in kept under [phone]; false when there is none. */
    fun restore(context: Context, phone: String): Boolean {
        val saved = try {
            JSONObject(prefs(context).getString(phone, null) ?: return false)
        } catch (e: Exception) {
            return false
        }
        if (saved.optString("refresh").isEmpty()) return false
        Session.restore(context, saved)
        return true
    }

    fun kept(context: Context): List<String> = prefs(context).all.keys.sorted()

    /** +998000000001 as "+998 00 000 00 01". */
    fun shown(phone: String): String {
        val digits = phone.removePrefix("+998")
        if (digits.length != 9) return phone
        return "+998 ${digits.substring(0, 2)} ${digits.substring(2, 5)} ${digits.substring(5, 7)} ${digits.substring(7)}"
    }
}

/**
 * "Sinov rejimi": whom to be on this phone. The test family's parent, its grandmother (view only),
 * or the child: the child part needs this phone to be a child's phone, so one tap connects it (the
 * pairing code, its use and the parent's approval all happen here, with the same requests the two
 * parts send on two phones).
 */
class DevActivity : Screen() {
    companion object {
        /** Opened from the profile menu: this phone becomes this child's (the id). */
        const val EXTRA_CHILD = "switch_child"

        /** Opened from the profile menu: to the account of this number. */
        const val EXTRA_PHONE = "switch_phone"
    }

    /** The profile menu's ask (EXTRA_CHILD or EXTRA_PHONE) is done once. */
    private var asked = false
    private var connecting = false
    private var progress: TextView? = null
    /** The number of the adult signed in now. */
    private var myPhone = ""

    private class State(val me: JSONObject?, val family: JSONObject?, val problem: Reply?)

    private class Outcome(val ok: Boolean, val message: String = "")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        loading(tr("Sinov rejimi"))
    }

    // Works without an adult signed in too (opened from the child part): the accounts are here.
    override fun needsSignIn() = false

    override fun onResume() {
        super.onResume()
        if (!Dev.on(this)) {
            finish()
            return
        }
        if (!Session.signedIn(this)) {
            myPhone = ""
            show(State(null, null, null))
            return
        }
        if (!asked) {
            asked = true
            val child = intent.getStringExtra(EXTRA_CHILD).orEmpty()
            val phone = intent.getStringExtra(EXTRA_PHONE).orEmpty()
            if (child.isNotEmpty()) {
                switchChild(child)
                return
            }
            if (phone.isNotEmpty()) {
                work({ Api.call(this, "GET", "me/") }) { reply ->
                    myPhone = reply.obj?.optString("phone").orEmpty()
                    become(phone)
                }
                return
            }
        }
        if (!connecting) load()
    }

    /**
     * This phone to another child of the family: the child it was connected as lets it go (the
     * parent disconnects it on the server, the child part stops here), then it is connected again
     * as [child], as «… sifatida ulash» does.
     */
    private fun switchChild(child: String) {
        if (connecting) return
        connecting = true
        loading(tr("Sinov rejimi"))
        page.addView(text(tr("Ulanmoqda…"), 15f, R.color.text, 600))
        work({
            if (Store.status(this) != Store.NONE) {
                val me = uz.famillyapp.child.Api.call("GET", "device/me/", Store.token(this).orEmpty())
                val device = me.json?.optJSONObject("device")?.optString("id").orEmpty()
                if (device.isNotEmpty()) Api.call(this, "DELETE", "devices/$device/")
                Sync.unpair(this)
            }
            pair(child)
        }) { outcome ->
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
            Role.switchTo(this, Role.CHILD)
        }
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
            trouble(tr("Sinov rejimi"), state.problem) { load() }
            return
        }
        state.me?.let { Session.setStaff(this, it.optBoolean("is_staff")) }
        myPhone = state.me?.optString("phone").orEmpty()
        clear()
        title(tr("Sinov rejimi"))
        page.addView(text(tr("Bitta telefonda ilovaning uchala qismi: ota-ona, buvi-bobo va bola. Oilalar bu ekranni koʻrmaydi."), 15f, R.color.text_second))
        gap(16)

        section(tr("Kim boʻlib koʻrasiz?"))
        page.addView(adult(tr("Ota-ona"), DevAccounts.PARENT, tr("Hamma narsani boshqaradi: vazifa, qoida, tekshirish, sovgʻa."), R.color.brand, R.color.on_brand))
        gap(12)
        page.addView(adult(tr("Buvi (faqat koʻradi)"), DevAccounts.GUARDIAN, tr("Hamma narsani koʻradi, hech narsani oʻzgartirmaydi."), R.color.violet_tint, R.color.text))
        gap(12)
        childPart(state.family)
        gap(12)
        page.addView(text(tr("Kirish kodi: serverda «set-test-code.sh --demo» bilan oʻzingiz qoʻygan 6 raqam, SMS kelmaydi. Har hisobga bir marta kirasiz, keyin telefon uni eslab qoladi va almashtirish bir tegishda boʻladi."), 14f, R.color.text_second))

        val others = (DevAccounts.kept(this) + myPhone).filter { it.isNotEmpty() && it != DevAccounts.PARENT && it != DevAccounts.GUARDIAN }.distinct()
        if (others.isNotEmpty()) {
            gap(20)
            section(tr("Boshqa hisoblar"))
            for (phone in others) {
                val card = Ui.card(this)
                card.addView(text(DevAccounts.shown(phone), 16f, R.color.text, 600))
                card.addView(text(if (phone == myPhone) tr("Hozir shu hisobdasiz") else tr("Shu hisobga qaytish"), 14f, R.color.text_second))
                Ui.tap(card, 16) { become(phone) }
                page.addView(card)
                gap(10)
            }
        }

        gap(20)
        section(tr("Holat"))
        val me = state.me
        val who = listOf(me?.optString("full_name").orEmpty(), DevAccounts.shown(myPhone)).filter { it.isNotEmpty() }.joinToString(" · ")
        val reason = listOfNotNull(
            tr("sinov uchun yigʻilgan ilova (debug)").takeIf { Dev.debugBuild(this) },
            tr("xodim hisobi").takeIf { Session.staff(this) },
        ).joinToString(", ")
        val info = Ui.card(this)
        info.addView(text(tr("Kirgan: {0}", who.ifEmpty { tr("hech kim (ota-ona hisobiga kirilmagan)") }), 14f))
        info.addView(text(tr("Sinov rejimi sababi: {0}", reason), 14f))
        info.addView(text(tr("Server: {0}", Config.HOST.removePrefix("https://")), 14f))
        info.addView(text(tr("Versiya: {0}", APP_VERSION), 14f))
        page.addView(info)
    }

    /** One of the test family's adults: this account now, or a tap away. */
    private fun adult(title: String, phone: String, line: String, surface: Int, ink: Int): LinearLayout {
        val now = phone == myPhone
        val state = when {
            now -> tr("hozir shu hisobdasiz")
            phone in DevAccounts.kept(this) -> tr("bir tegishda")
            else -> tr("birinchi marta kod bilan")
        }
        return choice(title, "${DevAccounts.shown(phone)} · $state\n$line", surface, ink) {
            if (now) Role.switchTo(this, Role.PARENT) else become(phone)
        }
    }

    /** To another adult's account: the kept sign-in, or the sign-in screen with the number in. */
    private fun become(phone: String) {
        if (phone == myPhone) {
            Role.switchTo(this, Role.PARENT)
            return
        }
        DevAccounts.keep(this, myPhone)
        if (DevAccounts.restore(this, phone)) {
            Role.switchTo(this, Role.PARENT)
            return
        }
        Session.signOut(this)
        Role.set(this, Role.PARENT)
        startActivity(
            Intent(this, LoginActivity::class.java)
                .putExtra(LoginActivity.EXTRA_PHONE, phone)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK),
        )
        finish()
    }

    /** The child part: open it when this phone is a child's, else connect it (a parent only). */
    private fun childPart(family: JSONObject?) {
        when (Store.status(this)) {
            Store.ACTIVE -> {
                val name = Store.childName(this).ifEmpty { tr("bola") }
                page.addView(choice(tr("Bola: {0}", name), tr("Bu telefon «{0}»ning telefoni sifatida ulangan. Bola qismini ochish.", name), R.color.saffron, R.color.on_saffron) {
                    Role.switchTo(this, Role.CHILD)
                })
                gap(10)
                page.addView(text(tr("Limit, qulf va yopiq ilovalar shu telefonning oʻziga ham taʼsir qiladi (sinov oilasida Alining limiti yoʻq). Uzish: Ota-ona, Ali, «Telefonni uzish»."), 14f, R.color.text_second))
            }
            Store.PENDING -> {
                page.addView(choice(tr("Bola"), tr("Ulash boshlangan, ota-ona tasdigʻi kutilmoqda."), R.color.saffron, R.color.on_saffron) {
                    Role.switchTo(this, Role.CHILD)
                })
            }
            else -> connectCard(family)
        }
    }

    /** This phone is not a child's yet: a button for every child of the family. */
    private fun connectCard(family: JSONObject?) {
        val card = Ui.card(this, R.color.saffron_tint, 20)
        card.addView(Ui.label(this, tr("Bola"), 20f, heading = true, weight = 600))
        card.addView(Ui.gap(this, 4))
        val children = family?.optJSONArray("children")
        val parent = family?.optString("role") == "parent"
        when {
            family == null || children == null || children.length() == 0 ->
                card.addView(text(tr("Avval Ota-ona boʻlimida oila yarating va bola qoʻshing: bu telefon oʻsha bolaning telefoni sifatida ulanadi."), 14f))
            !parent ->
                card.addView(text(tr("Telefonni faqat ota-ona ulay oladi. Yuqorida «Ota-ona» ga oʻting, keyin shu yerda «Ali sifatida ulash» ni bosing."), 14f))
            else -> {
                card.addView(text(tr("Bola boʻlimini koʻrish uchun shu telefon bolaning telefoni sifatida ulanadi. Kod va tasdiq oʻzi bajariladi."), 14f))
                progress = text("", 14f, R.color.text, 600).apply { visibility = android.view.View.GONE }
                card.addView(progress)
                for (i in 0 until children.length()) {
                    val child = children.getJSONObject(i)
                    val name = child.optString("name")
                    card.addView(Ui.gap(this, 10))
                    card.addView(Ui.button(this, tr("«{0}» sifatida ulash", name)) {
                        confirm(
                            tr("Bu telefon «{0}»ning telefoni sifatida ulanadi. Unga qoʻyilgan limit, qulf va yopiq ilovalar shu telefonga ham taʼsir qiladi. Keyin Ota-ona boʻlimida uzsa boʻladi.", name),
                            tr("Ulash"),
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
            this.text = tr("Ulanmoqda…")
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
        if (!before.ok) return refused(tr("Telefonlar roʻyxati olinmadi"), before)
        val code = Api.call(this, "POST", "children/$child/pairing-code/")
        if (!code.ok) return refused(tr("Ulash kodi olinmadi"), code)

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
            val why = if (used.offline) tr("serverdan javob kelmadi") else tr("server javobi {0} {1}", used.status, used.code).trim()
            return Outcome(false, tr("Bola qismi kodni ishlata olmadi: {0}.", why))
        }
        Store.setPending(this, token)
        Journal.add(this, "PAIR", "developer mode: code accepted")

        val after = Api.call(this, "GET", "children/$child/devices/")
        val mine = (pendingIds(after) - pendingIds(before)).firstOrNull()
        if (!after.ok || mine == null) {
            Store.clearPairing(this)
            return if (after.ok) Outcome(false, tr("Ulangan telefon roʻyxatda topilmadi. Qayta urinib koʻring.")) else refused(tr("Telefonlar roʻyxati olinmadi"), after)
        }
        val approved = Api.call(this, "POST", "devices/$mine/approve/")
        if (!approved.ok) {
            // Most often the plan's limit: the child already has a phone. Nothing is left half-done.
            Api.call(this, "DELETE", "devices/$mine/")
            Store.clearPairing(this)
            return refused(tr("Telefon tasdiqlanmadi"), approved)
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
        val card = Ui.card(this, surface, 20)
        card.setPadding(Ui.dp(this, 22), Ui.dp(this, 20), Ui.dp(this, 22), Ui.dp(this, 20))
        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
        }
        head.addView(Ui.label(this, title, 20f, ink, heading = true, weight = 600), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        head.addView(Ui.chevron(this, ink, 24))
        card.addView(head)
        card.addView(Ui.gap(this, 4))
        card.addView(Ui.label(this, line, 15f, ink))
        card.contentDescription = "$title. $line"
        Ui.tap(card, 20, onDark = surface == R.color.brand) { onPick() }
        return card
    }
}
