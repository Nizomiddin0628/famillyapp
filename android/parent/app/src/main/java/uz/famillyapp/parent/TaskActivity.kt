package uz.famillyapp.parent

import android.os.Bundle
import android.view.Gravity
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Switch
import org.json.JSONArray
import org.json.JSONObject

/** Giving a child a task: from a ready-made one in a tap, or written by the parent. */
class TaskActivity : Screen() {
    private val child by lazy { intent.getStringExtra("child").orEmpty() }
    private val family by lazy { intent.getStringExtra("family").orEmpty() }
    private val name by lazy { intent.getStringExtra("name").orEmpty() }

    private lateinit var templatesBox: LinearLayout
    private lateinit var form: LinearLayout
    private lateinit var titleField: EditText
    private lateinit var pointsField: EditText
    private lateinit var bonusField: EditText
    private lateinit var repeatBox: LinearLayout
    private lateinit var photo: Switch
    private var templates = JSONArray()
    private var template = ""
    private var repeat = "once"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        title("Vazifa berish")
        page.addView(text("$name uchun", 15f, R.color.text_second))
        gap(12)
        section("Tayyor vazifalar")
        templatesBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        page.addView(templatesBox)
        gap(12)

        form = Ui.card(this, radiusDp = 28)
        form.addView(text("Vazifa nomi", 13f, R.color.text_second, 600))
        titleField = field("Masalan, xonani yigʻish")
        form.addView(titleField)
        form.addView(Ui.gap(this, 10))
        val numbers = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val left = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        left.addView(text("Ball", 13f, R.color.text_second, 600))
        pointsField = field("10", "10", Kind.NUMBER, fill = R.color.saffron_tint)
        left.addView(pointsField)
        val right = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        right.addView(text("Bonus daqiqa", 13f, R.color.text_second, 600))
        bonusField = field("15", "15", Kind.NUMBER, fill = R.color.teal_tint)
        right.addView(bonusField)
        numbers.addView(left, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        numbers.addView(android.view.View(this), LinearLayout.LayoutParams(Ui.dp(this, 10), 1))
        numbers.addView(right, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        form.addView(numbers)
        form.addView(Ui.gap(this, 12))
        form.addView(text("Takrorlanish", 13f, R.color.text_second, 600))
        form.addView(Ui.gap(this, 6))
        repeatBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        form.addView(repeatBox)
        drawRepeat()
        form.addView(Ui.gap(this, 12))
        photo = Switch(this).apply {
            text = "Rasm bilan tasdiqlash"
            textSize = 16f
            typeface = Ui.typeface(this@TaskActivity, false, 500)
            setTextColor(getColor(R.color.text))
            isChecked = true
            minHeight = Ui.dp(this@TaskActivity, 48)
        }
        form.addView(photo)
        page.addView(form)
        gap(14)
        page.addView(Ui.button(this, "Vazifa berish") { give() })

        call("GET", "task-templates/") { reply ->
            if (failed(reply)) return@call
            templates = reply.arr
            drawTemplates()
        }
    }

    private fun drawRepeat() {
        repeatBox.removeAllViews()
        repeatBox.addView(choices(listOf("once" to "Bir marta", "daily" to "Har kuni", "weekdays" to "Du–Ju", "weekly" to "Haftada"), repeat) {
            repeat = it
            drawRepeat()
        })
    }

    private fun drawTemplates() {
        templatesBox.removeAllViews()
        var row: LinearLayout? = null
        for (i in 0 until templates.length()) {
            val item = templates.getJSONObject(i)
            if (i % 2 == 0) {
                row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                templatesBox.addView(row)
                templatesBox.addView(Ui.gap(this, 8))
            }
            val picked = item.optString("id") == template
            val button = Ui.label(this, item.optString("title_uz"), 14f, if (picked) R.color.on_brand else R.color.text, weight = 600).apply {
                gravity = Gravity.CENTER_VERTICAL
                minHeight = Ui.dp(this@TaskActivity, 52)
                setPadding(Ui.dp(this@TaskActivity, 12), Ui.dp(this@TaskActivity, 6), Ui.dp(this@TaskActivity, 12), Ui.dp(this@TaskActivity, 6))
                background = Ui.rounded(this@TaskActivity, if (picked) R.color.brand else R.color.card, 16)
            }
            Ui.tap(button, 16, onDark = picked) { useTemplate(item) }
            val params = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
            if (i % 2 == 1) params.leftMargin = Ui.dp(this, 8)
            row?.addView(button, params)
        }
        if (templates.length() % 2 == 1) row?.addView(android.view.View(this), LinearLayout.LayoutParams(0, 1, 1f).apply { leftMargin = Ui.dp(this@TaskActivity, 8) })
    }

    private fun useTemplate(item: JSONObject) {
        template = item.optString("id")
        titleField.setText(item.optString("title_uz"))
        pointsField.setText(item.optInt("points").toString())
        bonusField.setText(item.optInt("bonus_minutes").toString())
        photo.isChecked = item.optBoolean("requires_photo")
        drawTemplates()
        // The form is below twenty templates: show it with the values filled in.
        page.post { (page.parent as? android.widget.ScrollView)?.smoothScrollTo(0, form.top) }
    }

    private fun give() {
        val title = titleField.text.toString().trim()
        if (title.isEmpty()) {
            toast("Vazifa nomini yozing yoki tayyor vazifani tanlang")
            return
        }
        val points = pointsField.text.toString().toIntOrNull()?.coerceIn(0, 1000) ?: 10
        val bonus = bonusField.text.toString().toIntOrNull()?.coerceIn(0, 240) ?: 15
        val body = JSONObject()
            .put("child", child)
            .put("title", title.take(120))
            .put("points", points)
            .put("bonus_minutes", bonus)
            .put("requires_photo", photo.isChecked)
            .put("repeat", repeat)
        if (template.isNotEmpty()) body.put("template", template)
        call("POST", "families/$family/tasks/", body) { reply ->
            if (failed(reply)) return@call
            finishWith("Vazifa berildi. Bola telefonida 30 soniya ichida chiqadi.")
        }
    }
}
