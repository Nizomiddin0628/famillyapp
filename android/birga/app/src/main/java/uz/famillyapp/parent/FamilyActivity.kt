package uz.famillyapp.parent

import uz.famillyapp.R
import uz.famillyapp.Ui

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.widget.LinearLayout
import org.json.JSONArray
import org.json.JSONObject

/**
 * The family: its adults and their roles, invite codes for the second parent and the grandparents,
 * the Telegram weekly report, signing out and deleting the account.
 */
class FamilyActivity : Screen() {
    private val family by lazy { intent.getStringExtra("family").orEmpty() }

    private var drawn = false

    private class Data(val family: JSONObject?, val me: JSONObject?, val invites: JSONArray, val telegram: JSONObject?, val problem: Reply?)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        loading("Oila", back = false)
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
            if (!list.ok) return@work Data(null, null, JSONArray(), null, list)
            val info = (0 until list.arr.length()).map { list.arr.getJSONObject(it) }.firstOrNull { it.optString("id") == family }
                ?: return@work Data(null, null, JSONArray(), null, null)
            val parent = info.optString("role") == "parent"
            Data(
                info,
                Api.call(this, "GET", "me/").obj,
                if (parent) Api.call(this, "GET", "families/$family/invites/").arr else JSONArray(),
                Api.call(this, "GET", "me/telegram/").obj,
                null,
            )
        }) { show(it) }
    }

    private fun show(data: Data) {
        if (data.problem != null) {
            // A failed refresh keeps what is on the screen; only an empty screen shows the reason.
            if (drawn) notice(Texts.problem(data.problem), error = true) else trouble("Oila", data.problem, back = false) { load() }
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
            page.addView(text("Nomini oʻzgartirish", 14f, R.color.brand, 600).apply {
                minHeight = Ui.dp(this@FamilyActivity, 40)
                gravity = Gravity.CENTER_VERTICAL
                Ui.tap(this, 8) {
                    ask("Oilaning yangi nomi", "Oila nomi", "Saqlash", Kind.NAME, info.optString("name")) { name ->
                        if (name.isNotEmpty()) call("PATCH", "families/$family/", JSONObject().put("name", name.take(80))) { reply -> if (!failed(reply)) load() }
                    }
                }
            })
        }

        // --- Plan ---
        val plan = info.optJSONObject("plan")
        val limits = plan?.optJSONObject("limits")
        val planCard = Ui.card(this, R.color.brand_tint)
        planCard.addView(text("Tarif: " + Texts.plan(plan?.optString("code")), 16f, weight = 700))
        if (limits != null) {
            fun count(key: String) = if (limits.isNull(key)) "cheksiz" else limits.optInt(key).toString()
            planCard.addView(text("${count("children")} bola · ${count("adults")} katta · bolaga ${count("devices_per_child")} telefon", 14f, R.color.text_second))
        }
        planCard.addView(Ui.gap(this, 8))
        planCard.addView(text("Tariflarni koʻrish  ›", 14f, R.color.brand, 600))
        Ui.tap(planCard, 22) { open(PlanActivity::class.java, "family" to family, "plan" to plan?.optString("code").orEmpty()) }
        page.addView(planCard)
        gap(14)

        // --- Adults ---
        section("Kattalar")
        val members = info.optJSONArray("members") ?: JSONArray()
        for (i in 0 until members.length()) {
            val member = members.getJSONObject(i)
            val id = member.optString("user_id")
            val role = if (member.optString("role") == "parent") "Ota-ona" else "Kuzatuvchi (buvi, bobo)"
            val card = Ui.card(this)
            val words = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(Ui.dp(this@FamilyActivity, 12), 0, 0, 0)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            val name = member.optString("full_name").ifEmpty { member.optString("phone") }
            words.addView(text(name + if (id == me) " (siz)" else "", 16f, weight = 600))
            words.addView(text("$role · ${member.optString("phone")}", 13f, R.color.text_second))
            card.addView(row(avatar(name, R.color.teal_tint, 40), words))
            if (parent && id != me) {
                card.addView(Ui.gap(this, 8))
                val other = if (member.optString("role") == "parent") "guardian" else "parent"
                card.addView(choices(listOf("role" to if (other == "parent") "Ota-ona qilish" else "Kuzatuvchi qilish", "remove" to "Chiqarish"), "") { pick ->
                    if (pick == "role") {
                        call("PATCH", "families/$family/members/$id/", JSONObject().put("role", other)) { reply -> if (!failed(reply)) load() }
                    } else {
                        confirm("$name oiladan chiqarilsinmi?", "Chiqarish") {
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
            section("Taklif qilish")
            page.addView(text("Kod 7 kun ishlaydi va bir marta ishlatiladi. Kuzatuvchi koʻradi, lekin qoidalarni oʻzgartira olmaydi.", 14f, R.color.text_second))
            gap(8)
            page.addView(choices(listOf("parent" to "Ikkinchi ota-ona", "guardian" to "Buvi yoki bobo"), "") { role -> invite(role) })
            gap(8)
            for (i in 0 until data.invites.length()) {
                val invite = data.invites.getJSONObject(i)
                val card = Ui.card(this, R.color.saffron_tint)
                val code = invite.optString("code")
                card.addView(Ui.label(this, code, 26f, heading = true).apply { letterSpacing = 0.12f })
                card.addView(text((if (invite.optString("role") == "parent") "Ota-ona" else "Kuzatuvchi") + " · ${Texts.time(invite.optString("expires_at"))} gacha", 13f, R.color.text_second))
                card.addView(Ui.gap(this, 8))
                val id = invite.optString("id")
                card.addView(choices(listOf("share" to "Yuborish", "close" to "Bekor qilish"), "") { pick ->
                    if (pick == "share") share(code) else call("DELETE", "invites/$id/") { reply -> if (!failed(reply)) load() }
                })
                page.addView(card)
                gap(8)
            }
        }

        // --- Telegram ---
        gap(6)
        section("Telegram")
        val telegram = data.telegram
        val tg = Ui.card(this)
        if (telegram?.optBoolean("linked") == true) {
            val who = telegram.optString("username")
            tg.addView(text("Ulangan" + if (who.isNotEmpty()) ": @$who" else "", 16f, weight = 600))
            tg.addView(Ui.gap(this, 8))
            val weekly = telegram.optBoolean("weekly_report")
            tg.addView(choices(listOf("on" to "Haftalik hisobot: bor", "off" to "Hisobotsiz"), if (weekly) "on" else "off") { pick ->
                call("PATCH", "me/telegram/", JSONObject().put("weekly_report", pick == "on")) { reply -> if (!failed(reply)) load() }
            })
            tg.addView(Ui.gap(this, 8))
            tg.addView(Ui.button(this, "Telegramni uzish", primary = false) {
                call("DELETE", "me/telegram/") { reply -> if (!failed(reply)) load() }
            })
        } else {
            tg.addView(text("Har yakshanba kechqurun oila haqida qisqa hisobot Telegramga keladi: vazifalar, ball, ekran vaqti va SOS.", 14f, R.color.text_second))
            tg.addView(Ui.gap(this, 10))
            tg.addView(Ui.button(this, "Telegramga ulash") {
                call("POST", "me/telegram/") { reply ->
                    if (failed(reply)) return@call
                    val link = reply.obj?.optString("link").orEmpty()
                    try {
                        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link)))
                    } catch (e: Exception) {
                        toast("Telegram topilmadi")
                    }
                }
            })
        }
        page.addView(tg)
        gap(20)

        // --- Help ---
        page.addView(Ui.button(this, "Yordam va fikr", primary = false) {
            open(SupportActivity::class.java, "family" to family)
        })
        gap(12)

        // --- Account ---
        page.addView(Ui.button(this, "Chiqish", primary = false) {
            confirm("Bu telefondan chiqilsinmi?", "Chiqish") {
                work({ Api.call(this, "POST", "auth/logout/") }) { _ ->
                    Session.signOut(this)
                    toSignIn()
                }
            }
        })
        gap(12)
        if (members.length() > 1 || !parent) {
            page.addView(link("Oiladan chiqish", R.color.danger) {
                confirm("${info.optString("name")} oilasidan chiqasizmi?", "Chiqish") {
                    call("DELETE", "families/$family/members/$me/") { reply ->
                        if (failed(reply)) return@call
                        Session.setFamily(this, "")
                        finish()
                    }
                }
            })
        }
        page.addView(link("Hisobni butunlay oʻchirish", R.color.danger) {
            confirm(
                "Hisobingiz, siz yaratgan oila (boshqa ota-ona boʻlmasa), vazifalar, rasmlar va joylashuvlar oʻchiriladi. Bu qaytarilmaydi.",
                "Oʻchirish",
            ) {
                call("POST", "me/delete/", JSONObject().put("confirm", true)) { reply ->
                    if (failed(reply)) return@call
                    Session.signOut(this)
                    toSignIn()
                }
            }
        })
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
        val message = "Birga ilovasida oilamizga qoʻshiling. Ilovani oching, «Taklif kodingiz bormi?» ga shu kodni yozing: $code"
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, message)
        startActivity(Intent.createChooser(send, "Taklif kodini yuborish"))
    }
}
