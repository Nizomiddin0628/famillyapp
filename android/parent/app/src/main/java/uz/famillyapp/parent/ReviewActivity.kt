package uz.famillyapp.parent

import android.graphics.BitmapFactory
import android.os.Bundle
import android.widget.ImageView
import android.widget.LinearLayout
import org.json.JSONObject

/** Hand-ins waiting for the parent: the photo, then approve (points and bonus minutes) or send back with a note. */
class ReviewActivity : Screen() {
    private val family by lazy { intent.getStringExtra("family").orEmpty() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        loading("Tekshirish")
    }

    override fun onResume() {
        super.onResume()
        load()
    }

    private fun load() {
        call("GET", "families/$family/submissions/") { reply ->
            if (!reply.ok) return@call trouble("Tekshirish", reply) { load() }
            clear()
            title("Tekshirish")
            val list = reply.arr
            if (list.length() == 0) {
                page.addView(text("Hammasi tekshirilgan. Yangi topshiriq kelsa, shu yerda chiqadi.", 16f, R.color.text_second))
                return@call
            }
            for (i in 0 until list.length()) {
                page.addView(card(list.getJSONObject(i)))
                gap(12)
            }
        }
    }

    private fun card(item: JSONObject): LinearLayout {
        val card = Ui.card(this, radiusDp = 28)
        card.addView(text(item.optString("task_title"), 18f, weight = 700))
        card.addView(text("${item.optString("child_name")} · ${Texts.time(item.optString("submitted_at"))}", 14f, R.color.text_second))
        val photo = item.optString("photo_url")
        if (photo.isNotEmpty() && photo != "null") {
            card.addView(Ui.gap(this, 10))
            val image = ImageView(this).apply {
                adjustViewBounds = true
                scaleType = ImageView.ScaleType.CENTER_CROP
                background = Ui.rounded(this@ReviewActivity, R.color.bg, 16)
                clipToOutline = true
                contentDescription = "Topshiriq rasmi"
            }
            card.addView(image, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 240)))
            work({ Api.picture(this, photo)?.let { BitmapFactory.decodeByteArray(it, 0, it.size) } }) { bitmap ->
                if (bitmap != null) image.setImageBitmap(bitmap)
            }
        } else {
            card.addView(text("Rasmsiz vazifa", 14f, R.color.text_second))
        }
        card.addView(Ui.gap(this, 12))
        val id = item.optString("id")
        val buttons = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        buttons.addView(Ui.button(this, "Tasdiqlash") {
            call("POST", "submissions/$id/approve/", JSONObject().put("note", "")) { reply ->
                if (failed(reply)) return@call
                val done = reply.obj
                toast("+${done?.optInt("points_awarded")} ball, +${done?.optInt("bonus_minutes_awarded")} daqiqa")
                load()
            }
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        buttons.addView(android.view.View(this), LinearLayout.LayoutParams(Ui.dp(this, 10), 1))
        buttons.addView(Ui.button(this, "Qaytarish", primary = false) {
            ask("Nima uchun qaytaryapsiz? Bola shu izohni koʻradi.", "Masalan, choyshab yigʻilmagan", "Qaytarish") { note ->
                call("POST", "submissions/$id/reject/", JSONObject().put("note", note.take(200))) { reply ->
                    if (!failed(reply)) load()
                }
            }
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        card.addView(buttons)
        return card
    }
}
