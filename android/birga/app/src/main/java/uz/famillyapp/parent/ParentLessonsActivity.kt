package uz.famillyapp.parent

import uz.famillyapp.L
import uz.famillyapp.R
import uz.famillyapp.tr

import android.os.Bundle
import org.json.JSONArray
import org.json.JSONObject

/**
 * Ota-onaga darslar: short lessons for the adults of the family, each a few minutes to read. The
 * first lessons are open on every plan, the rest with Premium; a locked one leads parents to the
 * plans. Each adult has their own progress.
 */
class ParentLessonsActivity : Screen() {
    private val family by lazy { intent.getStringExtra("family").orEmpty() }
    private val plan by lazy { intent.getStringExtra("plan") ?: "free" }
    private val parent by lazy { intent.getStringExtra("parent") != "0" }
    private var loaded = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        loading(tr("Ota-onaga darslar"))
    }

    override fun onResume() {
        super.onResume()
        load()
    }

    private fun load() {
        call("GET", "families/$family/lessons/?lang=${L.lang}") { reply ->
            if (!reply.ok) {
                if (!loaded) trouble(tr("Ota-onaga darslar"), reply) { load() } else failed(reply)
                return@call
            }
            loaded = true
            draw(reply.obj ?: JSONObject())
        }
    }

    private fun draw(data: JSONObject) {
        clear()
        title(tr("Ota-onaga darslar"))
        page.addView(text(tr("Har biri 3–5 daqiqalik qisqa dars: asosiy fikrlar va bugun sinab koʻradigan bitta ish."), 14f, R.color.text_second))
        gap(10)
        page.addView(text(tr("{0} / {1} oʻqildi", data.optInt("read"), data.optInt("total")), 15f, weight = 700))
        gap(14)
        val array = data.optJSONArray("lessons") ?: JSONArray()
        val lessons = (0 until array.length()).map { array.getJSONObject(it) }
        val list = group()
        lessons.forEachIndexed { index, lesson ->
            val locked = lesson.optBoolean("locked")
            val read = lesson.optBoolean("read")
            val hint = when {
                locked -> tr("Premium bilan ochiladi")
                else -> tr("{0} daqiqa · {1} yosh", lesson.optInt("minutes"), lesson.optString("ages"))
            }
            val icon = if (locked) R.drawable.ic_lock else if (read) R.drawable.ic_check else R.drawable.ic_book
            val tint = if (locked) R.color.bg else if (read) R.color.teal_tint else R.color.saffron_tint
            list.addView(line(icon, tint, lesson.optString("title"), hint = hint,
                value = if (read) tr("Oʻqildi") else "", last = index == lessons.lastIndex) {
                if (locked) openPlan() else open(ParentLessonActivity::class.java, "family" to family, "key" to lesson.optString("key"))
            })
        }
        page.addView(list)
        if (!data.optBoolean("all_open")) {
            gap(14)
            page.addView(text(tr("Qolgan darslar Premium obunada ochiladi."), 13f, R.color.text_second))
        }
    }

    private fun openPlan() {
        if (parent) {
            open(PlanActivity::class.java, "family" to family, "plan" to plan)
        } else {
            toast(tr("Bu dars Premium bilan ochiladi. Obunani ota-ona yoqadi."))
        }
    }
}
