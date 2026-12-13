package uz.famillyapp.parent

import uz.famillyapp.tr

import uz.famillyapp.R
import uz.famillyapp.Ui

import android.app.AlertDialog
import android.os.Bundle
import android.widget.FrameLayout
import android.widget.LinearLayout
import org.json.JSONArray
import org.json.JSONObject

/**
 * Xavfsiz zonalar: the family's places (home, school, a club) as circles on the map. The adults
 * get a notification when a child comes to one or leaves it; here they see the places, who is at
 * each now, and (a parent) make, rename, resize and remove them.
 *
 * A place is made where a child is now: the parent is at home with the child, taps "Zona
 * qoʻshish" and names it "Uy". No address to type and no pin to drag.
 */
class ZonesActivity : Screen() {
    private val family by lazy { intent.getStringExtra("family").orEmpty() }
    private val parent by lazy { intent.getStringExtra("parent") != "0" }
    private val plan by lazy { intent.getStringExtra("plan").orEmpty() }
    private val maps by lazy { uz.famillyapp.health.MapSlot(this) }

    private var zones: List<JSONObject> = emptyList()

    /** The family's children, each with the place they were last seen at (null: none yet). */
    private var children: List<Pair<JSONObject, JSONObject?>> = emptyList()

    /** The zone drawn on the map. */
    private var shown = ""
    private var loaded = false

    private class Data(val zones: Reply, val children: List<Pair<JSONObject, JSONObject?>>)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        loading(tr("Xavfsiz zonalar"))
    }

    override fun onResume() {
        super.onResume()
        maps.resume()
        load()
    }

    override fun onPause() {
        maps.pause()
        super.onPause()
    }

    override fun onDestroy() {
        maps.destroy()
        super.onDestroy()
    }

    private fun load() {
        work({
            val list = Api.call(this, "GET", "families/$family/zones/")
            if (!list.ok) return@work Data(list, emptyList())
            val overview = Api.call(this, "GET", "families/$family/overview/").obj?.optJSONArray("children") ?: JSONArray()
            val kids = (0 until overview.length()).map { overview.getJSONObject(it) }.map { child ->
                child to Api.call(this, "GET", "children/${child.optString("id")}/location/").obj?.optJSONObject("location")
            }
            Data(list, kids)
        }) { data ->
            if (!data.zones.ok) {
                if (!loaded) trouble(tr("Xavfsiz zonalar"), data.zones) { load() } else failed(data.zones)
                return@work
            }
            loaded = true
            zones = (0 until data.zones.arr.length()).map { data.zones.arr.getJSONObject(it) }
            children = data.children
            draw()
        }
    }

    private fun metres(value: Int): String = if (value >= 1000 && value % 1000 == 0) tr("{0} km", value / 1000) else tr("{0} m", value)

    private fun draw() {
        clear()
        title(tr("Xavfsiz zonalar"))
        page.addView(text(tr("Uy, maktab, toʻgarak: bola shu joyga yetib kelganda yoki undan chiqqanda sizga xabar keladi."), 14f, R.color.text_second))
        gap(14)
        if (zones.isEmpty()) {
            maps.destroy()
            val empty = Ui.card(this, radiusDp = 20)
            empty.addView(text(tr("Hali zona yoʻq"), 17f, weight = 700))
            empty.addView(text(tr("Bola uyda yoki maktabda turganida «Zona qoʻshish»ni bosing: zona uning oʻsha paytdagi joyida yaratiladi."), 14f, R.color.text_second))
            page.addView(empty)
            gap(12)
        } else {
            val picked = zones.firstOrNull { it.optString("id") == shown } ?: zones.first()
            shown = picked.optString("id")
            // The picked place with its circle; a tap on another card shows that one.
            val surface = maps.make(lite = true)
            surface.place(
                uz.famillyapp.health.RoutePoint(picked.optDouble("latitude"), picked.optDouble("longitude"), 0),
                picked.optInt("radius_m").toDouble(),
            )
            val holder = FrameLayout(this).apply {
                background = Ui.rounded(this@ZonesActivity, R.color.map_ground, 20)
                clipToOutline = true
                contentDescription = tr("Xaritada: {0}", picked.optString("name"))
                addView(surface.view, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
            }
            page.addView(holder, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 200)))
            gap(12)
            for (zone in zones) {
                page.addView(zoneCard(zone, zone.optString("id") == shown))
                gap(10)
            }
        }
        if (parent) {
            page.addView(Ui.button(this, tr("Zona qoʻshish")) { addZone() })
            if (plan == "free") {
                gap(8)
                page.addView(text(tr("Bepul tarifda 2 ta zona. Koʻproq zona Oila Premium tarifida."), 13f, R.color.text_second))
            }
        }
    }

    private fun zoneCard(zone: JSONObject, picked: Boolean): LinearLayout {
        val card = Ui.card(this, if (picked) R.color.brand_tint else R.color.card)
        val here = zone.optJSONArray("children") ?: JSONArray()
        val names = (0 until here.length()).map { here.getJSONObject(it).optString("name") }
        card.addView(text(zone.optString("name"), 17f, weight = 700))
        card.addView(text(
            if (names.isEmpty()) tr("Hozir bu yerda hech kim yoʻq") else tr("Hozir shu yerda: {0}", names.joinToString(", ")),
            14f, if (names.isEmpty()) R.color.text_second else R.color.teal, if (names.isEmpty()) 0 else 600,
        ))
        card.addView(text(tr("Kattaligi: markazdan {0}", metres(zone.optInt("radius_m"))), 13f, R.color.text_second))
        if (parent) {
            card.addView(text(tr("Oʻzgartirish"), 14f, R.color.brand_text, 600).apply {
                minHeight = Ui.dp(this@ZonesActivity, 40)
                gravity = android.view.Gravity.CENTER_VERTICAL
                Ui.tap(this, 8) { zoneMenu(zone) }
            })
        }
        card.contentDescription = zone.optString("name")
        Ui.tap(card, 16) {
            if (!picked) {
                shown = zone.optString("id")
                draw()
            }
        }
        return card
    }

    private fun pickRadius(then: (Int) -> Unit) {
        val sizes = listOf(100, 200, 500, 1000)
        AlertDialog.Builder(this)
            .setTitle(tr("Zona kattaligi (markazdan)"))
            .setItems(sizes.map { metres(it) }.toTypedArray()) { _, which -> then(sizes[which]) }
            .setNegativeButton(tr("Bekor qilish"), null)
            .show()
    }

    private fun addZone() {
        val known = children.filter { it.second != null }
        if (known.isEmpty()) {
            notice(tr("Zona bolaning turgan joyida yaratiladi, lekin hali hech bir bolaning joylashuvi kelmagan."), error = true)
            return
        }
        val names = known.map { (child, place) ->
            tr("{0} turgan joy ({1})", child.optString("name"), Texts.ago(place?.optString("recorded_at").orEmpty()))
        }
        AlertDialog.Builder(this)
            .setTitle(tr("Zona qayerda boʻlsin?"))
            .setItems(names.toTypedArray()) { _, which ->
                val place = known[which].second ?: return@setItems
                ask(tr("Bu joyning nomi"), tr("Masalan: Uy, Maktab, Toʻgarak"), tr("Keyingisi")) { name ->
                    if (name.isEmpty()) return@ask
                    pickRadius { radius ->
                        val body = JSONObject().put("name", name.take(60)).put("radius_m", radius)
                            .put("latitude", place.optDouble("latitude")).put("longitude", place.optDouble("longitude"))
                        call("POST", "families/$family/zones/", body) { reply ->
                            if (failed(reply)) return@call
                            shown = reply.obj?.optString("id").orEmpty()
                            notice(tr("Zona qoʻshildi. Bola kelganda va ketganda xabar olasiz."))
                            load()
                        }
                    }
                }
            }
            .setNegativeButton(tr("Bekor qilish"), null)
            .show()
    }

    private fun zoneMenu(zone: JSONObject) {
        val id = zone.optString("id")
        val name = zone.optString("name")
        fun patch(body: JSONObject) = call("PATCH", "families/$family/zones/$id/", body) { reply -> if (!failed(reply)) load() }
        AlertDialog.Builder(this)
            .setTitle(name)
            .setItems(arrayOf(tr("Nomini oʻzgartirish"), tr("Kattaligini oʻzgartirish"), tr("Oʻchirish"))) { _, which ->
                when (which) {
                    0 -> ask(tr("Bu joyning nomi"), tr("Masalan: Uy, Maktab, Toʻgarak"), tr("Saqlash"), value = name) { typed ->
                        if (typed.isNotEmpty() && typed != name) patch(JSONObject().put("name", typed.take(60)))
                    }
                    1 -> pickRadius { radius -> patch(JSONObject().put("radius_m", radius)) }
                    else -> confirm(tr("«{0}» zonasi oʻchirilsinmi? U haqda xabar kelmay qoladi.", name), tr("Oʻchirish")) {
                        call("DELETE", "families/$family/zones/$id/") { reply -> if (!failed(reply)) load() }
                    }
                }
            }
            .setNegativeButton(tr("Bekor qilish"), null)
            .show()
    }
}
