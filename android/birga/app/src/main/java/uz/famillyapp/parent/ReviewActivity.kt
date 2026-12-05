package uz.famillyapp.parent

import uz.famillyapp.tr

import uz.famillyapp.R
import uz.famillyapp.Ui

import android.app.Dialog
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Bundle
import android.widget.ImageView
import android.widget.LinearLayout
import org.json.JSONObject

/**
 * Hand-ins waiting for the parent: the photo, then approve (points and bonus minutes) or send back
 * with a note. A grandparent (guardian) sees the same list without the buttons.
 */
class ReviewActivity : Screen() {
    private val family by lazy { intent.getStringExtra("family").orEmpty() }
    private val parent by lazy { intent.getStringExtra("parent") != "0" }

    /** Photos already fetched, by hand-in: the list is drawn again after every decision. */
    private val pictures = HashMap<String, Bitmap>()
    private var whole: Dialog? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        loading(tr("Tekshirish"))
    }

    override fun onResume() {
        super.onResume()
        load()
    }

    override fun onDestroy() {
        whole?.dismiss()
        super.onDestroy()
    }

    private fun load() {
        call("GET", "families/$family/submissions/") { reply ->
            if (!reply.ok) return@call trouble(tr("Tekshirish"), reply) { load() }
            clear()
            title(tr("Tekshirish"))
            val list = reply.arr
            if (list.length() == 0) {
                page.addView(text(tr("Hammasi tekshirilgan. Yangi topshiriq kelsa, shu yerda chiqadi."), 16f, R.color.text_second))
                return@call
            }
            for (i in 0 until list.length()) {
                page.addView(card(list.getJSONObject(i)))
                gap(12)
            }
        }
    }

    private fun card(item: JSONObject): LinearLayout {
        val id = item.optString("id")
        val card = Ui.card(this, radiusDp = 28)
        card.addView(text(item.optString("task_title"), 18f, weight = 700))
        card.addView(text("${item.optString("child_name")} · ${Texts.time(item.optString("submitted_at"))}", 14f, R.color.text_second))
        val photo = item.optString("photo_url")
        if (photo.isNotEmpty() && photo != "null") {
            card.addView(Ui.gap(this, 10))
            val image = ImageView(this).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                background = Ui.rounded(this@ReviewActivity, R.color.bg, 16)
                clipToOutline = true
                contentDescription = tr("Topshiriq rasmi. Toʻliq koʻrish uchun bosing")
                // The card shows the middle of the photo; a tap shows all of it.
                setOnClickListener { pictures[id]?.let { showWhole(it) } }
            }
            card.addView(image, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 240)))
            val known = pictures[id]
            if (known != null) {
                image.setImageBitmap(known)
            } else {
                work({ Api.picture(this, photo)?.let { decode(it) } }) { bitmap ->
                    if (bitmap != null) {
                        pictures[id] = bitmap
                        image.setImageBitmap(bitmap)
                    }
                }
            }
        } else if (item.optJSONObject("workout") != null) {
            // An exercise task: what the child's phone counted is the proof.
            val workout = item.optJSONObject("workout") ?: JSONObject()
            val exercise = uz.famillyapp.health.Exercises.byCode(workout.optString("kind"))
            val amount = if (exercise?.timed == true) workout.optInt("seconds") else workout.optInt("count")
            val how = when (workout.optString("method")) {
                "manual" -> tr("qoʻlda sanalgan (telefonda sensor yoʻq)")
                "camera" -> tr("kamera bilan sanalgan")
                else -> tr("telefon sensori sanagan")
            }
            val box = Ui.card(this, R.color.teal_tint, 18)
            box.addView(text("${exercise?.name ?: tr("Mashq")}: $amount ${exercise?.unit ?: tr("marta")}", 17f, weight = 700))
            box.addView(text(tr("{0} ichida · {1}", uz.famillyapp.health.Format.clock(workout.optInt("seconds")), how), 14f))
            card.addView(Ui.gap(this, 10))
            card.addView(box)
        } else {
            card.addView(text(tr("Rasmsiz vazifa"), 14f, R.color.text_second))
        }
        card.addView(Ui.gap(this, 12))
        if (!parent) {
            card.addView(text(tr("Ota-ona tekshiradi: tasdiqlaydi yoki izoh bilan qaytaradi."), 14f, R.color.text_second))
            return card
        }
        val buttons = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        buttons.addView(Ui.button(this, tr("Tasdiqlash")) {
            call("POST", "submissions/$id/approve/", JSONObject().put("note", "")) { reply ->
                if (failed(reply)) return@call
                val done = reply.obj
                toast(tr("+{0} ball, +{1} daqiqa", done?.optInt("points_awarded"), done?.optInt("bonus_minutes_awarded")))
                load()
            }
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        buttons.addView(android.view.View(this), LinearLayout.LayoutParams(Ui.dp(this, 10), 1))
        buttons.addView(Ui.button(this, tr("Qaytarish"), primary = false) {
            ask(tr("Nima uchun qaytaryapsiz? Bola shu izohni koʻradi."), tr("Masalan, choyshab yigʻilmagan"), tr("Qaytarish")) { note ->
                call("POST", "submissions/$id/reject/", JSONObject().put("note", note.take(200))) { reply ->
                    if (!failed(reply)) load()
                }
            }
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        card.addView(buttons)
        return card
    }

    /** The server takes photos up to 1.5 MB: a very large one is read at half or a quarter of its size. */
    private fun decode(bytes: ByteArray): Bitmap? {
        val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, size)
        var sample = 1
        while (maxOf(size.outWidth, size.outHeight) / sample > 2048) sample *= 2
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
    }

    /** The whole photo on the whole screen; a tap closes it. */
    private fun showWhole(picture: Bitmap) {
        val dialog = Dialog(this, android.R.style.Theme_Black_NoTitleBar_Fullscreen)
        dialog.setContentView(
            ImageView(this).apply {
                setImageBitmap(picture)
                scaleType = ImageView.ScaleType.FIT_CENTER
                setBackgroundColor(getColor(R.color.block_bg))
                contentDescription = tr("Topshiriq rasmi. Yopish uchun bosing")
                setOnClickListener { dialog.dismiss() }
            },
        )
        whole = dialog
        dialog.show()
    }
}
