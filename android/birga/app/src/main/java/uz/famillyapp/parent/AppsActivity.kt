package uz.famillyapp.parent

import uz.famillyapp.tr

import uz.famillyapp.R
import uz.famillyapp.Ui

import android.os.Bundle
import android.view.Gravity
import org.json.JSONArray
import org.json.JSONObject

/**
 * The apps on the child's phones with the parent's rule for each: normal (counts toward the daily
 * limit), its own daily limit (Premium), blocked (never opens) or always allowed (not counted, for
 * school apps and calls). An app can also belong to a subject: in study time only those open.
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
        if (parent) {
            gap(6)
            page.addView(text(tr("Limit: ilovaga kuniga alohida vaqt. Yopiq: umuman ochilmaydi. Doim ochiq: hisoblanmaydi."), 14f, R.color.text_second))
        }
        gap(10)
        if (apps.length() == 0) {
            page.addView(text(tr("Roʻyxat hali kelmagan. Bola telefoni ulangach, bir necha daqiqada chiqadi."), 15f, R.color.text_second))
            return
        }
        val order = listOf("blocked", "limited", "always", "normal", "")
        val sorted = (0 until apps.length()).map { apps.getJSONObject(it) }
            .sortedWith(compareBy({ order.indexOf(mode(it)) }, { subject(it).isEmpty() }, { -it.optInt("seconds_today") }, { it.optString("label").lowercase() }))
        for (app in sorted) {
            val card = Ui.card(this)
            card.addView(text(app.optString("label").ifEmpty { app.optString("package_name") }, 16f, weight = 600))
            card.addView(text(facts(app), 14f, if (mode(app) == "blocked") R.color.danger else R.color.text_second))
            if (parent) {
                card.addView(Ui.gap(this, 8))
                val options = listOf("" to tr("Oddiy"), "limited" to tr("Limit"), "blocked" to tr("Yopiq"), "always" to tr("Doim ochiq"))
                val chosen = if (mode(app) == "normal") "" else mode(app)
                card.addView(choices(options, chosen) { pick ->
                    when {
                        pick == "limited" -> askMinutes(app)
                        pick != chosen -> save(app, pick, minutes(app), subject(app))
                    }
                })
                card.addView(Ui.gap(this, 4))
                val study = if (subject(app).isEmpty()) tr("Dars ilovasi deb belgilash") else tr("Dars: {0} · oʻzgartirish", subject(app))
                card.addView(text(study, 14f, R.color.brand_text, 600).apply {
                    gravity = Gravity.CENTER_VERTICAL
                    minHeight = Ui.dp(this@AppsActivity, 44)
                    Ui.tap(this, 12) { askSubject(app) }
                })
            }
            page.addView(card)
            gap(8)
        }
    }

    /** "Bugun 25 daq · limit 1 soat · Dars: Ingliz tili" */
    private fun facts(app: JSONObject): String {
        val parts = mutableListOf(tr("Bugun {0}", Texts.minutes(app.optInt("seconds_today"))))
        when (mode(app)) {
            "blocked" -> parts.add(tr("Yopiq"))
            "always" -> parts.add(tr("Doim ochiq"))
            "limited" -> minutes(app)?.let { parts.add(tr("limit {0}", Texts.minutes(it * 60))) }
        }
        if (subject(app).isNotEmpty()) parts.add(tr("Dars: {0}", subject(app)))
        return parts.joinToString(" · ")
    }

    private fun mode(app: JSONObject): String = if (app.isNull("mode")) "" else app.optString("mode")
    private fun minutes(app: JSONObject): Int? = if (app.isNull("daily_minutes")) null else app.optInt("daily_minutes")
    private fun subject(app: JSONObject): String = if (app.isNull("subject")) "" else app.optString("subject").trim()

    private fun askMinutes(app: JSONObject) {
        val label = app.optString("label").ifEmpty { app.optString("package_name") }
        ask(tr("{0}: kuniga necha daqiqa?", label), tr("Masalan, 30"), tr("Saqlash"), Kind.NUMBER, (minutes(app) ?: 30).toString()) { typed ->
            val value = typed.toIntOrNull()
            if (value == null || value !in 1..1440) {
                notice(tr("1 dan 1440 gacha daqiqa yozing."), error = true)
                return@ask
            }
            save(app, "limited", value, subject(app))
        }
    }

    private fun askSubject(app: JSONObject) {
        val label = app.optString("label").ifEmpty { app.optString("package_name") }
        ask(tr("{0} qaysi dars uchun? Dars vaqtida faqat shu darsning ilovalari ochiladi. Boʻsh qoldirsangiz, belgi olinadi.", label),
            tr("Masalan, Ingliz tili"), tr("Saqlash"), value = subject(app), max = 40) { typed ->
            save(app, mode(app), minutes(app), typed.take(40))
        }
    }

    /** The server takes the whole list of rules at once: the old list with this one app changed. */
    private fun save(changed: JSONObject, newMode: String, newMinutes: Int?, newSubject: String) {
        val rules = JSONArray()
        for (i in 0 until apps.length()) {
            val app = apps.getJSONObject(i)
            val same = app.optString("package_name") == changed.optString("package_name")
            var wanted = if (same) newMode else mode(app)
            val subject = if (same) newSubject else subject(app)
            if (wanted.isEmpty() && subject.isNotEmpty()) wanted = "normal"
            if (wanted.isEmpty() || (wanted == "normal" && subject.isEmpty())) continue
            val rule = JSONObject()
                .put("package_name", app.optString("package_name"))
                .put("label", app.optString("label").take(80))
                .put("mode", wanted)
                .put("subject", subject)
            if (wanted == "limited") rule.put("daily_minutes", if (same) newMinutes else minutes(app))
            rules.put(rule)
        }
        call("PUT", "children/$child/app-rules/", rules) { reply ->
            if (failed(reply)) return@call
            toast(tr("Saqlandi. Bola telefoniga 2 daqiqa ichida yetadi."))
            load()
        }
    }
}
