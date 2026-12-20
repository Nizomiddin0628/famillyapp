package uz.famillyapp.parent

import uz.famillyapp.tr

import uz.famillyapp.R
import uz.famillyapp.Ui

import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.widget.LinearLayout
import org.json.JSONArray
import org.json.JSONObject

/**
 * The family: its name and plan, its adults and their roles, invite codes for the second parent
 * and the grandparents, leaving the family. The adult's own settings (Telegram, signing out,
 * deleting the account) are on Profil since 0.8.
 */
class FamilyActivity : Screen() {
    private val family by lazy { intent.getStringExtra("family").orEmpty() }

    private var drawn = false

    private class Data(val family: JSONObject?, val me: JSONObject?, val invites: JSONArray, val problem: Reply?)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        loading(tr("Oila"), back = false)
        tabs(Tab.FAMILY) { passOn("family", "parent", "phones", "me", "plan") }
    }

    override fun onResume() {
        super.onResume()
        load()
    }

    private fun load() {
        work({
            // The family comes from the list: the family's own address only takes changes.
            val list = Api.call(this, "GET", "families/")
            if (!list.ok) return@work Data(null, null, JSONArray(), list)
            val info = (0 until list.arr.length()).map { list.arr.getJSONObject(it) }.firstOrNull { it.optString("id") == family }
                ?: return@work Data(null, null, JSONArray(), null)
            val parent = info.optString("role") == "parent"
            Data(
                info,
                Api.call(this, "GET", "me/").obj,
                if (parent) Api.call(this, "GET", "families/$family/invites/").arr else JSONArray(),
                null,
            )
        }) { show(it) }
    }

    private fun show(data: Data) {
        if (data.problem != null) {
            // A failed refresh keeps what is on the screen; only an empty screen shows the reason.
            if (drawn) notice(Texts.problem(data.problem), error = true) else trouble(tr("Oila"), data.problem, back = false) { load() }
            return
        }
        val info = data.family
        if (info == null) {
            // No longer in this family (left, or removed by a parent).
            Session.setFamily(this, "")
            finish()
            return
        }
        val me = data.me?.optString("id").orEmpty()
        val parent = info.optString("role") == "parent"
        clear()
        drawn = true
        title(info.optString("name"), back = false)
        if (parent) {
            page.addView(text(tr("Nomini oʻzgartirish"), 14f, R.color.brand_text, 600).apply {
                minHeight = Ui.dp(this@FamilyActivity, 40)
                gravity = Gravity.CENTER_VERTICAL
                Ui.tap(this, 8) {
                    ask(tr("Oilaning yangi nomi"), tr("Oila nomi"), tr("Saqlash"), Kind.NAME, info.optString("name"), max = 80) { name ->
                        if (name.isNotEmpty()) call("PATCH", "families/$family/", JSONObject().put("name", name.take(80))) { reply -> if (!failed(reply)) load() }
                    }
                }
            })
        }

        // --- Plan ---
        val plan = info.optJSONObject("plan")
        val limits = plan?.optJSONObject("limits")
        val planCard = Ui.card(this, R.color.brand_tint)
        planCard.addView(text(tr("Tarif: {0}", Texts.plan(plan?.optString("code"))), 16f, weight = 700))
        if (limits != null) {
            fun count(key: String) = if (limits.isNull(key)) tr("cheksiz") else limits.optInt(key).toString()
            planCard.addView(text(tr("{0} bola · {1} katta · bolaga {2} telefon", count("children"), count("adults"), count("devices_per_child")), 14f, R.color.text_second))
        }
        planCard.addView(Ui.gap(this, 8))
        planCard.addView(text(tr("Tariflarni koʻrish"), 14f, R.color.brand_text, 600))
        Ui.tap(planCard, 16) { open(PlanActivity::class.java, "family" to family, "plan" to plan?.optString("code").orEmpty()) }
        page.addView(planCard)
        gap(14)

        // --- Adults ---
        section(tr("Kattalar"))
        val members = info.optJSONArray("members") ?: JSONArray()
        for (i in 0 until members.length()) {
            val member = members.getJSONObject(i)
            val id = member.optString("user_id")
            val role = if (member.optString("role") == "parent") tr("Ota-ona") else tr("Kuzatuvchi (buvi, bobo)")
            val card = Ui.card(this)
            val words = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(Ui.dp(this@FamilyActivity, 12), 0, 0, 0)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            val name = member.optString("full_name").ifEmpty { member.optString("phone") }
            words.addView(text(name + if (id == me) tr(" (siz)") else "", 16f, weight = 600))
            words.addView(text("$role · ${member.optString("phone")}", 13f, R.color.text_second))
            card.addView(row(avatar(name, Ui.avatarColor(member.optInt("avatar")), 40), words))
            if (parent && id != me) {
                card.addView(Ui.gap(this, 8))
                val other = if (member.optString("role") == "parent") "guardian" else "parent"
                card.addView(choices(listOf("role" to if (other == "parent") tr("Ota-ona qilish") else tr("Kuzatuvchi qilish"), "remove" to tr("Chiqarish")), "") { pick ->
                    if (pick == "role") {
                        call("PATCH", "families/$family/members/$id/", JSONObject().put("role", other)) { reply -> if (!failed(reply)) load() }
                    } else {
                        confirm(tr("{0} oiladan chiqarilsinmi?", name), tr("Chiqarish")) {
                            call("DELETE", "families/$family/members/$id/") { reply -> if (!failed(reply)) load() }
                        }
                    }
                })
            }
            page.addView(card)
            gap(8)
        }

        // --- Invites ---
        if (parent) {
            gap(6)
            section(tr("Taklif qilish"))
            page.addView(text(tr("Kod 7 kun ishlaydi va bir marta ishlatiladi. Kuzatuvchi koʻradi, lekin qoidalarni oʻzgartira olmaydi."), 14f, R.color.text_second))
            gap(8)
            page.addView(choices(listOf("parent" to tr("Ikkinchi ota-ona"), "guardian" to tr("Buvi yoki bobo")), "") { role -> invite(role) })
            gap(8)
            for (i in 0 until data.invites.length()) {
                val invite = data.invites.getJSONObject(i)
                val card = Ui.card(this, R.color.saffron_tint)
                val code = invite.optString("code")
                card.addView(Ui.label(this, code, 26f, heading = true).apply { letterSpacing = 0.12f })
                card.addView(text((if (invite.optString("role") == "parent") tr("Ota-ona") else tr("Kuzatuvchi")) + tr(" · {0} gacha", Texts.time(invite.optString("expires_at"))), 13f, R.color.text_second))
                card.addView(Ui.gap(this, 8))
                val id = invite.optString("id")
                card.addView(choices(listOf("share" to tr("Yuborish"), "close" to tr("Bekor qilish")), "") { pick ->
                    if (pick == "share") share(code) else call("DELETE", "invites/$id/") { reply -> if (!failed(reply)) load() }
                })
                page.addView(card)
                gap(8)
            }
        }

        gap(14)
        page.addView(text(tr("Telegram hisobot, chiqish va hisob sozlamalari «Profil» boʻlimida."), 13f, R.color.text_second).apply {
            gravity = Gravity.CENTER
        })
        gap(8)
        if (members.length() > 1 || !parent) {
            page.addView(link(tr("Oiladan chiqish"), R.color.danger) {
                confirm(tr("{0} oilasidan chiqasizmi?", info.optString("name")), tr("Chiqish")) {
                    call("DELETE", "families/$family/members/$me/") { reply ->
                        if (failed(reply)) return@call
                        Session.setFamily(this, "")
                        finish()
                    }
                }
            })
        }
    }

    private fun link(value: String, color: Int, onClick: () -> Unit) = text(value, 15f, color, 600).apply {
        gravity = Gravity.CENTER
        minHeight = Ui.dp(this@FamilyActivity, 48)
        Ui.tap(this, 12, onClick = onClick)
    }

    private fun invite(role: String) {
        call("POST", "families/$family/invites/", JSONObject().put("role", role)) { reply ->
            if (failed(reply)) return@call
            share(reply.obj?.optString("code").orEmpty())
            load()
        }
    }

    private fun share(code: String) {
        val message = tr("Birga ilovasida oilamizga qoʻshiling. Ilovani oching, «Taklif kodingiz bormi?» ga shu kodni yozing: {0}", code)
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, message)
        startActivity(Intent.createChooser(send, tr("Taklif kodini yuborish")))
    }
}
