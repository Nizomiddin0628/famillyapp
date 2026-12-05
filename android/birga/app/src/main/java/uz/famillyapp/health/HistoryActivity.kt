package uz.famillyapp.health

import uz.famillyapp.tr

import uz.famillyapp.BaseActivity
import uz.famillyapp.R
import uz.famillyapp.Ui

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import org.json.JSONObject
import java.time.DayOfWeek
import java.time.LocalDate
import java.util.concurrent.Executors

/**
 * Kunlar tarixi (0.10): a week, a month or a year of one person: steps, metres walked and run,
 * calories, as bars and as a list of days; a day opens DayActivity with its routes on the map.
 * The child sees their own, an adult their own, a parent a child's (who = PARENT and the child's id).
 */
class HistoryActivity : BaseActivity() {

    companion object {
        const val EXTRA_WHO = "who"
        const val EXTRA_CHILD = "child"
        const val EXTRA_NAME = "name"
        const val EXTRA_FAMILY = "family"

        fun open(activity: Activity, who: String, child: String = "", name: String = "", family: String = "") {
            activity.startActivity(
                Intent(activity, HistoryActivity::class.java)
                    .putExtra(EXTRA_WHO, who).putExtra(EXTRA_CHILD, child).putExtra(EXTRA_NAME, name).putExtra(EXTRA_FAMILY, family),
            )
        }
    }

    private val who by lazy { intent.getStringExtra(EXTRA_WHO) ?: HealthSync.CHILD }
    private val child by lazy { intent.getStringExtra(EXTRA_CHILD).orEmpty() }
    private val name by lazy { intent.getStringExtra(EXTRA_NAME).orEmpty() }
    private val family by lazy { intent.getStringExtra(EXTRA_FAMILY).orEmpty() }
    private val network = Executors.newSingleThreadExecutor()
    private lateinit var tabs: LinearLayout
    private lateinit var body: LinearLayout
    private var span = 7
    private var alive = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val page = Ui.page(this)
        page.addView(Days.head(this, if (name.isEmpty()) tr("Kunlar tarixi") else tr("{0} · kunlar tarixi", name)))
        page.addView(Ui.gap(this, 14))
        tabs = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = Ui.rounded(this@HistoryActivity, R.color.card, 16)
            setPadding(Ui.dp(this@HistoryActivity, 4), Ui.dp(this@HistoryActivity, 4), Ui.dp(this@HistoryActivity, 4), Ui.dp(this@HistoryActivity, 4))
        }
        page.addView(tabs)
        page.addView(Ui.gap(this, 12))
        body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        page.addView(body)
        drawTabs()
    }

    override fun onResume() {
        super.onResume()
        alive = true
        load()
    }

    override fun onPause() {
        alive = false
        super.onPause()
    }

    override fun onDestroy() {
        network.shutdown()
        super.onDestroy()
    }

    private fun drawTabs() {
        tabs.removeAllViews()
        for ((days, label) in listOf(7 to tr("Hafta"), 30 to tr("Oy"), 365 to tr("Yil"))) {
            val chosen = days == span
            val tab = Ui.label(this, label, 15f, if (chosen) R.color.on_brand else R.color.text_second, weight = if (chosen) 700 else 600).apply {
                gravity = Gravity.CENTER
                minHeight = Ui.dp(this@HistoryActivity, 44)
                background = if (chosen) Ui.rounded(this@HistoryActivity, R.color.brand, 12) else null
                contentDescription = label + if (chosen) tr(", tanlangan") else ""
            }
            Ui.tap(tab, 12) {
                if (span != days) {
                    span = days
                    drawTabs()
                    load()
                }
            }
            tabs.addView(tab, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        }
    }

    private fun load() {
        if (network.isShutdown) return
        val wanted = span
        body.removeAllViews()
        body.addView(Ui.label(this, tr("Yuklanmoqda…"), 15f, R.color.text_second))
        network.execute {
            val page = HealthSync.days(this, who, child, wanted)
            runOnUiThread { if (alive && wanted == span) draw(page) }
        }
    }

    private fun draw(page: JSONObject?) {
        body.removeAllViews()
        if (page == null) {
            body.addView(Ui.label(this, tr("Internet yoʻq: tarix internet boʻlganda chiqadi."), 15f, R.color.text_second))
            return
        }
        val days = page.optJSONArray("days")?.let { list -> (0 until list.length()).map { list.getJSONObject(it) } }.orEmpty()
        val steps = days.sumOf { it.optInt("steps") }
        val metres = days.sumOf { it.optInt("walk_m") + it.optInt("run_m") }
        val kcal = days.sumOf { it.optInt("kcal") }

        val summary = Ui.card(this, radiusDp = 28)
        if (days.isNotEmpty()) {
            summary.addView(Ui.label(this, "${Days.short(days.first().optString("date"))} – ${Days.short(days.last().optString("date"))}", 14f, R.color.text_second, weight = 600))
            summary.addView(Ui.gap(this, 10))
        }
        val numbers = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        fun number(value: String, under: String, color: Int = R.color.text): View {
            val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            box.addView(Ui.label(this, value, 20f, color, heading = true))
            box.addView(Ui.label(this, under, 13f, R.color.text_second))
            return box
        }
        numbers.addView(number(Format.number(steps), tr("qadam")), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        numbers.addView(number(Format.km(metres.toDouble()), tr("km jami")), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        numbers.addView(number(Format.number(kcal), tr("kkal"), R.color.saffron_text), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        summary.addView(numbers)
        summary.addView(Ui.gap(this, 14))
        val columns = if (span == 365) Days.months(days) else days.map { Triple(if (span == 7) Days.weekday(it.optString("date")) else Days.everyFifth(it.optString("date")), it.optInt("walk_m"), it.optInt("run_m")) }
        summary.addView(Days.stacked(this, columns))
        summary.addView(Ui.gap(this, 10))
        val legend = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        legend.addView(Days.swatch(this, R.color.brand_tint))
        legend.addView(Ui.label(this, tr("Yurish"), 13f, R.color.text_second).apply { setPadding(Ui.dp(this@HistoryActivity, 6), 0, Ui.dp(this@HistoryActivity, 16), 0) })
        legend.addView(Days.swatch(this, R.color.teal))
        legend.addView(Ui.label(this, tr("Yugurish"), 13f, R.color.text_second).apply { setPadding(Ui.dp(this@HistoryActivity, 6), 0, 0, 0) })
        summary.addView(legend)
        body.addView(summary)
        body.addView(Ui.gap(this, 12))

        val list = Ui.card(this, radiusDp = 28)
        if (span == 365) {
            list.addView(Ui.label(this, tr("Oylar"), 16f, weight = 700))
            for (month in Days.monthRows(days).reversed()) list.addView(row(month.first, month.second, "", null))
        } else {
            list.addView(Ui.label(this, tr("Kunlar"), 16f, weight = 700))
            for (day in days.reversed()) {
                val date = day.optString("date")
                val runs = day.optInt("runs")
                val line = tr("{0} qadam · {1} km", Format.number(day.optInt("steps")), Format.km((day.optInt("walk_m") + day.optInt("run_m")).toDouble())) +
                    (if (runs > 0) tr(" · yugurish {0} km", Format.km(day.optInt("run_m").toDouble())) else "") +
                    (if (day.optInt("exercises") > 0) tr(" · {0} mashq", day.optInt("exercises")) else "")
                list.addView(row(Days.label(date), line, tr("{0} kkal", day.optInt("kcal")), if (runs > 0) R.drawable.ic_run else R.drawable.ic_walk) {
                    DayActivity.open(this, who, child, date, name, family)
                })
            }
        }
        body.addView(list)
        body.addView(Ui.gap(this, 10))
        if (!page.optBoolean("body_known", true)) body.addView(Ui.label(this, Days.bodyNote(who), 13f, R.color.text_second))
    }

    private fun row(title: String, line: String, right: String, icon: Int?, onTap: (() -> Unit)? = null): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = Ui.dp(this@HistoryActivity, 56)
            setPadding(0, Ui.dp(this@HistoryActivity, 6), 0, Ui.dp(this@HistoryActivity, 6))
        }
        if (icon != null) {
            row.addView(ImageView(this).apply {
                setImageResource(icon)
                scaleType = ImageView.ScaleType.CENTER
                background = Ui.rounded(this@HistoryActivity, if (icon == R.drawable.ic_run) R.color.teal_tint else R.color.brand_tint, 14)
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }, LinearLayout.LayoutParams(Ui.dp(this, 44), Ui.dp(this, 44)))
        }
        val words = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(if (icon != null) Ui.dp(this@HistoryActivity, 12) else 0, 0, Ui.dp(this@HistoryActivity, 8), 0)
        }
        words.addView(Ui.label(this, title, 15f, weight = 700))
        words.addView(Ui.label(this, line, 13f, R.color.text_second))
        row.addView(words, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        if (right.isNotEmpty()) row.addView(Ui.label(this, right, 14f, R.color.saffron_text, weight = 700))
        row.contentDescription = "$title. $line. $right"
        if (onTap != null) Ui.tap(row, 14) { onTap() }
        return row
    }
}

/** Words, numbers and little drawings the history and day screens share. */
object Days {
    // Getters: read in the language in use. Lowercase: in a date ("5-dekabr"); capitalised: a month's title.
    private val MONTHS get() = listOf(tr("yanvar"), tr("fevral"), tr("mart"), tr("aprel"), tr("may"), tr("iyun"), tr("iyul"), tr("avgust"), tr("sentabr"), tr("oktabr"), tr("noyabr"), tr("dekabr"))
    private val MONTH_TITLES get() = listOf(tr("Yanvar"), tr("Fevral"), tr("Mart"), tr("Aprel"), tr("May"), tr("Iyun"), tr("Iyul"), tr("Avgust"), tr("Sentabr"), tr("Oktabr"), tr("Noyabr"), tr("Dekabr"))
    private val SHORT_MONTHS get() = listOf(tr("Yan"), tr("Fev"), tr("Mar"), tr("Apr"), tr("May"), tr("Iyn"), tr("Iyl"), tr("Avg"), tr("Sen"), tr("Okt"), tr("Noy"), tr("Dek"))

    fun head(activity: Activity, title: String): View {
        val head = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val back = ImageView(activity).apply {
            setImageResource(R.drawable.ic_back)
            scaleType = ImageView.ScaleType.CENTER
            background = Ui.rounded(activity, R.color.card, 22)
            contentDescription = tr("Orqaga")
        }
        Ui.tap(back, 22) { activity.finish() }
        head.addView(back, LinearLayout.LayoutParams(Ui.dp(activity, 44), Ui.dp(activity, 44)))
        head.addView(View(activity), LinearLayout.LayoutParams(Ui.dp(activity, 12), 1))
        head.addView(Ui.label(activity, title, 21f, heading = true), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        return head
    }

    private fun parse(date: String): LocalDate? = try {
        LocalDate.parse(date)
    } catch (e: Exception) {
        null
    }

    fun weekdayName(day: DayOfWeek): String = when (day) {
        DayOfWeek.MONDAY -> tr("Dushanba")
        DayOfWeek.TUESDAY -> tr("Seshanba")
        DayOfWeek.WEDNESDAY -> tr("Chorshanba")
        DayOfWeek.THURSDAY -> tr("Payshanba")
        DayOfWeek.FRIDAY -> tr("Juma")
        DayOfWeek.SATURDAY -> tr("Shanba")
        else -> tr("Yakshanba")
    }

    /** "Bugun", "Kecha", "Payshanba, 3-dekabr". */
    fun label(date: String): String {
        val day = parse(date) ?: return date
        val today = LocalDate.now()
        return when (day) {
            today -> tr("Bugun")
            today.minusDays(1) -> tr("Kecha")
            else -> tr("{0}, {1}-{2}", weekdayName(day.dayOfWeek), day.dayOfMonth, MONTHS[day.monthValue - 1])
        }
    }

    /** "3-dekabr". */
    fun short(date: String): String {
        val day = parse(date) ?: return date
        return tr("{0}-{1}", day.dayOfMonth, MONTHS[day.monthValue - 1])
    }

    /** "Du" … "Ya" under a week's bars. */
    fun weekday(date: String): String = parse(date)?.let { weekdayName(it.dayOfWeek).take(2) }.orEmpty()

    /** A month's bars are too narrow for every label: the day's number every fifth day. */
    fun everyFifth(date: String): String = parse(date)?.takeIf { it.dayOfMonth % 5 == 0 }?.dayOfMonth?.toString().orEmpty()

    /** A year's days added up by month, oldest first: (label, walked, run). */
    fun months(days: List<JSONObject>): List<Triple<String, Int, Int>> {
        val out = LinkedHashMap<String, IntArray>()
        for (day in days) {
            val date = parse(day.optString("date")) ?: continue
            val sums = out.getOrPut("${date.year}-${date.monthValue}") { intArrayOf(date.monthValue, 0, 0) }
            sums[1] += day.optInt("walk_m")
            sums[2] += day.optInt("run_m")
        }
        return out.values.map { Triple(SHORT_MONTHS[it[0] - 1], it[1], it[2]) }
    }

    /** A year's list: one line a month, oldest first: ("Dekabr 2026", "…"). */
    fun monthRows(days: List<JSONObject>): List<Pair<String, String>> {
        val out = LinkedHashMap<String, IntArray>()
        for (day in days) {
            val date = parse(day.optString("date")) ?: continue
            val sums = out.getOrPut("${date.year}-${date.monthValue}") { intArrayOf(date.year, date.monthValue, 0, 0, 0, 0) }
            sums[2] += day.optInt("steps")
            sums[3] += day.optInt("walk_m") + day.optInt("run_m")
            sums[4] += day.optInt("kcal")
            sums[5] += day.optInt("runs")
        }
        return out.values.filter { it[2] > 0 || it[3] > 0 }.map {
            val name = MONTH_TITLES[it[1] - 1]
            "$name ${it[0]}" to tr("{0} qadam · {1} km · {2} kkal", Format.number(it[2]), Format.km(it[3].toDouble()), Format.number(it[4])) + if (it[5] > 0) tr(" · {0} yugurish", it[5]) else ""
        }
    }

    fun bodyNote(who: String): String = when (who) {
        HealthSync.CHILD -> tr("Kaloriya taxminan: ota-onang vazn va boʻyingni kiritsa, aniqroq boʻladi.")
        HealthSync.PARENT -> tr("Kaloriya taxminan, yoshga koʻra. Aniqroq boʻlishi uchun bola sahifasida «Vazn va boʻy» ni kiriting.")
        else -> tr("Kaloriya taxminan. Aniqroq boʻlishi uchun: Profil, Shaxsiy maʼlumotlar, vazn va boʻy.")
    }

    fun swatch(activity: Activity, color: Int): View = View(activity).apply {
        background = Ui.rounded(activity, color, 3)
        layoutParams = LinearLayout.LayoutParams(Ui.dp(activity, 12), Ui.dp(activity, 12))
    }

    /** Columns of walked (below, brand tint) and run (above, turquoise) metres; the last one stands out. */
    fun stacked(activity: Activity, columns: List<Triple<String, Int, Int>>): View {
        val row = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            contentDescription = tr("Yurish va yugurish, km: ") + columns.filter { it.second + it.third > 0 }.joinToString(", ") {
                "${it.first} ${Format.km((it.second + it.third).toDouble())}"
            }
        }
        val most = maxOf(1, columns.maxOfOrNull { it.second + it.third } ?: 1)
        val thin = columns.size > 12
        for ((index, column) in columns.withIndex()) {
            val holder = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
            }
            val box = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
            val walk = column.second * 100 / most
            val run = column.third * 100 / most
            val last = index == columns.size - 1
            box.addView(View(activity), LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, (100 - walk - run).coerceAtLeast(0).toFloat()))
            if (run > 0) box.addView(View(activity).apply { background = Ui.rounded(activity, R.color.teal, if (thin) 2 else 5) },
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, run.toFloat()))
            if (walk > 0) box.addView(View(activity).apply { background = Ui.rounded(activity, if (last) R.color.brand else R.color.brand_tint, if (thin) 2 else 5) },
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, walk.toFloat()))
            holder.addView(box, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(activity, 84)))
            holder.addView(Ui.label(activity, column.first, if (thin) 10f else 12f, R.color.text_second, weight = 600).apply {
                gravity = Gravity.CENTER
                setPadding(0, Ui.dp(activity, 6), 0, 0)
                maxLines = 1
            })
            val margin = Ui.dp(activity, if (thin) 1 else 4)
            row.addView(holder, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                leftMargin = margin
                rightMargin = margin
            })
        }
        return row
    }
}
