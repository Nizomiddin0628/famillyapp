package uz.famillyapp.child

import uz.famillyapp.L
import uz.famillyapp.tr

import uz.famillyapp.BaseActivity
import uz.famillyapp.R
import uz.famillyapp.Ui

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.util.LruCache
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

/**
 * Video darslar: the day's YouTube lessons for the child's subjects, more of them for the weaker
 * ones (the parents' marks in Kundalik; the server picks them, backend/diary/videos.py). On top, the
 * subjects and their shares; below, the videos, the weakest subject first. A video plays inside
 * Birga ([PlayerActivity]), with no other videos around it. The last list is kept for offline use.
 */
class VideosActivity : BaseActivity() {

    companion object {
        private const val KEPT = "lesson_videos"

        /** The list kept on the phone, as the server sent it. */
        private fun kept(context: Context): JSONObject? =
            Store.getString(context, KEPT).takeIf { it.isNotEmpty() }?.let { runCatching { JSONObject(it) }.getOrNull() }

        /** A video of the day's lessons, for [PlayerActivity]; null when it is not in the list. */
        fun lesson(context: Context, id: String): WebItem? {
            val videos = kept(context)?.optJSONArray("videos") ?: return null
            for (i in 0 until videos.length()) {
                val video = videos.optJSONObject(i) ?: continue
                if (video.optString("id") == id) return WebItem("video", id, video.optString("title"), video.optString("subject_name"))
            }
            return null
        }

        private val pictures = LruCache<String, Bitmap>(40)
        private val loader = Executors.newFixedThreadPool(3)
    }

    private lateinit var list: LinearLayout
    private var shown = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val page = Ui.page(this)
        page.addView(Ui.header(this, tr("Video darslar"), 24f))
        page.addView(Ui.gap(this, 6))
        page.addView(Ui.label(this, tr("Senga eng kerakli fanlar boʻyicha darslar. Har kuni yangilari chiqadi."), 15f, R.color.text_second))
        page.addView(Ui.gap(this, 16))
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        page.addView(list)
        kept(this)?.let { draw(it) } ?: list.addView(Ui.label(this, tr("Yuklanmoqda…"), 15f, R.color.text_second))
        load()
    }

    private fun load() {
        val token = Store.token(this) ?: return
        Thread {
            val reply = Api.call("GET", "device/videos/?lang=${L.lang}", token)
            val json = reply.json
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                if (reply.status == 200 && json != null) {
                    Store.setString(this, KEPT, json.toString())
                    draw(json)
                } else if (kept(this) == null) {
                    list.removeAllViews()
                    list.addView(Ui.label(this, tr("Internetga ulanib boʻlmadi. Keyinroq qayta oching."), 15f, R.color.text_second))
                }
            }
        }.start()
    }

    private fun objects(array: JSONArray?): List<JSONObject> =
        if (array == null) emptyList() else (0 until array.length()).mapNotNull { array.optJSONObject(it) }

    private fun draw(json: JSONObject) {
        val fingerprint = json.toString()
        if (fingerprint == shown) return
        shown = fingerprint
        list.removeAllViews()
        val focus = objects(json.optJSONArray("focus"))
        val videos = objects(json.optJSONArray("videos"))
        if (focus.isEmpty()) {
            val card = Ui.card(this, R.color.saffron_tint, radiusDp = 20)
            card.addView(Ui.label(this, tr("Hali fanlar yoʻq"), 17f, heading = true))
            card.addView(Ui.label(this, tr("Ota-onang Kundalikka fanlaringni va baholaringni kiritsa, shu fanlar boʻyicha video darslar chiqadi."), 14f, R.color.text_second))
            list.addView(card)
            return
        }

        val card = Ui.card(this, R.color.brand_tint, radiusDp = 20)
        card.addView(Ui.label(this, tr("Bugun koʻproq shu fanlarga e'tibor ber"), 16f, heading = true))
        card.addView(Ui.gap(this, 8))
        for (row in focus.filter { it.optInt("share") > 0 }.take(5)) {
            card.addView(shareLine(row.optString("name"), row.optInt("share")))
        }
        list.addView(card)
        list.addView(Ui.gap(this, 16))

        if (videos.isEmpty()) {
            list.addView(Ui.label(this,
                if (json.optBoolean("searching")) tr("Bugun yangi video topilmadi. Ertaga yana qarab koʻr.")
                else tr("Ota-onang hali video yoki kanal qoʻshmagan. Ular qoʻshsa, shu yerda chiqadi."),
                15f, R.color.text_second))
            return
        }
        for (video in videos) {
            list.addView(videoCard(video))
            list.addView(Ui.gap(this, 12))
        }
    }

    /** "Tabiatshunoslik" with a bar as long as its share. */
    private fun shareLine(name: String, share: Int): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, Ui.dp(this@VideosActivity, 4), 0, Ui.dp(this@VideosActivity, 4))
        }
        row.addView(Ui.label(this, name, 14f, weight = 600).apply { maxLines = 1 },
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 0.45f))
        val track = FrameLayout(this).apply { background = Ui.rounded(this@VideosActivity, R.color.card, 6) }
        val bar = View(this).apply { background = Ui.rounded(this@VideosActivity, R.color.brand, 6) }
        track.addView(bar, FrameLayout.LayoutParams(0, FrameLayout.LayoutParams.MATCH_PARENT))
        track.post {
            bar.layoutParams = FrameLayout.LayoutParams((track.width * share / 100).coerceAtLeast(Ui.dp(this, 6)), FrameLayout.LayoutParams.MATCH_PARENT)
        }
        row.addView(track, LinearLayout.LayoutParams(0, Ui.dp(this, 10), 0.4f))
        row.addView(Ui.label(this, "$share%", 13f, R.color.text_second, weight = 600).apply { gravity = Gravity.END },
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 0.15f))
        return row
    }

    private fun videoCard(video: JSONObject): View {
        val id = video.optString("id")
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.rounded(this@VideosActivity, R.color.card, 18)
            clipToOutline = true
            contentDescription = video.optString("title")
        }
        val picture = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = GradientDrawable().apply { setColor(0xFF1B1D2A.toInt()) }
            setImageResource(R.drawable.ic_play)
        }
        val frame = FrameLayout(this)
        frame.addView(picture, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        card.addView(frame, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 180)))
        frame.post {
            frame.layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, frame.width * 9 / 16)
        }
        thumbnail(id, picture)
        val text = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dp(this@VideosActivity, 14), Ui.dp(this@VideosActivity, 10), Ui.dp(this@VideosActivity, 14), Ui.dp(this@VideosActivity, 12))
        }
        text.addView(Ui.label(this, video.optString("subject_name"), 12f, R.color.brand_text, weight = 700))
        text.addView(Ui.label(this, Html.plain(video.optString("title")), 16f, weight = 600).apply { maxLines = 2; ellipsize = android.text.TextUtils.TruncateAt.END })
        video.optString("channel").takeIf { it.isNotEmpty() }?.let { text.addView(Ui.label(this, it, 13f, R.color.text_second).apply { maxLines = 1 }) }
        card.addView(text)
        Ui.tap(card, 18) {
            startActivity(Intent(this, PlayerActivity::class.java)
                .putExtra(PlayerActivity.EXTRA_KIND, "video")
                .putExtra(PlayerActivity.EXTRA_REF, id))
        }
        return card
    }

    /** YouTube's small picture of the video, loaded once and kept. */
    private fun thumbnail(id: String, view: ImageView) {
        if (!Regex("[A-Za-z0-9_-]{6,16}").matches(id)) return
        pictures.get(id)?.let {
            view.setImageBitmap(it)
            return
        }
        view.tag = id
        loader.execute {
            val bitmap = try {
                val connection = URL("https://i.ytimg.com/vi/$id/mqdefault.jpg").openConnection() as HttpURLConnection
                connection.connectTimeout = 8_000
                connection.readTimeout = 8_000
                try {
                    connection.inputStream.use { BitmapFactory.decodeStream(it) }
                } finally {
                    connection.disconnect()
                }
            } catch (e: Exception) {
                null
            } ?: return@execute
            pictures.put(id, bitmap)
            runOnUiThread { if (view.tag == id) view.setImageBitmap(bitmap) }
        }
    }

    /** YouTube's titles come with &amp; and &quot; in them. */
    private object Html {
        fun plain(text: String): String = android.text.Html.fromHtml(text, android.text.Html.FROM_HTML_MODE_LEGACY).toString()
    }
}
