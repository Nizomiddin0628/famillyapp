package uz.famillyapp.parent

import uz.famillyapp.tr

import uz.famillyapp.R
import uz.famillyapp.Ui

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.LinearLayout
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

/**
 * Where the child was during a day (Oila Premium keeps 30 days): every point with its time, and
 * the whole route in the phone's map app. On the free plan the server refuses, and this screen
 * says what Premium gives.
 */
class RouteActivity : Screen() {
    private val child by lazy { intent.getStringExtra("child").orEmpty() }
    private val name by lazy { intent.getStringExtra("name").orEmpty() }
    private val family by lazy { intent.getStringExtra("family").orEmpty() }
    private var day: LocalDate = LocalDate.now()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        loading(tr("Kun davomidagi yoʻl"))
    }

    override fun onResume() {
        super.onResume()
        load()
    }

    private fun load() {
        call("GET", "children/$child/locations/?date=$day") { reply -> show(reply) }
    }

    private fun show(reply: Reply) {
        if (!reply.ok && reply.code != "plan_limit") return trouble(tr("Kun davomidagi yoʻl"), reply) { load() }
        clear()
        title(tr("Kun davomidagi yoʻl"))
        page.addView(text("$name · ${Texts.date(day)}", 15f, R.color.text_second))
        gap(10)
        val today = LocalDate.now()
        val picked = when (day) {
            today -> "today"
            today.minusDays(1) -> "yesterday"
            else -> "before"
        }
        page.addView(choices(listOf("today" to tr("Bugun"), "yesterday" to tr("Kecha"), "before" to tr("Oldingi kun")), picked) { pick ->
            day = when (pick) {
                "today" -> today
                "yesterday" -> today.minusDays(1)
                else -> day.minusDays(1).let { if (it >= today.minusDays(1)) today.minusDays(2) else it }
            }
            load()
        })
        gap(14)

        if (reply.code == "plan_limit") {
            val card = Ui.card(this, R.color.brand, 28)
            card.addView(Ui.label(this, tr("Oila Premium bilan"), 20f, R.color.on_brand, heading = true))
            card.addView(Ui.gap(this, 6))
            card.addView(Ui.label(this, tr("Bola kun davomida qayerlarda boʻlgani 30 kun saqlanadi. Bepul tarifda faqat oxirgi joylashuv koʻrinadi."), 15f, R.color.on_brand))
            card.addView(Ui.gap(this, 14))
            val more = Ui.label(this, tr("Tariflarni koʻrish"), 16f, R.color.brand, weight = 600).apply {
                gravity = android.view.Gravity.CENTER
                minHeight = Ui.dp(this@RouteActivity, 52)
                background = Ui.rounded(this@RouteActivity, R.color.on_brand, 16)
            }
            Ui.tap(more, 16) { open(PlanActivity::class.java, "family" to family, "plan" to "free") }
            card.addView(more)
            page.addView(card)
            return
        }

        val points = reply.obj?.optJSONArray("points") ?: JSONArray()
        if (points.length() == 0) {
            page.addView(text(tr("Bu kunda joylashuv kelmagan. Bola telefonida joylashuvga ruxsat berilgan boʻlsa, har 10 daqiqada keladi."), 15f, R.color.text_second))
            return
        }
        page.addView(Ui.button(this, tr("Butun yoʻlni xaritada ochish")) { openRoute(points) })
        gap(14)
        section(tr("Nuqtalar: {0}", points.length()))
        // Newest first: the parent usually wants to know where the child is now.
        for (i in points.length() - 1 downTo 0) {
            page.addView(pointCard(points.getJSONObject(i)))
            gap(6)
        }
    }

    private fun pointCard(point: JSONObject): LinearLayout {
        val card = Ui.card(this)
        val lat = point.optDouble("latitude")
        val lon = point.optDouble("longitude")
        val head = Texts.clock(point.optString("recorded_at")) + if (point.optBoolean("is_sos")) tr(" · SOS") else ""
        card.addView(text(head, 16f, if (point.optBoolean("is_sos")) R.color.danger else R.color.text, 700))
        val extra = buildList {
            if (!point.isNull("accuracy_m")) add(tr("aniqlik {0} m", point.optInt("accuracy_m")))
            if (!point.isNull("battery_percent")) add(tr("batareya {0}%", point.optInt("battery_percent")))
            add(tr("xaritada  ›"))
        }
        card.addView(text(extra.joinToString(" · "), 13f, R.color.text_second))
        Ui.tap(card, 22) { openPoint(lat, lon) }
        return card
    }

    private fun openPoint(lat: Double, lon: Double) {
        val point = "$lat,$lon"
        val label = Uri.encode("$name ${Texts.date(day)}")
        if (!start(Intent(Intent.ACTION_VIEW, Uri.parse("geo:$point?q=$point($label)")))) {
            start(Intent(Intent.ACTION_VIEW, Uri.parse("https://maps.google.com/?q=$point")))
        }
    }

    /** The day as a route in Google Maps: the first and last points and up to eight between them. */
    private fun openRoute(points: JSONArray) {
        fun at(i: Int) = points.getJSONObject(i).let { "${it.optDouble("latitude")},${it.optDouble("longitude")}" }
        val last = points.length() - 1
        val between = if (last < 2) emptyList() else (1..8).map { it * last / 9 }.filter { it in 1 until last }.distinct()
        val url = StringBuilder("https://www.google.com/maps/dir/?api=1&travelmode=walking")
            .append("&origin=").append(Uri.encode(at(0)))
            .append("&destination=").append(Uri.encode(at(last)))
        if (between.isNotEmpty()) url.append("&waypoints=").append(Uri.encode(between.joinToString("|") { at(it) }))
        if (!start(Intent(Intent.ACTION_VIEW, Uri.parse(url.toString())))) notice(tr("Xarita ilovasi topilmadi"), error = true)
    }

    private fun start(intent: Intent): Boolean = try {
        startActivity(intent)
        true
    } catch (e: Exception) {
        false
    }
}
