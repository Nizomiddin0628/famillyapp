package uz.famillyapp.parent

import uz.famillyapp.L
import uz.famillyapp.tr

import uz.famillyapp.R

import android.os.Bundle
import org.json.JSONArray
import org.json.JSONObject

/**
 * The child's video lessons as the child sees them today, for the parents: which subjects get how
 * many videos (from their marks in Kundalik), and each video, which a parent can take out. The
 * videos taken out are listed at the end, to put back.
 */
class LessonVideosActivity : Screen() {
    private val child by lazy { intent.getStringExtra("child").orEmpty() }
    private val name by lazy { intent.getStringExtra("name").orEmpty() }
    private val parent by lazy { intent.getStringExtra("parent") != "0" }
    private var feed = JSONObject()
    private var hidden = JSONArray()
    private var loaded = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        loading(tr("Video darslar"))
    }

    override fun onResume() {
        super.onResume()
        load()
    }

    private fun load() {
        call("GET", "children/$child/videos/?lang=${L.lang}") { reply ->
            if (!reply.ok) {
                if (!loaded) trouble(tr("Video darslar"), reply) { load() } else failed(reply)
                return@call
            }
            feed = reply.obj ?: JSONObject()
            call("GET", "children/$child/videos/hidden/") { second ->
                if (second.ok) hidden = second.arr
                loaded = true
                draw()
            }
        }
    }

    private fun objects(array: JSONArray?): List<JSONObject> =
        if (array == null) emptyList() else (0 until array.length()).mapNotNull { array.optJSONObject(it) }

    private fun hide(video: String, title: String, hide: Boolean) {
        call("POST", "children/$child/videos/hidden/", JSONObject().put("video", video).put("title", title).put("hidden", hide)) { reply ->
            if (failed(reply)) return@call
            notice(if (hide) tr("Video olib tashlandi") else tr("Video qaytarildi"))
            load()
        }
    }

    private fun draw() {
        clear()
        title(tr("Video darslar"))
        page.addView(text(tr("{0} bugun koʻradigan darslar. Zaif fanlar boʻyicha videolar koʻproq: buni Kundalikdagi baholar va oʻzingiz qoʻygan baho belgilaydi.", name), 14f, R.color.text_second))
        gap(16)

        val focus = objects(feed.optJSONArray("focus"))
        if (focus.isEmpty()) {
            val box = group()
            box.addView(text(tr("Avval Kundalikka fanlarni qoʻshing va har biriga baho qoʻying."), 15f, R.color.text_second))
            page.addView(box)
            return
        }
        groupTitle(tr("Fanlar ulushi"))
        val shares = group()
        for ((i, row) in focus.withIndex()) {
            shares.addView(line(R.drawable.ic_star, R.color.brand_tint, row.optString("name"),
                hint = tr("holati: {0}", row.optDouble("level").toString().removeSuffix(".0")),
                value = "${row.optInt("share")}%", chevron = false, last = i == focus.lastIndex))
        }
        page.addView(shares)
        gap(10)
        if (!feed.optBoolean("searching")) {
            page.addView(text(tr("YouTube'dan avtomatik qidirish hali yoqilmagan, shuning uchun faqat siz qoʻshgan video va kanallar chiqadi (Saytlar, YouTube va dars boʻlimida, fan bilan)."), 13f, R.color.danger))
            gap(10)
        }
        gap(8)

        val videos = objects(feed.optJSONArray("videos"))
        groupTitle(tr("Bugungi videolar ({0})", videos.size))
        val list = group()
        if (videos.isEmpty()) list.addView(text(tr("Hozircha video yoʻq"), 15f, R.color.text_second))
        for ((i, video) in videos.withIndex()) {
            val title = android.text.Html.fromHtml(video.optString("title"), android.text.Html.FROM_HTML_MODE_LEGACY).toString()
            list.addView(line(R.drawable.ic_play, R.color.saffron_tint, title,
                hint = listOf(video.optString("subject_name"), video.optString("channel")).filter { it.isNotEmpty() }.joinToString(" · "),
                last = i == videos.lastIndex,
                onTap = if (parent) ({
                    confirm(tr("Bu videoni bolaning darslaridan olib tashlaysizmi?"), tr("Olib tashlash")) { hide(video.optString("id"), title, true) }
                }) else null))
        }
        page.addView(list)

        val gone = objects(hidden)
        if (gone.isNotEmpty() && parent) {
            gap(18)
            groupTitle(tr("Olib tashlangan videolar"))
            val box = group()
            for ((i, video) in gone.withIndex()) {
                box.addView(line(R.drawable.ic_lock, R.color.bg, video.optString("title").ifEmpty { video.optString("video") },
                    hint = tr("Qaytarish uchun bosing"), last = i == gone.lastIndex) { hide(video.optString("video"), video.optString("title"), false) })
            }
            page.addView(box)
        }
    }
}
