package uz.famillyapp.parent

import uz.famillyapp.tr

import uz.famillyapp.R
import uz.famillyapp.Ui

import android.os.Bundle
import android.widget.LinearLayout
import org.json.JSONArray
import org.json.JSONObject

/**
 * Hisobot: each child's last seven days in pictures, for a parent who has a minute. Three numbers
 * for the week, then a bar for every day: screen time, tasks done and right answers in the games,
 * each with one line that says what it means. Any adult of the family may look.
 */
class DashboardActivity : Screen() {
    private val family by lazy { intent.getStringExtra("family").orEmpty() }
    private var loaded = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        loading(tr("Haftalik hisobot"))
    }

    override fun onResume() {
        super.onResume()
        load()
    }

    private fun load() {
        call("GET", "families/$family/dashboard/") { reply ->
            if (!reply.ok) {
                if (!loaded) trouble(tr("Haftalik hisobot"), reply) { load() } else failed(reply)
                return@call
            }
            loaded = true
            draw(reply.obj ?: JSONObject())
        }
    }

    private fun draw(data: JSONObject) {
        clear()
        title(tr("Haftalik hisobot"))
        page.addView(text(tr("Oxirgi 7 kun. Bugungi kun toʻq rangda."), 14f, R.color.text_second))
        gap(16)
        val children = data.optJSONArray("children") ?: JSONArray()
        if (children.length() == 0) {
            page.addView(text(tr("Hali bola qoʻshilmagan"), 16f, weight = 600))
            return
        }
        for (i in 0 until children.length()) {
            child(children.getJSONObject(i))
            gap(22)
        }
    }

    private fun child(child: JSONObject) {
        val days = child.optJSONArray("days") ?: JSONArray()
        val list = (0 until days.length()).map { days.getJSONObject(it) }
        val labels = list.map { short(it.optString("date")) }
        section(child.optString("name"))

        val screen = list.map { it.optInt("screen_seconds") }
        val tasksDue = list.sumOf { it.optInt("tasks_total") }
        val tasksDone = list.sumOf { it.optInt("tasks_done") }
        val answered = list.sumOf { it.optInt("game_total") }
        val right = list.sumOf { it.optInt("game_correct") }
        val used = screen.count { it > 0 }
        val average = if (used > 0) screen.sum() / used else 0

        // --- The week in three numbers ---
        val stats = Ui.card(this, R.color.brand, 20)
        stats.setPadding(Ui.dp(this, 16), Ui.dp(this, 14), Ui.dp(this, 16), Ui.dp(this, 14))
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        fun stat(value: String, name: String) {
            val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; contentDescription = "$name: $value" }
            box.addView(Ui.label(this, value, 20f, R.color.on_brand, heading = true).apply { maxLines = 1 })
            box.addView(Ui.label(this, name, 12f, R.color.on_brand_soft, weight = 500))
            row.addView(box, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        }
        stat(Texts.minutes(average), tr("kuniga ekran"))
        stat(if (tasksDue == 0) "—" else "${tasksDone * 100 / tasksDue}%", tr("vazifa bajarildi"))
        stat(if (answered == 0) "—" else "${right * 100 / answered}%", tr("oʻyinda toʻgʻri"))
        stats.addView(row)
        page.addView(stats)
        gap(12)

        // --- Screen time ---
        chart(
            tr("Ekran vaqti"),
            screen.map { it / 60f },
            labels,
            R.color.brand,
            screen.map { if (it > 0) "${it / 60}" else "" },
            screenNote(screen, labels),
        )
        // --- Tasks ---
        chart(
            tr("Bajarilgan vazifalar"),
            list.map { it.optInt("tasks_done").toFloat() },
            labels,
            R.color.teal,
            list.map { if (it.optInt("tasks_total") > 0) "${it.optInt("tasks_done")}/${it.optInt("tasks_total")}" else "" },
            if (tasksDue == 0) tr("Bu hafta vazifa berilmagan.") else tr("{0} ta vazifadan {1} tasi bajarildi.", tasksDue, tasksDone),
        )
        // --- Games ---
        chart(
            tr("Oʻyinlarda toʻgʻri javoblar"),
            list.map { it.optInt("game_correct").toFloat() },
            labels,
            R.color.saffron,
            list.map { if (it.optInt("game_total") > 0) "${it.optInt("game_correct")}" else "" },
            if (answered == 0) tr("Bu hafta oʻyin oʻynalmagan.")
            else tr("{0} ta oʻyin, {1} ta savoldan {2} tasi toʻgʻri.", list.sumOf { it.optInt("game_rounds") }, answered, right),
        )
    }

    private fun screenNote(screen: List<Int>, labels: List<String>): String {
        if (screen.all { it == 0 }) return tr("Bu hafta telefondan foydalanish yozilmagan.")
        val most = screen.indices.maxByOrNull { screen[it] } ?: 0
        val today = screen.last()
        val before = screen.dropLast(1).filter { it > 0 }
        val usual = if (before.isEmpty()) 0 else before.sum() / before.size
        val compare = when {
            usual == 0 -> ""
            today > usual * 5 / 4 -> " " + tr("Bugun odatdagidan koʻp.")
            today < usual * 3 / 4 -> " " + tr("Bugun odatdagidan kam.")
            else -> ""
        }
        return tr("Eng koʻp: {0}, {1}.", labels[most], Texts.minutes(screen[most])) + compare
    }

    /** One chart in a card: the name, the bars (values in minutes or counts) and one line under them. */
    private fun chart(name: String, values: List<Float>, labels: List<String>, color: Int, tops: List<String>, note: String) {
        val card = Ui.card(this, radiusDp = 20)
        card.addView(text(name, 16f, weight = 600))
        card.addView(Ui.gap(this, 8))
        card.addView(Bars(this, values, labels, color, tops), LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        card.addView(Ui.gap(this, 8))
        card.addView(text(note, 14f, R.color.text_second))
        page.addView(card)
        gap(10)
    }

    /** 2026-12-16 as "Ch" (the day of the week, short). */
    private fun short(date: String): String = try {
        val days = listOf(tr("Du"), tr("Se"), tr("Ch"), tr("Pa"), tr("Ju"), tr("Sh"), tr("Ya"))
        days[java.time.LocalDate.parse(date).dayOfWeek.value - 1]
    } catch (e: Exception) {
        ""
    }
}
