package uz.famillyapp.parent

import uz.famillyapp.tr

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
        loading(tr("Tariflar"))
    }

    override fun onResume() {
        super.onResume()
        load()
    }

    private fun load() {
        call("GET", "plans/") { reply ->
            if (!reply.ok) return@call trouble(tr("Tariflar"), reply) { load() }
            clear()
            title(tr("Tariflar"))
            page.addView(text(tr("Tarif butun oilaga beriladi: oiladagi hamma kattalar va bolalar bir tarifda."), 15f, R.color.text_second))
            gap(14)
            val plans = reply.arr
            for (i in 0 until plans.length()) {
                page.addView(planCard(plans.getJSONObject(i)))
                gap(12)
            }
            section(tr("Tez orada"))
            val soon = Ui.card(this)
            // Only what is not built yet. Own app limits, the YouTube list and the parents' lessons
            // stood here long after they were ready; they are on the Premium card now.
            for (line in listOf(
                tr("Vazifa rasmini sunʼiy intellekt tekshiradi"),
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
        val card = Ui.card(this, if (premium) R.color.brand else R.color.card, 20)
        val ink = if (premium) R.color.on_brand else R.color.text
        val soft = if (premium) R.color.on_brand_soft else R.color.text_second
        card.addView(row(
            Ui.label(this, Texts.plan(code), 22f, ink, heading = true).also {
                it.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            },
            Ui.label(this, if (mine) tr("Hozirgi tarif") else "", 13f, soft, weight = 600),
        ))
        val month = if (plan.isNull("price_month_uzs")) 0 else plan.optInt("price_month_uzs")
        val year = if (plan.isNull("price_year_uzs")) 0 else plan.optInt("price_year_uzs")
        card.addView(Ui.label(this, if (month == 0) tr("Bepul") else tr("{0} soʻm / oy", sum(month)), 16f, ink, weight = 700))
        if (year > 0) card.addView(Ui.label(this, tr("yoki {0} soʻm / yil", sum(year)), 14f, soft, weight = 500))
        card.addView(Ui.gap(this, 12))
        val limits = plan.optJSONObject("limits") ?: JSONObject()
        val history = limits.optInt("location_history_days")
        // Whole sentences per line, so each language can say the number its own way (0.12).
        for (line in listOf(
            if (limits.isNull("children")) tr("Cheksiz bola") else tr("{0} ta bola", limits.optInt("children")),
            if (limits.isNull("adults")) tr("Cheksiz katta (ota-ona, buvi-bobo)") else tr("{0} ta katta (ota-ona, buvi-bobo)", limits.optInt("adults")),
            if (limits.isNull("devices_per_child")) tr("Har bolaga cheksiz telefon") else tr("Har bolaga {0} ta telefon", limits.optInt("devices_per_child")),
            if (history > 0) tr("Kun davomidagi yoʻl: {0} kun saqlanadi", history) else tr("Faqat oxirgi joylashuv"),
            tr("Vazifa, ball va sovgʻalar, ekran vaqti, ilovalarni yopish, SOS"),
            // Xavfsiz zonalar: activity/zones.py on the server keeps these two numbers.
            if (premium) tr("Xavfsiz zonalar: 20 tagacha joy") else tr("Xavfsiz zonalar: 2 ta joy (uy va maktab)"),
        ) + if (premium) listOf(
            // What only Premium has (the server refuses these on the free plan).
            tr("Har bir ilovaga alohida limit"),
            tr("YouTube uchun ruxsat etilgan kanallar"),
            tr("Ota-onalar uchun darslar"),
        ) else emptyList()) {
            val item = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL
                setPadding(0, Ui.dp(this@PlanActivity, 3), 0, Ui.dp(this@PlanActivity, 3))
            }
            item.addView(android.widget.ImageView(this).apply {
                setImageResource(R.drawable.ic_check)
                imageTintList = android.content.res.ColorStateList.valueOf(getColor(if (premium) R.color.on_brand else R.color.teal))
                importantForAccessibility = android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }, LinearLayout.LayoutParams(Ui.dp(this, 18), Ui.dp(this, 18)))
            item.addView(Ui.label(this, line, 14f, ink), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                leftMargin = Ui.dp(this@PlanActivity, 10)
            })
            card.addView(item)
        }
        if (premium && !mine) {
            card.addView(Ui.gap(this, 14))
            val ask = Ui.label(this, tr("Oila Premium olish"), 16f, R.color.brand, weight = 600).apply {
                gravity = android.view.Gravity.CENTER
                minHeight = Ui.dp(this@PlanActivity, 52)
                background = Ui.rounded(this@PlanActivity, R.color.on_brand, 16)
            }
            Ui.tap(ask, 16) {
                open(
                    SupportActivity::class.java,
                    "family" to family,
                    "kind" to "question",
                    "message" to tr("Oila Premium olmoqchiman. Qanday toʻlasam boʻladi?"),
                )
            }
            card.addView(ask)
            card.addView(Ui.gap(this, 8))
            card.addView(Ui.label(this, tr("Payme va Click orqali toʻlov tez orada. Hozircha soʻrov qoldiring: oʻzimiz bogʻlanamiz."), 12f, soft))
        }
        return card
    }

    /** 149000 as "149 000". */
    private fun sum(value: Int): String = String.format(java.util.Locale.US, "%,d", value).replace(',', ' ')
}
