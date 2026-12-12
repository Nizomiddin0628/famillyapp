package uz.famillyapp.parent

import uz.famillyapp.tr

import uz.famillyapp.R

import android.os.Bundle
import org.json.JSONArray
import org.json.JSONObject

/**
 * A child's Soʻz yodlash for the parents: whether it is on, how many new words a day, the most
 * points a day, which of Birga's lists the child learns, the parents' own lists (each opens
 * [WordListActivity]), the hard words and the last week. Grandparents may look; the settings are
 * for parents.
 */
class WordsReportActivity : Screen() {
    private val child by lazy { intent.getStringExtra("child").orEmpty() }
    private val name by lazy { intent.getStringExtra("name").orEmpty() }
    private val parent by lazy { intent.getStringExtra("parent") != "0" }
    private var words = JSONObject()
    private var loaded = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        loading(tr("Soʻz yodlash"))
    }

    override fun onResume() {
        super.onResume()
        load()
    }

    private fun load() {
        call("GET", "children/$child/words/") { reply ->
            if (!reply.ok) {
                if (!loaded) trouble(tr("Soʻz yodlash"), reply) { load() } else failed(reply)
                return@call
            }
            loaded = true
            words = reply.obj ?: JSONObject()
            draw()
        }
    }

    private fun objects(key: String): List<JSONObject> {
        val array = words.optJSONArray(key) ?: JSONArray()
        return (0 until array.length()).map { array.getJSONObject(it) }
    }

    private fun save(body: JSONObject) {
        call("PATCH", "children/$child/words/", body) { reply ->
            if (failed(reply)) return@call
            words = reply.obj ?: words
            toast(tr("Saqlandi"))
            draw()
        }
    }

    /** Turns one of Birga's lists on or off: the whole chosen set is sent. */
    private fun toggle(list: JSONObject) {
        val ids = objects("builtin").filter { it.optBoolean("on") }.map { it.optString("id") }.toMutableList()
        val id = list.optString("id")
        if (id in ids) ids.remove(id) else ids.add(id)
        save(JSONObject().put("lists", JSONArray(ids)))
    }

    private fun language(code: String): String = when (code) {
        "en" -> tr("Ingliz tili")
        "ru" -> tr("Rus tili")
        "uz" -> tr("Oʻzbek tili")
        "de" -> tr("Nemis tili")
        "fr" -> tr("Fransuz tili")
        "tr" -> tr("Turk tili")
        "ar" -> tr("Arab tili")
        "ko" -> tr("Koreys tili")
        "zh" -> tr("Xitoy tili")
        "es" -> tr("Ispan tili")
        else -> code
    }

    private fun draw() {
        clear()
        title(tr("Soʻz yodlash"))
        page.addView(text(tr("{0} har kuni bir nechta yangi soʻz oʻrganadi va oldingilarini takrorlaydi. Toʻgʻri javoblar ball beradi.", name), 14f, R.color.text_second))
        gap(16)
        val enabled = words.optBoolean("enabled", true)
        val daily = words.optInt("daily_points", 10)
        val perDay = words.optInt("new_per_day", 5)

        // --- Progress ---
        val numbers = group()
        numbers.addView(line(R.drawable.ic_star, R.color.saffron_tint, tr("Yodlangan soʻzlar"),
            value = words.optInt("learned").toString(), chevron = false))
        numbers.addView(line(R.drawable.ic_book, R.color.brand_tint, tr("Oʻrganilayotgan"),
            value = words.optInt("learning").toString(), chevron = false))
        numbers.addView(line(R.drawable.ic_time, R.color.bg, tr("Bugun takrorlash kerak"),
            value = words.optInt("due_today").toString(), chevron = false, last = true))
        page.addView(numbers)
        gap(18)

        // --- Settings ---
        val settings = group()
        settings.addView(line(R.drawable.ic_book, R.color.teal_tint, tr("Soʻz yodlash yoqilgan"),
            hint = if (enabled) tr("Bola soʻzlarni oʻz telefonida oʻrganadi") else tr("Soʻzlar bolaning telefonida koʻrinmaydi"),
            end = switch(enabled, locked = !parent), last = true,
            onTap = if (parent) ({ save(JSONObject().put("enabled", !enabled)) }) else null))
        page.addView(settings)
        gap(12)
        if (enabled) {
            groupTitle(tr("Kuniga yangi soʻz"))
            if (parent) {
                val options = listOf(3, 5, 8, 10).map { it.toString() to tr("{0} ta", it) }
                page.addView(choices(options, perDay.toString()) { pick -> save(JSONObject().put("new_per_day", pick.toInt())) })
            } else {
                page.addView(text(tr("{0} ta", perDay), 15f))
            }
            gap(12)
            groupTitle(tr("Kuniga soʻzlardan koʻpi bilan"))
            if (parent) {
                val options = listOf(0, 5, 10, 20).map { it.toString() to if (it == 0) tr("Ball yoʻq") else tr("{0} ball", it) }
                page.addView(choices(options, daily.toString()) { pick -> save(JSONObject().put("daily_points", pick.toInt())) })
            } else {
                page.addView(text(if (daily == 0) tr("Ball yoʻq") else tr("{0} ball", daily), 15f))
            }
            gap(6)
            page.addView(text(tr("Har bir toʻgʻri javob 1 ball. Soʻz yodlash ekran vaqtiga kiradi, lekin dars vaqtida ham ochiq qoladi."), 13f, R.color.text_second))
            gap(18)
        }

        // --- The parents' own lists ---
        groupTitle(tr("Oʻzingiz qoʻshgan soʻzlar"))
        val own = objects("own")
        val mine = group()
        own.forEachIndexed { index, list ->
            val count = list.optInt("words_count")
            mine.addView(line(R.drawable.ic_edit, R.color.violet_tint, list.optString("title"),
                hint = tr("{0} · {1} ta soʻz · {2} tasi yodlangan", language(list.optString("lang")), count, list.optInt("learned")),
                chevron = parent, last = !parent && index == own.lastIndex,
                onTap = if (parent) ({ open(WordListActivity::class.java, "child" to child, "list" to list.toString()) }) else null))
        }
        if (parent) {
            mine.addView(line(R.drawable.ic_edit, R.color.brand_tint, tr("Roʻyxat qoʻshish"),
                hint = tr("Maktabdagi soʻzlarni yozing: bola ularni birinchi oʻrganadi"), last = true,
                onTap = { open(WordListActivity::class.java, "child" to child) }))
        }
        if (own.isNotEmpty() || parent) page.addView(mine) else page.addView(text(tr("Hali roʻyxat qoʻshilmagan"), 14f, R.color.text_second))
        gap(18)

        // --- Birga's lists ---
        groupTitle(tr("Birga roʻyxatlari"))
        val builtin = objects("builtin")
        val lists = group()
        builtin.forEachIndexed { index, list ->
            val on = list.optBoolean("on")
            val started = list.optInt("started")
            val hint = if (started == 0) {
                tr("{0} ta soʻz", list.optInt("words_count"))
            } else {
                tr("{0} ta soʻz · {1} tasi yodlangan", list.optInt("words_count"), list.optInt("learned"))
            }
            lists.addView(line(R.drawable.ic_language, if (on) R.color.teal_tint else R.color.bg, list.optString("title"),
                hint = hint, end = switch(on, locked = !parent), last = index == builtin.lastIndex,
                onTap = if (parent) ({ toggle(list) }) else null))
        }
        page.addView(lists)
        gap(18)

        // --- Hard words ---
        val hard = objects("hard")
        if (hard.isNotEmpty()) {
            groupTitle(tr("Qiyin soʻzlar"))
            val box = group()
            hard.forEachIndexed { index, word ->
                box.addView(line(R.drawable.ic_review, R.color.rose_tint, word.optString("text"),
                    hint = word.optString("meaning"),
                    value = tr("{0} marta xato", word.optInt("wrong")), chevron = false, last = index == hard.lastIndex))
            }
            page.addView(box)
            gap(18)
        }

        // --- The last week ---
        groupTitle(tr("Oxirgi 7 kun"))
        val week = group()
        val days = objects("days")
        days.forEachIndexed { index, day ->
            val answers = day.optInt("answers")
            val hint = if (answers == 0) {
                tr("Takrorlamagan")
            } else {
                tr("{0} ta javob · {1} tasi toʻgʻri · {2} ta yangi soʻz", answers, day.optInt("right"), day.optInt("new_words"))
            }
            val points = day.optInt("points")
            week.addView(line(R.drawable.ic_time, R.color.bg, Texts.day(day.optString("date")), hint = hint,
                value = if (points > 0) tr("+{0} ball", points) else "", chevron = false, last = index == days.lastIndex))
        }
        page.addView(week)
    }
}
