package uz.famillyapp.parent

import uz.famillyapp.tr

import uz.famillyapp.R
import uz.famillyapp.Ui

import android.os.Bundle
import android.view.Gravity
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import org.json.JSONArray
import org.json.JSONObject

/**
 * The "Vazifalar" place of the bottom menu: the family's weekly goal, the adult's own tasks for
 * today (parents develop too), and every child's tasks, to change or take away.
 */
class TasksActivity : Screen() {
    private val family by lazy { intent.getStringExtra("family").orEmpty() }
    private val parent by lazy { intent.getStringExtra("parent") != "0" }
    private var me = ""
    private var drawn = false

    private class Data(
        val me: JSONObject?,
        val family: JSONObject?,
        val tasks: JSONArray,
        val myDay: JSONObject?,
        val week: JSONObject?,
        val problem: Reply?,
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        loading(tr("Vazifalar"), back = false)
        tabs(Tab.TASKS) { passOn("family", "parent", "phones", "me", "plan") }
    }

    override fun onResume() {
        super.onResume()
        load()
    }

    private fun load() {
        work({
            val families = Api.call(this, "GET", "families/")
            if (!families.ok) return@work Data(null, null, JSONArray(), null, null, families)
            val info = (0 until families.arr.length()).map { families.arr.getJSONObject(it) }.firstOrNull { it.optString("id") == family }
            val tasks = Api.call(this, "GET", "families/$family/tasks/")
            if (!tasks.ok) return@work Data(null, null, JSONArray(), null, null, tasks)
            Data(
                Api.call(this, "GET", "me/").obj,
                info,
                tasks.arr,
                Api.call(this, "GET", "families/$family/my-day/").obj,
                Api.call(this, "GET", "families/$family/week/").obj,
                null,
            )
        }) { show(it) }
    }

    private fun show(data: Data) {
        if (data.problem != null) {
            if (drawn) notice(Texts.problem(data.problem), error = true) else trouble(tr("Vazifalar"), data.problem, back = false) { load() }
            return
        }
        drawn = true
        me = data.me?.optString("id").orEmpty()
        clear()
        title(tr("Vazifalar"), back = false)

        // --- The weekly goal ---
        val week = data.week
        if (week != null) {
            section(tr("Haftalik maqsad"))
            val card = Ui.card(this, radiusDp = 20)
            val everyone = mutableListOf<Triple<String, Int, Int>>()
            val adults = week.optJSONArray("adults") ?: JSONArray()
            for (i in 0 until adults.length()) {
                val adult = adults.getJSONObject(i)
                val name = adult.optString("full_name").ifEmpty { tr("Ota-ona") }
                if (adult.optInt("due") > 0 || adult.optString("user_id") == me) {
                    everyone += Triple(if (adult.optString("user_id") == me) tr("{0} (siz)", name) else name, adult.optInt("done"), adult.optInt("due"))
                }
            }
            val kids = week.optJSONArray("children") ?: JSONArray()
            for (i in 0 until kids.length()) {
                val child = kids.getJSONObject(i)
                everyone += Triple(child.optString("name"), child.optInt("done"), child.optInt("due"))
            }
            for ((index, item) in everyone.withIndex()) {
                if (index > 0) card.addView(Ui.gap(this, 12))
                val (name, done, due) = item
                card.addView(row(
                    text(name, 15f, weight = 600).also { it.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f) },
                    text(if (due == 0) tr("vazifa yoʻq") else "$done / $due", 14f, R.color.text_second, 600),
                ))
                card.addView(Ui.gap(this, 6))
                card.addView(bar(done, due))
            }
            if (everyone.isEmpty()) card.addView(text(tr("Bu hafta hali vazifa yoʻq."), 15f, R.color.text_second))
            card.addView(Ui.gap(this, 10))
            card.addView(text(tr("Dushanbadan yakshanbagacha: nechta vazifa bajarildi."), 13f, R.color.text_second))
            page.addView(card)
            gap(14)
        }

        // --- The adult's own tasks for today ---
        section(tr("Mening vazifalarim"))
        val myDay = data.myDay
        val today = myDay?.optString("date").orEmpty()
        val mine = myDay?.optJSONArray("tasks") ?: JSONArray()
        if (mine.length() == 0) {
            page.addView(text(tr("Bugun oʻzingiz uchun vazifa yoʻq. Bolalarga oʻrnak boʻling: kitob oʻqish, sport, oila bilan vaqt."), 14f, R.color.text_second))
            gap(8)
        }
        for (i in 0 until mine.length()) {
            page.addView(ownTask(mine.getJSONObject(i), today))
            gap(8)
        }
        page.addView(Ui.button(this, tr("Oʻzim uchun vazifa"), primary = false) {
            open(TaskActivity::class.java, "mode" to "own", "family" to family, "me" to me)
        })
        gap(18)

        // --- Every child's tasks ---
        val children = data.family?.optJSONArray("children") ?: JSONArray()
        for (c in 0 until children.length()) {
            val child = children.getJSONObject(c)
            val childId = child.optString("id")
            val name = child.optString("name")
            section(tr("{0} vazifalari", name))
            val theirs = (0 until data.tasks.length()).map { data.tasks.getJSONObject(it) }.filter { it.optString("child") == childId }
            if (theirs.isEmpty()) {
                page.addView(text(tr("Hali vazifa berilmagan."), 14f, R.color.text_second))
                gap(8)
            }
            for (task in theirs) {
                page.addView(childTask(task, name))
                gap(8)
            }
            if (parent) {
                page.addView(Ui.button(this, tr("{0} uchun vazifa berish", name), primary = false) {
                    open(TaskActivity::class.java, "child" to childId, "family" to family, "name" to name)
                })
            }
            gap(18)
        }
        if (children.length() == 0) page.addView(text(tr("Avval bosh ekranda bola qoʻshing."), 15f, R.color.text_second))
    }

    private fun bar(done: Int, due: Int) = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
        max = due.coerceAtLeast(1)
        progress = done.coerceAtMost(max)
        progressTintList = android.content.res.ColorStateList.valueOf(getColor(R.color.teal))
        progressBackgroundTintList = android.content.res.ColorStateList.valueOf(getColor(R.color.teal_tint))
        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this@TasksActivity, 8))
    }

    /** An adult's task for today: a tap marks it done, another tap takes the mark back. */
    private fun ownTask(task: JSONObject, today: String): LinearLayout {
        val done = task.optJSONObject("submission")?.optString("status") == "approved"
        val card = Ui.card(this)
        val mark = ImageView(this).apply {
            setImageResource(R.drawable.ic_check)
            imageTintList = android.content.res.ColorStateList.valueOf(getColor(if (done) R.color.on_brand else R.color.teal_tint))
            background = android.graphics.drawable.GradientDrawable().apply {
                shape = android.graphics.drawable.GradientDrawable.OVAL
                setColor(getColor(if (done) R.color.teal else R.color.bg))
            }
            setPadding(Ui.dp(this@TasksActivity, 6), Ui.dp(this@TasksActivity, 6), Ui.dp(this@TasksActivity, 6), Ui.dp(this@TasksActivity, 6))
            layoutParams = LinearLayout.LayoutParams(Ui.dp(this@TasksActivity, 36), Ui.dp(this@TasksActivity, 36))
        }
        val words = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dp(this@TasksActivity, 12), 0, 0, 0)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        words.addView(text(task.optString("title"), 16f, if (done) R.color.text_second else R.color.text, 600))
        words.addView(text(Texts.repeat(task.optString("repeat")) + if (done) tr(" · bajarildi") else "", 13f, R.color.text_second))
        card.addView(row(mark, words))
        card.contentDescription = task.optString("title") + if (done) tr(", bajarildi") else tr(", bajarilmagan")
        val id = task.optString("id")
        Ui.tap(card, 16) {
            if (done) {
                call("DELETE", "tasks/$id/done/?date=$today") { reply -> if (!failed(reply)) load() }
            } else {
                call("POST", "tasks/$id/done/", JSONObject().put("for_date", today)) { reply ->
                    if (failed(reply)) return@call
                    notice(tr("Barakalla! Bajarildi."))
                    load()
                }
            }
        }
        return card
    }

    /** A child's task: what it gives and how often; a parent taps it to change it or take it away. */
    private fun childTask(task: JSONObject, name: String): LinearLayout {
        val card = Ui.card(this)
        card.addView(text(task.optString("title"), 16f, weight = 600))
        val details = buildList {
            add(tr("+{0} ball", task.optInt("points")))
            if (task.optInt("bonus_minutes") > 0) add(tr("+{0} daq", task.optInt("bonus_minutes")))
            add(Texts.repeat(task.optString("repeat")))
            if (task.optBoolean("requires_photo")) add(tr("rasm bilan"))
        }
        card.addView(text(details.joinToString(" · "), 13f, R.color.text_second))
        if (parent) {
            card.addView(text(tr("Oʻzgartirish"), 13f, R.color.brand_text, 600).apply { gravity = Gravity.END })
            Ui.tap(card, 16) {
                open(TaskActivity::class.java, "mode" to "edit", "task" to task.toString(), "family" to family, "name" to name)
            }
        }
        return card
    }
}
