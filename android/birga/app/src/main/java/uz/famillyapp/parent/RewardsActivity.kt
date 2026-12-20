package uz.famillyapp.parent

import uz.famillyapp.tr

import uz.famillyapp.R
import uz.famillyapp.Ui

import android.os.Bundle
import android.widget.LinearLayout
import android.widget.ProgressBar
import org.json.JSONArray
import org.json.JSONObject

/**
 * Rewards the child saves points for, the parent's "give" button, and the points history with a way
 * to add or take away points by hand.
 */
class RewardsActivity : Screen() {
    private val child by lazy { intent.getStringExtra("child").orEmpty() }
    private val name by lazy { intent.getStringExtra("name").orEmpty() }
    private val parent by lazy { intent.getStringExtra("parent") != "0" }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        loading(tr("Ball va sovgʻalar"))
    }

    override fun onResume() {
        super.onResume()
        load()
    }

    private fun load() {
        work({ Api.call(this, "GET", "children/$child/rewards/") to Api.call(this, "GET", "children/$child/points/") }) { (rewards, points) ->
            if (!rewards.ok) return@work trouble(tr("Ball va sovgʻalar"), rewards) { load() }
            clear()
            title(tr("Ball va sovgʻalar"))
            val balance = rewards.obj?.optInt("points_balance") ?: 0
            val top = Ui.card(this, R.color.saffron, 20)
            top.addView(text(tr("{0} hisobida", name), 14f, R.color.on_saffron, 600))
            top.addView(Ui.label(this, tr("{0} ball", balance), 34f, R.color.on_saffron, heading = true))
            page.addView(top)
            gap(14)

            section(tr("Sovgʻalar"))
            val list = rewards.obj?.optJSONArray("rewards") ?: JSONArray()
            if (list.length() == 0) page.addView(text(tr("Hali sovgʻa yoʻq. Bola nimaga ball yigʻishini qoʻshing."), 15f, R.color.text_second))
            for (i in 0 until list.length()) {
                page.addView(rewardCard(list.getJSONObject(i), balance))
                gap(10)
            }
            if (parent) page.addView(Ui.button(this, tr("Sovgʻa qoʻshish"), primary = false) { addReward() })
            gap(18)

            section(tr("Ball tarixi"))
            if (parent) {
                page.addView(choices(listOf("+5" to "+5", "+10" to "+10", "-5" to "−5", "other" to tr("Boshqa")), "") { pick ->
                    if (pick == "other") {
                        ask(tr("Necha ball? Ayirish uchun minus bilan yozing, masalan -20."), "10", tr("Saqlash"), Kind.SIGNED) { value ->
                            value.toIntOrNull()?.let { adjust(it) }
                        }
                    } else {
                        adjust(pick.toInt())
                    }
                })
                gap(10)
            }
            val entries = points.obj?.optJSONArray("entries") ?: JSONArray()
            if (entries.length() == 0) page.addView(text(tr("Hali ball yoʻq."), 15f, R.color.text_second))
            for (i in 0 until minOf(entries.length(), 30)) {
                val entry = entries.getJSONObject(i)
                val amount = entry.optInt("amount")
                val what = when (entry.optString("reason")) {
                    "task" -> entry.optString("task_title").ifEmpty { tr("Vazifa") }
                    "reward" -> tr("Sovgʻa: ") + entry.optString("reward_title")
                    "game" -> tr("Aql oʻyini: {0}", uz.famillyapp.child.GameArt.name(entry.optString("note")))
                    "words" -> tr("Soʻz takrorlash: {0}", entry.optString("note"))
                    "lesson" -> tr("Til darsi: {0}", uz.famillyapp.child.Course.lesson(entry.optString("note"))?.title ?: entry.optString("note"))
                    else -> entry.optString("note").ifEmpty { tr("Ota-ona oʻzgartirdi") }
                }
                val line = Ui.card(this)
                val sign = if (amount > 0) "+$amount" else "$amount"
                line.addView(row(
                    text(what, 15f).also { it.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f) },
                    text(sign, 16f, if (amount > 0) R.color.teal else R.color.danger, 700),
                ))
                line.addView(text(Texts.time(entry.optString("created_at")), 12f, R.color.text_second))
                page.addView(line)
                gap(6)
            }
        }
    }

    private fun rewardCard(reward: JSONObject, balance: Int): LinearLayout {
        val card = Ui.card(this, radiusDp = 24)
        val cost = reward.optInt("cost_points").coerceAtLeast(1)
        val status = reward.optString("status")
        card.addView(text(reward.optString("title"), 17f, weight = 700))
        when (status) {
            "given" -> card.addView(text(tr("Berilgan · {0}", Texts.time(reward.optString("given_at"))), 14f, R.color.text_second))
            "reached" -> card.addView(text(tr("{0} ball yigʻildi. Sovgʻani bering!", cost), 14f, R.color.teal, 700))
            else -> card.addView(text(tr("{0} / {1} ball · yana {2} kerak", minOf(balance, cost), cost, reward.optInt("points_needed")), 14f, R.color.text_second))
        }
        if (status != "given") {
            card.addView(Ui.gap(this, 8))
            if (!parent) {
                card.addView(progress(balance, cost))
                return card
            }
            card.addView(progress(balance, cost))
            card.addView(Ui.gap(this, 10))
            val id = reward.optString("id")
            val buttons = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            // "Berish" only once the points are there: before that the server refuses it.
            if (balance >= cost) {
                buttons.addView(Ui.button(this, tr("Berish")) {
                    confirm(tr("{0} berilsinmi? Hisobdan {1} ball ayriladi.", reward.optString("title"), cost), tr("Berish")) {
                        call("POST", "rewards/$id/give/") { reply -> if (!failed(reply)) load() }
                    }
                }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                buttons.addView(android.view.View(this), LinearLayout.LayoutParams(Ui.dp(this, 10), 1))
            }
            buttons.addView(Ui.button(this, tr("Oʻchirish"), primary = false) {
                confirm(tr("{0} oʻchirilsinmi?", reward.optString("title")), tr("Oʻchirish")) {
                    call("DELETE", "rewards/$id/") { reply -> if (!failed(reply)) load() }
                }
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            card.addView(buttons)
        }
        return card
    }

    private fun progress(balance: Int, cost: Int) = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
        max = cost
        progress = minOf(balance, cost)
        progressTintList = android.content.res.ColorStateList.valueOf(getColor(R.color.saffron))
        progressBackgroundTintList = android.content.res.ColorStateList.valueOf(getColor(R.color.saffron_tint))
        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this@RewardsActivity, 10))
    }

    private fun addReward() {
        ask(tr("Qanday sovgʻa? Masalan, velosiped yoki hayvonot bogʻiga borish."), tr("Sovgʻa nomi"), tr("Keyingisi"), max = 80) { title ->
            if (title.isEmpty()) return@ask
            ask(tr("{0} uchun necha ball kerak?", title), "200", tr("Qoʻshish"), Kind.NUMBER) { value ->
                val cost = value.toIntOrNull()?.coerceIn(1, 100000) ?: return@ask
                call("POST", "children/$child/rewards/", JSONObject().put("title", title.take(80)).put("cost_points", cost)) { reply ->
                    if (!failed(reply)) load()
                }
            }
        }
    }

    private fun adjust(amount: Int) {
        if (amount == 0) return
        call("POST", "children/$child/points/", JSONObject().put("amount", amount.coerceIn(-10000, 10000)).put("note", "")) { reply ->
            if (!failed(reply)) load()
        }
    }
}
