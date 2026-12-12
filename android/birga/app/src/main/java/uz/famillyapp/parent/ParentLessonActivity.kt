package uz.famillyapp.parent

import uz.famillyapp.L
import uz.famillyapp.R
import uz.famillyapp.Ui
import uz.famillyapp.tr

import android.os.Bundle
import org.json.JSONObject

/** One parent lesson: the intro, the key points, one thing to try today and "Oʻqidim". */
class ParentLessonActivity : Screen() {
    private val family by lazy { intent.getStringExtra("family").orEmpty() }
    private val key by lazy { intent.getStringExtra("key").orEmpty() }
    private var loaded = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        loading(tr("Dars"))
        load()
    }

    private fun path() = "families/$family/lessons/$key/"

    private fun load() {
        call("GET", path() + "?lang=${L.lang}") { reply ->
            if (!reply.ok) {
                if (!loaded) trouble(tr("Dars"), reply) { load() } else failed(reply)
                return@call
            }
            loaded = true
            draw(reply.obj ?: JSONObject())
        }
    }

    private fun markRead() {
        call("POST", path() + "read/?lang=${L.lang}") { reply ->
            if (failed(reply)) return@call
            toast(tr("Yaxshi, dars oʻqildi"))
            draw(reply.obj ?: JSONObject())
        }
    }

    private fun draw(lesson: JSONObject) {
        clear()
        title(lesson.optString("title"))
        page.addView(text(tr("{0} daqiqa · {1} yosh", lesson.optInt("minutes"), lesson.optString("ages")), 13f, R.color.text_second))
        gap(12)
        page.addView(text(lesson.optString("intro"), 16f))
        gap(18)

        groupTitle(tr("Asosiy fikrlar"))
        val points = lesson.optJSONArray("points")
        val card = Ui.card(this)
        card.setPadding(Ui.dp(this, 16), Ui.dp(this, 14), Ui.dp(this, 16), Ui.dp(this, 14))
        for (i in 0 until (points?.length() ?: 0)) {
            if (i > 0) card.addView(Ui.gap(this, 10))
            card.addView(text("${i + 1}. ${points!!.optString(i)}", 15f))
        }
        page.addView(card)
        gap(18)

        groupTitle(tr("Bugun sinab koʻring"))
        val today = Ui.card(this, R.color.saffron_tint)
        today.setPadding(Ui.dp(this, 16), Ui.dp(this, 14), Ui.dp(this, 16), Ui.dp(this, 14))
        today.addView(text(lesson.optString("try_today"), 15f, weight = 600))
        page.addView(today)
        gap(22)

        if (lesson.optBoolean("read")) {
            page.addView(text(tr("Siz bu darsni oʻqigansiz."), 14f, R.color.text_second))
        } else {
            page.addView(Ui.button(this, tr("Oʻqidim")) { markRead() })
        }
    }
}
