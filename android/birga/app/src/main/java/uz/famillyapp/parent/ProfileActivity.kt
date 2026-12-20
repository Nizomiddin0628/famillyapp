package uz.famillyapp.parent

import uz.famillyapp.L
import uz.famillyapp.tr

import uz.famillyapp.Look
import uz.famillyapp.R
import uz.famillyapp.Ui

import android.os.Bundle
import android.view.Gravity
import android.widget.ImageView
import android.widget.LinearLayout
import org.json.JSONArray
import org.json.JSONObject

/**
 * Profil, the fourth place of the bottom menu: who is signed in, the plan, and every setting of
 * the adult's own (personal details, notifications, Telegram, language and look, help, the two
 * legal pages, signing out, deleting the account). The family's own things stay on "Oila".
 */
class ProfileActivity : Screen() {
    private val family by lazy { intent.getStringExtra("family").orEmpty() }

    private var drawn = false

    private class Data(val me: JSONObject?, val family: JSONObject?, val telegram: JSONObject?, val problem: Reply?)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        loading(tr("Profil"), back = false)
        tabs(Tab.PROFILE) { passOn("family", "parent", "phones", "me", "plan") }
    }

    override fun onResume() {
        super.onResume()
        load()
    }

    private fun load() {
        work({
            val me = Api.call(this, "GET", "me/")
            if (!me.ok) return@work Data(null, null, null, me)
            val families = Api.call(this, "GET", "families/")
            val list = if (families.ok) families.arr else JSONArray()
            val mine = (0 until list.length()).map { list.getJSONObject(it) }.firstOrNull { it.optString("id") == family }
            Data(me.obj, mine, Api.call(this, "GET", "me/telegram/").obj, null)
        }) { show(it) }
    }

    private fun show(data: Data) {
        val me = data.me
        if (data.problem != null || me == null) {
            // A failed refresh keeps what is on the screen; only an empty screen shows the reason.
            val problem = data.problem ?: return
            if (drawn) notice(Texts.problem(problem), error = true) else trouble(tr("Profil"), problem, back = false) { load() }
            return
        }
        clear()
        drawn = true
        title(tr("Profil"), back = false)

        // --- Who ---
        val name = me.optString("full_name").trim().ifEmpty { tr("Ismingizni yozing") }
        val who = Ui.card(this, radiusDp = 20)
        val words = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        words.addView(Ui.label(this, name, 18f, heading = true))
        words.addView(text(phone(me.optString("phone")), 14f, R.color.text_second))
        val info = data.family
        if (info != null) {
            val role = if (info.optString("role") == "parent") tr("Ota-ona") else tr("Kuzatuvchi")
            words.addView(text("$role · ${info.optString("name")}", 13f, R.color.text_second))
        }
        val edit = ImageView(this).apply {
            setImageResource(R.drawable.ic_edit)
            imageTintList = android.content.res.ColorStateList.valueOf(getColor(R.color.brand_text))
            scaleType = ImageView.ScaleType.CENTER
            background = Ui.rounded(this@ProfileActivity, R.color.brand_tint, 14)
            contentDescription = tr("Tahrirlash")
        }
        Ui.tap(edit, 14) { open(AccountActivity::class.java) }
        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            isBaselineAligned = false
        }
        top.addView(avatar(me.optString("full_name").trim().ifEmpty { "?" }, Ui.avatarColor(me.optInt("avatar")), 64))
        top.addView(words, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
            leftMargin = Ui.dp(this@ProfileActivity, 14)
            rightMargin = Ui.dp(this@ProfileActivity, 8)
        })
        top.addView(edit, LinearLayout.LayoutParams(Ui.dp(this, 44), Ui.dp(this, 44)))
        who.addView(top)
        Ui.tap(who, 20) { open(AccountActivity::class.java) }
        page.addView(who)
        gap(12)

        // --- The plan ---
        if (info != null) {
            page.addView(planCard(info))
            gap(4)
        }

        // --- The account ---
        groupTitle(tr("Hisob"))
        val telegram = data.telegram
        val linked = telegram?.optBoolean("linked") == true
        val handle = telegram?.optString("username").orEmpty()
        val account = group()
        account.addView(line(R.drawable.ic_person, R.color.brand_tint, tr("Shaxsiy maʼlumotlar"), tr("Ism, belgi rangi, qadam maqsadi")) {
            open(AccountActivity::class.java)
        })
        account.addView(line(R.drawable.ic_bell, R.color.saffron_tint, tr("Bildirishnomalar"), tr("SOS, vazifalar, ogohlantirishlar")) {
            open(NotificationsActivity::class.java)
        })
        account.addView(
            line(
                R.drawable.ic_send, R.color.teal_tint, tr("Telegram hisobot"), tr("Har yakshanba kechqurun"),
                value = if (!linked) tr("Ulanmagan") else if (handle.isNotEmpty()) "@$handle" else tr("Ulangan"),
                last = true,
            ) { open(TelegramActivity::class.java) },
        )
        page.addView(account)

        // --- The app ---
        groupTitle(tr("Ilova"))
        val app = group()
        app.addView(line(R.drawable.ic_language, R.color.brand_tint, tr("Til"), value = uz.famillyapp.Lang.name(uz.famillyapp.Lang.chosen(this))) { open(LookActivity::class.java) })
        app.addView(line(R.drawable.ic_dark, R.color.brand_tint, tr("Koʻrinish"), value = Look.name(Look.mode(this)), last = true) {
            open(LookActivity::class.java)
        })
        page.addView(app)

        // --- The app's lock (AppLock): the code asked on every opening ---
        groupTitle(tr("Xavfsizlik"))
        val lock = group()
        lock.addView(line(R.drawable.ic_lock, R.color.teal_tint, tr("Kirish kodini oʻzgartirish"), tr("Ilova har ochilganda soʻraladigan 4 raqam")) {
            startActivity(android.content.Intent(this, PinActivity::class.java).putExtra(PinActivity.EXTRA_MODE, PinActivity.CHANGE))
        })
        val finger = AppLock.biometric(this)
        lock.addView(line(R.drawable.ic_finger, R.color.teal_tint, tr("Barmoq izi bilan ochish"), tr("Telefoningiz barmoq izi yoki yuzni taniy olsa"),
            last = true, end = switch(finger)) {
            AppLock.setBiometric(this, !finger)
            recreate()
        })
        page.addView(lock)

        // --- Help ---
        groupTitle(tr("Yordam"))
        val help = group()
        help.addView(line(R.drawable.ic_help, R.color.teal_tint, tr("Yordam va fikr"), tr("Savol, muammo yoki gʻoya")) {
            open(SupportActivity::class.java, "family" to family)
        })
        help.addView(line(R.drawable.ic_shield, R.color.teal_tint, tr("Maxfiylik siyosati")) { browse(Config.HOST + "/privacy/?lang=" + L.lang) })
        help.addView(line(R.drawable.ic_doc, R.color.teal_tint, tr("Foydalanish shartlari")) { browse(Config.HOST + "/terms/?lang=" + L.lang) })
        help.addView(line(R.drawable.ic_info, R.color.teal_tint, tr("Ilova haqida"), value = Config.APP_VERSION, last = true) {
            open(AppInfoActivity::class.java)
        })
        page.addView(help)
        gap(12)

        // --- Leaving ---
        val leave = group()
        leave.addView(line(R.drawable.ic_logout, R.color.bg, tr("Chiqish"), tr("Faqat shu telefondan"), last = true, chevron = false) {
            confirm(tr("Bu telefondan chiqilsinmi?"), tr("Chiqish")) {
                work({ Api.call(this, "POST", "auth/logout/") }) { _ ->
                    AppLock.clear(this)
                    Session.signOut(this)
                    toSignIn()
                }
            }
        })
        page.addView(leave)
        gap(8)
        page.addView(text(tr("Hisobni oʻchirish"), 14f, R.color.danger, 600).apply {
            gravity = Gravity.CENTER
            minHeight = Ui.dp(this@ProfileActivity, 48)
            Ui.tap(this, 12) { deleteAccount() }
        })
    }

    /** The plan in the brand colour, with the way to the plans. */
    private fun planCard(info: JSONObject): LinearLayout {
        val plan = info.optJSONObject("plan")
        val code = plan?.optString("code").orEmpty().ifEmpty { "free" }
        val limits = plan?.optJSONObject("limits")
        val card = Ui.card(this, R.color.brand).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            isBaselineAligned = false
            setPadding(Ui.dp(this@ProfileActivity, 18), Ui.dp(this@ProfileActivity, 16), Ui.dp(this@ProfileActivity, 14), Ui.dp(this@ProfileActivity, 16))
        }
        val words = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        words.addView(Ui.label(this, tr("Tarif: {0}", Texts.plan(code)), 16f, R.color.on_brand, 700))
        if (limits != null) {
            fun count(key: String) = if (limits.isNull(key)) tr("cheksiz") else limits.optInt(key).toString()
            words.addView(Ui.label(this, tr("{0} bola · {1} katta · bolaga {2} telefon", count("children"), count("adults"), count("devices_per_child")), 13f, R.color.on_brand_soft))
        }
        card.addView(words, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        val more = Ui.label(this, if (code == "premium") tr("Koʻrish") else tr("Premium"), 14f, R.color.brand, 700).apply {
            gravity = Gravity.CENTER
            minHeight = Ui.dp(this@ProfileActivity, 44)
            setPadding(Ui.dp(this@ProfileActivity, 16), 0, Ui.dp(this@ProfileActivity, 16), 0)
            background = Ui.rounded(this@ProfileActivity, R.color.on_brand, 14)
        }
        card.addView(more, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            leftMargin = Ui.dp(this@ProfileActivity, 12)
        })
        Ui.tap(card, 16, onDark = true) { open(PlanActivity::class.java, "family" to family, "plan" to code) }
        return card
    }

    private fun deleteAccount() {
        confirm(
            tr("Hisobingiz, siz yaratgan oila (boshqa ota-ona boʻlmasa), vazifalar, rasmlar va joylashuvlar oʻchiriladi. Bu qaytarilmaydi."),
            tr("Oʻchirish"),
        ) {
            call("POST", "me/delete/", JSONObject().put("confirm", true)) { reply ->
                if (failed(reply)) return@call
                AppLock.clear(this)
                Session.signOut(this)
                toSignIn()
            }
        }
    }
}
