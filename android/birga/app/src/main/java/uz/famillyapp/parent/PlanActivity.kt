package uz.famillyapp.parent

import uz.famillyapp.R
import uz.famillyapp.Ui

import android.os.Bundle
import android.widget.LinearLayout
import org.json.JSONObject

/**
 * The plans side by side: what the family has now and what Oila Premium adds. Paying is not in
 * the app (Google Play's rule): it will be on the website and in the Telegram bot. Until Payme and
 * Click are connected, the button sends the team a request and Premium is given from the admin.
 */
class PlanActivity : Screen() {
    private val family by lazy { intent.getStringExtra("family").orEmpty() }
    private val current by lazy { intent.getStringExtra("plan") ?: "free" }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        loading("Tariflar")
    }

    override fun onResume() {
        super.onResume()
        load()
    }

    private fun load() {
        call("GET", "plans/") { reply ->
            if (!reply.ok) return@call trouble("Tariflar", reply) { load() }
            clear()
            title("Tariflar")
            page.addView(text("Tarif butun oilaga beriladi: oiladagi hamma kattalar va bolalar bir tarifda.", 15f, R.color.text_second))
            gap(14)
            val plans = reply.arr
            for (i in 0 until plans.length()) {
                page.addView(planCard(plans.getJSONObject(i)))
                gap(12)
            }
            section("Tez orada")
            val soon = Ui.card(this)
            for (line in listOf(
                "Har bir ilovaga alohida limit",
                "YouTube uchun ruxsat etilgan kanallar",
                "Geozona: bola maktabga yetib borganda xabar",
                "Vazifa rasmini sunʼiy intellekt tekshiradi",
                "Ota-onalar uchun darslar",
            )) {
                soon.addView(text("·  $line", 14f, R.color.text_second))
            }
            page.addView(soon)
        }
    }

    private fun planCard(plan: JSONObject): LinearLayout {
        val code = plan.optString("code")
        val premium = code == "premium"
        val mine = code == current
        val card = Ui.card(this, if (premium) R.color.brand else R.color.card, 28)
        val ink = if (premium) R.color.on_brand else R.color.text
        val soft = if (premium) R.color.on_brand_soft else R.color.text_second
        card.addView(row(
            Ui.label(this, Texts.plan(code), 22f, ink, heading = true).also {
                it.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            },
            Ui.label(this, if (mine) "Hozirgi tarif" else "", 13f, soft, weight = 600),
        ))
        val month = if (plan.isNull("price_month_uzs")) 0 else plan.optInt("price_month_uzs")
        val year = if (plan.isNull("price_year_uzs")) 0 else plan.optInt("price_year_uzs")
        card.addView(Ui.label(this, if (month == 0) "Bepul" else "${sum(month)} soʻm / oy", 16f, ink, weight = 700))
        if (year > 0) card.addView(Ui.label(this, "yoki ${sum(year)} soʻm / yil", 14f, soft, weight = 500))
        card.addView(Ui.gap(this, 12))
        val limits = plan.optJSONObject("limits") ?: JSONObject()
        fun count(key: String, word: String) = if (limits.isNull(key)) "Cheksiz $word" else "${limits.optInt(key)} ta $word"
        val history = limits.optInt("location_history_days")
        for (line in listOf(
            count("children", "bola"),
            count("adults", "katta (ota-ona, buvi-bobo)"),
            "Har bolaga " + if (limits.isNull("devices_per_child")) "cheksiz telefon" else "${limits.optInt("devices_per_child")} ta telefon",
            if (history > 0) "Kun davomidagi yoʻl: $history kun saqlanadi" else "Faqat oxirgi joylashuv",
            "Vazifa, ball va sovgʻalar, ekran vaqti, ilovalarni yopish, SOS",
        )) {
            card.addView(Ui.label(this, "✓  $line", 14f, ink))
        }
        if (premium && !mine) {
            card.addView(Ui.gap(this, 14))
            val ask = Ui.label(this, "Oila Premium olish", 16f, R.color.brand, weight = 600).apply {
                gravity = android.view.Gravity.CENTER
                minHeight = Ui.dp(this@PlanActivity, 52)
                background = Ui.rounded(this@PlanActivity, R.color.on_brand, 16)
            }
            Ui.tap(ask, 16) {
                open(
                    SupportActivity::class.java,
                    "family" to family,
                    "kind" to "question",
                    "message" to "Oila Premium olmoqchiman. Qanday toʻlasam boʻladi?",
                )
            }
            card.addView(ask)
            card.addView(Ui.gap(this, 8))
            card.addView(Ui.label(this, "Payme va Click orqali toʻlov tez orada. Hozircha soʻrov qoldiring: oʻzimiz bogʻlanamiz.", 12f, soft))
        }
        return card
    }

    /** 149000 as "149 000". */
    private fun sum(value: Int): String = String.format(java.util.Locale.US, "%,d", value).replace(',', ' ')
}
