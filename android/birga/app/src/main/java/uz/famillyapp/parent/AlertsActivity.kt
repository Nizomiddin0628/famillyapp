package uz.famillyapp.parent

import uz.famillyapp.tr

import uz.famillyapp.R
import uz.famillyapp.Ui

import org.json.JSONArray
import org.json.JSONObject

/** SOS presses, phones that went silent, protection switched off: newest first, then marked as seen. */
class AlertsActivity : Screen() {
    private val family by lazy { intent.getStringExtra("family").orEmpty() }

    /** Handed on to the child's screen: whether this adult may change things, and the plan's phones per child. */
    private val role by lazy { intent.getStringExtra("parent") ?: "0" }
    private val phones by lazy { intent.getStringExtra("phones") ?: "1" }

    override fun onCreate(savedInstanceState: android.os.Bundle?) {
        super.onCreate(savedInstanceState)
        loading(tr("Ogohlantirishlar"))
    }

    override fun onResume() {
        super.onResume()
        load()
    }

    private fun load() {
        call("GET", "families/$family/alerts/") { reply ->
            if (!reply.ok) return@call trouble(tr("Ogohlantirishlar"), reply) { load() }
            clear()
            title(tr("Ogohlantirishlar"))
            val list = reply.obj?.optJSONArray("alerts") ?: JSONArray()
            if (list.length() == 0) page.addView(text(tr("Hech qanday ogohlantirish yoʻq."), 16f, R.color.text_second))
            for (i in 0 until list.length()) {
                val alert = list.getJSONObject(i)
                val (title, color) = words(alert)
                val card = Ui.card(this, if (alert.isNull("seen_at")) R.color.brand_tint else R.color.card)
                card.addView(text(title, 16f, color, 700))
                card.addView(text("${alert.optString("child_name")} · ${Texts.time(alert.optString("created_at"))}", 14f, R.color.text_second))
                // To the child's screen: the place of an SOS, the phone's last contact, the lock.
                val child = alert.optString("child")
                if (child.isNotEmpty() && child != "null") {
                    Ui.tap(card, 16) { open(ChildActivity::class.java, "child" to child, "family" to family, "parent" to role, "phones" to phones) }
                }
                page.addView(card)
                gap(8)
            }
            if ((reply.obj?.optInt("unseen_count") ?: 0) > 0) call("POST", "families/$family/alerts/seen/") { }
        }
    }

    private fun words(alert: JSONObject): Pair<String, Int> = when (alert.optString("kind")) {
        "sos" -> tr("SOS tugmasi bosildi") to R.color.danger
        "device_silent" -> tr("Telefon jim qoldi (aloqa yoʻq)") to R.color.danger
        "device_back" -> tr("Telefon yana aloqada") to R.color.teal
        "protection_off" -> tr("Himoya oʻchirildi: ") + permission(alert.optJSONObject("data")?.optString("detail").orEmpty()) to R.color.danger
        "uninstall_attempt" -> tr("Ilova oʻchirish oynasi ochildi") to R.color.danger
        "app_removed" -> tr("Birga bola telefonidan oʻchirildi: qoidalar ishlamayapti") to R.color.danger
        "pickup" -> tr("«Meni olib keting» deb soʻradi") to R.color.danger
        "zone_enter" -> tr("{0}: yetib keldi", alert.optJSONObject("data")?.optString("zone_name").orEmpty()) to R.color.teal
        "zone_exit" -> tr("{0}: chiqib ketdi", alert.optJSONObject("data")?.optString("zone_name").orEmpty()) to R.color.text
        else -> alert.optString("kind") to R.color.text
    }

    /** The child app sends one or more permission names, comma-separated ("usage_access,overlay"). */
    private fun permission(detail: String): String {
        val names = detail.split(",").map { it.trim() }.filter { it.isNotEmpty() }.map { code ->
            when (code) {
                "usage_access" -> tr("foydalanish maʼlumotlari")
                "overlay" -> tr("ilovalar ustida koʻrsatish")
                "location" -> tr("joylashuv (GPS)")
                "location_permission" -> tr("joylashuv ruxsati")
                "location_precise" -> tr("aniq joylashuv")
                "location_always" -> tr("joylashuv: har doim")
                else -> code
            }
        }
        return if (names.isEmpty()) tr("ruxsat") else names.joinToString(", ")
    }
}
