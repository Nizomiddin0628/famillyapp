package uz.famillyapp.parent

import uz.famillyapp.tr

import uz.famillyapp.R
import uz.famillyapp.child.Course

import android.os.Bundle
import org.json.JSONArray
import org.json.JSONObject

/**
 * A child's Tillar for the parents: whether lessons are on, which languages, the most points a day,
 * each lesson with how it went, and the last week. Grandparents may look; the settings are for parents.
 * The lessons themselves are in the app (Course), the same as on the child's phone.
 */
class LanguagesReportActivity : Screen() {
    private val child by lazy { intent.getStringExtra("child").orEmpty() }
    private val name by lazy { intent.getStringExtra("name").orEmpty() }
    private val parent by lazy { intent.getStringExtra("parent") != "0" }
    private var data = JSONObject()
    private var loaded = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        loading(tr("Tillar"))
    }

    override fun onResume() {
        super.onResume()
        load()
    }

    private fun load() {
        call("GET", "children/$child/languages/") { reply ->
            if (!reply.ok) {
                if (!loaded) trouble(tr("Tillar"), reply) { load() } else failed(reply)
                return@call
            }
            loaded = true
            data = reply.obj ?: JSONObject()
            draw()
        }
    }

    private fun objects(key: String): List<JSONObject> {
        val array = data.optJSONArray(key) ?: JSONArray()
        return (0 until array.length()).map { array.getJSONObject(it) }
    }

    private fun save(body: JSONObject) {
        call("PATCH", "children/$child/languages/", body) { reply ->
            if (failed(reply)) return@call
            data = reply.obj ?: data
            toast(tr("Saqlandi"))
            draw()
        }
    }

    private fun languageName(code: String) = if (code == Course.RU) tr("Rus tili") else tr("Ingliz tili")

    private fun chosen(): List<String> {
        val array = data.optJSONArray("languages") ?: JSONArray().put(Course.EN)
        return (0 until array.length()).map { array.optString(it) }.filter { it in Course.LANGUAGES }
    }

    /** Turns a language on or off; at least one stays on. */
    private fun toggle(code: String) {
        val now = chosen().toMutableList()
        if (code in now) {
            if (now.size == 1) {
                notice(tr("Kamida bitta til yoqilgan boʻlishi kerak"), error = true)
                return
            }
            now.remove(code)
        } else {
            now.add(code)
        }
        save(JSONObject().put("languages", JSONArray(now)))
    }

    private fun draw() {
        clear()
        title(tr("Tillar"))
        page.addView(text(tr("{0} ingliz va rus tilidan qisqa darslar oʻtadi: qoida, misollar va mashqlar. Oʻtilgan dars ball beradi.", name), 14f, R.color.text_second))
        gap(16)
        val enabled = data.optBoolean("enabled", true)
        val daily = data.optInt("daily_points", 10)
        val on = chosen()

        // --- Settings ---
        val settings = group()
        settings.addView(line(R.drawable.ic_language, R.color.violet_tint, tr("Til darslari yoqilgan"),
            hint = if (enabled) tr("Bola darslarni oʻz telefonida oʻtadi") else tr("Darslar bolaning telefonida koʻrinmaydi"),
            end = switch(enabled, locked = !parent), last = !enabled,
            onTap = if (parent) ({ save(JSONObject().put("enabled", !enabled)) }) else null))
        if (enabled) {
            for ((i, code) in Course.LANGUAGES.withIndex()) {
                val isOn = code in on
                settings.addView(line(R.drawable.ic_globe, if (isOn) R.color.teal_tint else R.color.bg, languageName(code),
                    hint = tr("{0} ta dars", Course.lessons(code).size),
                    end = switch(isOn, locked = !parent), last = i == Course.LANGUAGES.lastIndex,
                    onTap = if (parent) ({ toggle(code) }) else null))
            }
        }
        page.addView(settings)
        gap(12)
        if (enabled) {
            groupTitle(tr("Kuniga darslardan koʻpi bilan"))
            if (parent) {
                val options = listOf(0, 5, 10, 20).map { it.toString() to if (it == 0) tr("Ball yoʻq") else tr("{0} ball", it) }
                page.addView(choices(options, daily.toString()) { pick -> save(JSONObject().put("daily_points", pick.toInt())) })
            } else {
                page.addView(text(if (daily == 0) tr("Ball yoʻq") else tr("{0} ball", daily), 15f))
            }
            gap(6)
            page.addView(text(tr("Darsni birinchi marta oʻtsa 3 ball, takror oʻtsa 1 ball. Dars 10 tadan 8 tasi toʻgʻri boʻlsa oʻtilgan hisoblanadi. Til darslari ekran vaqtiga kiradi, lekin dars vaqtida ham ochiq qoladi."), 13f, R.color.text_second))
            gap(18)
        }

        // --- Lessons ---
        val done = objects("lessons").associateBy { it.optString("lesson") }
        for (code in on) {
            val lessons = Course.lessons(code)
            groupTitle(tr("{0}: {1} / {2} dars oʻtildi", languageName(code), lessons.count { done[it.key]?.optBoolean("passed") == true }, lessons.size))
            val box = group()
            lessons.forEachIndexed { index, lesson ->
                val row = done[lesson.key]
                val hint = when {
                    row == null -> tr("Hali boshlanmagan")
                    row.optBoolean("passed") -> tr("Oʻtildi · eng yaxshisi {0} / {1} · {2} marta", row.optInt("best"), row.optInt("total"), row.optInt("tries"))
                    else -> tr("Hali oʻtilmagan · eng yaxshisi {0} / {1} · {2} marta", row.optInt("best"), row.optInt("total"), row.optInt("tries"))
                }
                val passed = row?.optBoolean("passed") == true
                box.addView(line(if (passed) R.drawable.ic_check else R.drawable.ic_school, if (passed) R.color.teal_tint else R.color.bg,
                    "${index + 1}. ${lesson.title}", hint = hint, chevron = false, last = index == lessons.lastIndex))
            }
            page.addView(box)
            gap(18)
        }

        // --- The last week ---
        groupTitle(tr("Oxirgi 7 kun"))
        val week = group()
        val days = objects("days")
        days.forEachIndexed { index, day ->
            val count = day.optInt("lessons")
            val hint = if (count == 0) {
                tr("Dars qilmagan")
            } else {
                tr("{0} ta dars · {1} tasi oʻtildi · {2} daqiqa", count, day.optInt("passed"), day.optInt("minutes"))
            }
            val points = day.optInt("points")
            week.addView(line(R.drawable.ic_time, R.color.bg, Texts.day(day.optString("date")), hint = hint,
                value = if (points > 0) tr("+{0} ball", points) else "", chevron = false, last = index == days.lastIndex))
        }
        page.addView(week)
    }
}
