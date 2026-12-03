package uz.famillyapp.parent

import uz.famillyapp.R
import uz.famillyapp.Ui

import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import org.json.JSONArray
import org.json.JSONObject

/**
 * One task form for three cases ("mode"):
 * - new (default): a task for a child, from a ready-made one in a tap or written by the parent;
 * - edit: a child's task changed, or taken away (it goes to the archive, the points stay);
 * - own: the adult's own task (parents develop too): no points and no photo, marked done by hand.
 */
class TaskActivity : Screen() {
    private val mode by lazy { intent.getStringExtra("mode") ?: "new" }
    private val child by lazy { intent.getStringExtra("child").orEmpty() }
    private val family by lazy { intent.getStringExtra("family").orEmpty() }
    private val name by lazy { intent.getStringExtra("name").orEmpty() }
    private val me by lazy { intent.getStringExtra("me").orEmpty() }
    private val task: JSONObject? by lazy { intent.getStringExtra("task")?.let { JSONObject(it) } }

    private lateinit var templatesBox: LinearLayout
    private lateinit var form: LinearLayout
    private lateinit var titleField: EditText
    private lateinit var pointsField: EditText
    private lateinit var bonusField: EditText
    private lateinit var repeatBox: LinearLayout
    private lateinit var photo: Switch
    private lateinit var save: android.widget.TextView
    private var templates = JSONArray()
    private var template = ""
    private var repeat = "once"

    private val own get() = mode == "own"
    private val editing get() = mode == "edit"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        title(
            when {
                editing -> "Vazifani oʻzgartirish"
                own -> "Oʻzim uchun vazifa"
                else -> "Vazifa berish"
            },
        )
        page.addView(text(if (own) "Bajarganingizda belgilaysiz; haftalik maqsadga qoʻshiladi." else "$name uchun", 15f, R.color.text_second))
        gap(12)
        templatesBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        if (!editing) {
            section("Tayyor vazifalar")
            page.addView(templatesBox)
            gap(12)
        }

        form = Ui.card(this, radiusDp = 28)
        form.addView(text("Vazifa nomi", 13f, R.color.text_second, 600))
        titleField = field(if (own) "Masalan, 20 daqiqa kitob oʻqish" else "Masalan, xonani yigʻish")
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
        numbers.addView(View(this), LinearLayout.LayoutParams(Ui.dp(this, 10), 1))
        numbers.addView(right, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        if (!own) {
            form.addView(numbers)
            form.addView(Ui.gap(this, 6))
            form.addView(text("Bonus daqiqa: tasdiqlaganingizda bugungi ekran vaqtiga qoʻshiladi.", 12f, R.color.text_second))
            form.addView(Ui.gap(this, 12))
        }
        form.addView(text("Takrorlanish", 13f, R.color.text_second, 600))
        form.addView(Ui.gap(this, 6))
        repeatBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        form.addView(repeatBox)
        photo = Switch(this).apply {
            text = "Rasm bilan tasdiqlash"
            textSize = 16f
            typeface = Ui.typeface(this@TaskActivity, false, 500)
            setTextColor(getColor(R.color.text))
            isChecked = true
            minHeight = Ui.dp(this@TaskActivity, 48)
        }
        if (!own) {
            form.addView(Ui.gap(this, 12))
            form.addView(photo)
        }
        page.addView(form)
        gap(14)
        save = Ui.button(this, if (editing) "Saqlash" else if (own) "Qoʻshish" else "Vazifa berish") { give() }
        page.addView(save)

        task?.let { fill(it) }
        drawRepeat()
        if (editing) {
            gap(16)
            page.addView(text("Vazifani olib tashlash", 15f, R.color.danger, 600).apply {
                gravity = Gravity.CENTER
                minHeight = Ui.dp(this@TaskActivity, 48)
                Ui.tap(this, 12) { remove() }
            })
            page.addView(text("Olib tashlangan vazifa boshqa chiqmaydi. Berilgan ballar tarixda qoladi.", 12f, R.color.text_second).apply {
                gravity = Gravity.CENTER
            })
        } else {
            call("GET", "task-templates/" + if (own) "?audience=parent" else "") { reply ->
                if (failed(reply)) return@call
                templates = reply.arr
                drawTemplates()
            }
        }
    }

    /** An existing task's values in the form. */
    private fun fill(item: JSONObject) {
        titleField.setText(item.optString("title"))
        pointsField.setText(item.optInt("points").toString())
        bonusField.setText(item.optInt("bonus_minutes").toString())
        photo.isChecked = item.optBoolean("requires_photo")
        repeat = item.optString("repeat").ifEmpty { "once" }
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
        if (templates.length() % 2 == 1) row?.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f).apply { leftMargin = Ui.dp(this@TaskActivity, 8) })
    }

    private fun useTemplate(item: JSONObject) {
        template = item.optString("id")
        titleField.setText(item.optString("title_uz"))
        pointsField.setText(item.optInt("points").toString())
        bonusField.setText(item.optInt("bonus_minutes").toString())
        photo.isChecked = item.optBoolean("requires_photo")
        drawTemplates()
        // The form is below the templates: show it with the values filled in.
        page.post { (page.parent as? ScrollView)?.smoothScrollTo(0, form.top) }
    }

    private fun give() {
        val title = titleField.text.toString().trim()
        if (title.isEmpty()) {
            notice("Vazifa nomini yozing yoki tayyor vazifani tanlang", error = true)
            return
        }
        val points = pointsField.text.toString().toIntOrNull()?.coerceIn(0, 1000) ?: 10
        val bonus = bonusField.text.toString().toIntOrNull()?.coerceIn(0, 240) ?: 15
        val body = JSONObject().put("title", title.take(120)).put("repeat", repeat)
        if (!own) body.put("points", points).put("bonus_minutes", bonus).put("requires_photo", photo.isChecked)
        if (template.isNotEmpty()) body.put("template", template)
        Ui.busy(save, true, "Saqlanmoqda…")
        val done: (Reply) -> Unit = { reply ->
            Ui.busy(save, false, if (editing) "Saqlash" else if (own) "Qoʻshish" else "Vazifa berish")
            if (!failed(reply)) {
                finishWith(
                    when {
                        editing -> "Saqlandi"
                        own -> "Vazifa qoʻshildi. Bajarganingizda belgilang."
                        else -> "Vazifa berildi. Bola telefonida 30 soniya ichida chiqadi."
                    },
                )
            }
        }
        when {
            editing -> call("PATCH", "tasks/${task?.optString("id")}/", body, done)
            own -> call("POST", "families/$family/tasks/", body.put("assignee", me), done)
            else -> call("POST", "families/$family/tasks/", body.put("child", child), done)
        }
    }

    private fun remove() {
        val id = task?.optString("id") ?: return
        confirm("«${task?.optString("title")}» olib tashlansinmi?", "Olib tashlash") {
            call("DELETE", "tasks/$id/") { reply -> if (!failed(reply)) finishWith("Vazifa olib tashlandi") }
        }
    }
}
