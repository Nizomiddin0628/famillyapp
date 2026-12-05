package uz.famillyapp.parent

import uz.famillyapp.tr

import uz.famillyapp.R
import uz.famillyapp.Ui

import android.os.Bundle
import android.widget.LinearLayout
import org.json.JSONArray
import org.json.JSONObject

/**
 * The apps on the child's phones with the parent's rule for each: normal (counts toward the daily
 * limit), blocked (never opens), or always allowed (not counted, for school apps and calls).
 */
class AppsActivity : Screen() {
    private val child by lazy { intent.getStringExtra("child").orEmpty() }
    private val name by lazy { intent.getStringExtra("name").orEmpty() }
    private val parent by lazy { intent.getStringExtra("parent") != "0" }
    private var apps = JSONArray()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        loading(tr("Ilovalar"))
        load()
    }

    private fun load() {
        call("GET", "children/$child/apps/") { reply ->
            if (!reply.ok) return@call trouble(tr("Ilovalar"), reply) { load() }
            apps = reply.obj?.optJSONArray("apps") ?: JSONArray()
            draw(reply.obj?.optString("updated_at"))
        }
    }

    private fun draw(updated: String?) {
        clear()
        title(tr("Ilovalar"))
        page.addView(text(tr("{0} telefonidagi ilovalar. Roʻyxat {1} yangilangan.", name, Texts.ago(updated)), 14f, R.color.text_second))
        gap(10)
        if (apps.length() == 0) {
            page.addView(text(tr("Roʻyxat hali kelmagan. Bola telefoni ulangach, bir necha daqiqada chiqadi."), 15f, R.color.text_second))
            return
        }
        val order = listOf("blocked", "always", "")
        val sorted = (0 until apps.length()).map { apps.getJSONObject(it) }
            .sortedWith(compareBy({ order.indexOf(mode(it)) }, { it.optString("label").lowercase() }))
        for (app in sorted) {
            val card = Ui.card(this)
            card.addView(text(app.optString("label").ifEmpty { app.optString("package_name") }, 16f, weight = 600))
            if (parent) {
                card.addView(Ui.gap(this, 8))
                card.addView(choices(listOf("" to tr("Oddiy"), "blocked" to tr("Yopiq"), "always" to tr("Doim ochiq")), mode(app)) { pick ->
                    if (pick != mode(app)) save(app.optString("package_name"), pick)
                })
            } else {
                val words = when (mode(app)) {
                    "blocked" -> tr("Yopiq") to R.color.danger
                    "always" -> tr("Doim ochiq") to R.color.teal
                    else -> tr("Oddiy: limitga kiradi") to R.color.text_second
                }
                card.addView(text(words.first, 14f, words.second, 600))
            }
            page.addView(card)
            gap(8)
        }
    }

    private fun mode(app: JSONObject): String = if (app.isNull("mode")) "" else app.optString("mode")

    /** The server takes the whole list of rules at once: the old list with this one app changed. */
    private fun save(packageName: String, newMode: String) {
        val rules = JSONArray()
        for (i in 0 until apps.length()) {
            val app = apps.getJSONObject(i)
            val wanted = if (app.optString("package_name") == packageName) newMode else mode(app)
            if (wanted.isNotEmpty()) {
                rules.put(JSONObject().put("package_name", app.optString("package_name")).put("label", app.optString("label").take(80)).put("mode", wanted))
            }
        }
        call("PUT", "children/$child/app-rules/", rules) { reply ->
            if (failed(reply)) return@call
            toast(tr("Saqlandi. Bola telefoniga 2 daqiqa ichida yetadi."))
            load()
        }
    }
}
