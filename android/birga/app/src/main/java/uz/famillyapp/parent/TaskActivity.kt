package uz.famillyapp.parent

import uz.famillyapp.tr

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
 * (a child's task may also be an exercise the child's phone counts, "Ertalabki mashq": then it
 * has a target instead of a photo, and the phone hands it in itself.)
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

    /** health.Exercises code of an exercise task, "" for an ordinary one. */
    private var exercise = ""
    private lateinit var exercisesBox: LinearLayout
    private lateinit var targetBox: LinearLayout
    private lateinit var targetField: EditText
    private lateinit var targetLabel: android.widget.TextView

    private val own get() = mode == "own"
    private val editing get() = mode == "edit"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        title(
            when {
                editing -> tr("Vazifani oʻzgartirish")
                own -> tr("Oʻzim uchun vazifa")
                else -> tr("Vazifa berish")
            },
        )
        page.addView(text(if (own) tr("Bajarganingizda belgilaysiz; haftalik maqsadga qoʻshiladi.") else tr("{0} uchun", name), 15f, R.color.text_second))
        gap(12)
        templatesBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        exercisesBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        if (!editing && !own) {
            section(tr("Ertalabki mashq"))
            page.addView(text(tr("Bola telefonining kamerasi mashqni koʻrib sanaydi va maqsadga yetganda topshiradi: rasm kerak emas."), 14f, R.color.text_second))
            gap(8)
            page.addView(exercisesBox)
            gap(12)
        }
        if (!editing) {
            section(tr("Tayyor vazifalar"))
            page.addView(templatesBox)
            gap(12)
        }

        form = Ui.card(this, radiusDp = 20)
        form.addView(text(tr("Vazifa nomi"), 13f, R.color.text_second, 600))
        titleField = field(if (own) tr("Masalan, 20 daqiqa kitob oʻqish") else tr("Masalan, xonani yigʻish"))
        form.addView(titleField)
        form.addView(Ui.gap(this, 10))
        targetBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
        }
        targetLabel = text(tr("Necha marta"), 13f, R.color.text_second, 600)
        targetBox.addView(targetLabel)
        targetField = field("10", "10", Kind.NUMBER, fill = R.color.brand_tint)
        targetBox.addView(targetField)
        targetBox.addView(Ui.gap(this, 10))
        form.addView(targetBox)
        val numbers = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val left = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        left.addView(text(tr("Ball"), 13f, R.color.text_second, 600))
        pointsField = field("10", "10", Kind.NUMBER, fill = R.color.saffron_tint)
        left.addView(pointsField)
        val right = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        right.addView(text(tr("Bonus daqiqa"), 13f, R.color.text_second, 600))
        bonusField = field("15", "15", Kind.NUMBER, fill = R.color.teal_tint)
        right.addView(bonusField)
        numbers.addView(left, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        numbers.addView(View(this), LinearLayout.LayoutParams(Ui.dp(this, 10), 1))
        numbers.addView(right, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        if (!own) {
            form.addView(numbers)
            form.addView(Ui.gap(this, 6))
            form.addView(text(tr("Bonus daqiqa: tasdiqlaganingizda bugungi ekran vaqtiga qoʻshiladi."), 12f, R.color.text_second))
            form.addView(Ui.gap(this, 12))
        }
        form.addView(text(tr("Takrorlanish"), 13f, R.color.text_second, 600))
        form.addView(Ui.gap(this, 6))
        repeatBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        form.addView(repeatBox)
        photo = Switch(this).apply {
            text = tr("Rasm bilan tasdiqlash")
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
        save = Ui.button(this, if (editing) tr("Saqlash") else if (own) tr("Qoʻshish") else tr("Vazifa berish")) { give() }
        page.addView(save)

        task?.let { fill(it) }
        if (!editing && !own) intent.getStringExtra("exercise")?.let { code -> uz.famillyapp.health.Exercises.byCode(code)?.let { useExercise(it) } }
        drawExercises()
        drawRepeat()
        if (editing) {
            gap(16)
            page.addView(text(tr("Vazifani olib tashlash"), 15f, R.color.danger, 600).apply {
                gravity = Gravity.CENTER
                minHeight = Ui.dp(this@TaskActivity, 48)
                Ui.tap(this, 12) { remove() }
            })
            page.addView(text(tr("Olib tashlangan vazifa boshqa chiqmaydi. Berilgan ballar tarixda qoladi."), 12f, R.color.text_second).apply {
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
        exercise = item.optString("exercise")
        if (exercise.isNotEmpty()) {
            targetField.setText(item.optInt("exercise_target").toString())
            showTarget()
        }
    }

    /** The target field instead of the photo switch, for an exercise. */
    private fun showTarget() {
        val chosen = uz.famillyapp.health.Exercises.byCode(exercise)
        targetBox.visibility = if (chosen != null) View.VISIBLE else View.GONE
        photo.visibility = if (chosen != null) View.GONE else View.VISIBLE
        if (chosen != null) targetLabel.text = if (chosen.timed) tr("Necha soniya") else tr("Necha marta")
    }

    private fun drawExercises() {
        if (editing || own) return
        exercisesBox.removeAllViews()
        val all = uz.famillyapp.health.Exercises.all
        for (pair in all.chunked(2)) {
            val buttons = ArrayList<View>()
            for (item in pair) {
                val picked = item.code == exercise
                val button = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    minimumHeight = Ui.dp(this@TaskActivity, 56)
                    setPadding(Ui.dp(this@TaskActivity, 8), Ui.dp(this@TaskActivity, 6), Ui.dp(this@TaskActivity, 10), Ui.dp(this@TaskActivity, 6))
                    background = Ui.rounded(this@TaskActivity, if (picked) R.color.brand else R.color.card, 16)
                    contentDescription = item.name
                }
                button.addView(android.widget.ImageView(this).apply {
                    setImageResource(uz.famillyapp.health.Pictures.of(item.code).first().first)
                    scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
                    if (picked) imageTintList = android.content.res.ColorStateList.valueOf(getColor(R.color.on_brand))
                }, LinearLayout.LayoutParams(Ui.dp(this, 44), Ui.dp(this, 32)))
                button.addView(Ui.label(this, item.name, 14f, if (picked) R.color.on_brand else R.color.text, weight = 600).apply {
                    setPadding(Ui.dp(this@TaskActivity, 8), 0, 0, 0)
                }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                Ui.tap(button, 16, onDark = picked) { if (picked) clearExercise() else useExercise(item) }
                buttons.add(button)
            }
            // Ui.pair: the fifth exercise, alone in its row, keeps its height.
            exercisesBox.addView(Ui.pair(this, buttons[0], buttons.getOrNull(1), 8))
            exercisesBox.addView(Ui.gap(this, 8))
        }
    }

    private fun useExercise(item: uz.famillyapp.health.Exercise) {
        exercise = item.code
        template = ""
        titleField.setText(item.name)
        targetField.setText(item.defaultTarget.toString())
        pointsField.setText("5")
        repeat = "daily" // a morning exercise is every day, unless the parent says otherwise
        photo.isChecked = false
        showTarget()
        drawExercises()
        drawTemplates()
        drawRepeat()
        page.post { (page.parent as? ScrollView)?.smoothScrollTo(0, form.top) }
    }

    private fun clearExercise() {
        exercise = ""
        photo.isChecked = true
        showTarget()
        drawExercises()
    }

    private fun drawRepeat() {
        repeatBox.removeAllViews()
        repeatBox.addView(choices(listOf("once" to tr("Bir marta"), "daily" to tr("Har kuni"), "weekdays" to tr("Du–Ju"), "weekly" to tr("Haftada")), repeat) {
            repeat = it
            drawRepeat()
        })
    }

    /** A ready task's name in the app's language (the server keeps all three), Uzbek when that one is empty. */
    private fun templateTitle(item: JSONObject): String =
        item.optString("title_" + uz.famillyapp.L.lang).ifEmpty { item.optString("title_uz") }

    private fun drawTemplates() {
        templatesBox.removeAllViews()
        val buttons = ArrayList<View>()
        for (i in 0 until templates.length()) {
            val item = templates.getJSONObject(i)
            val picked = item.optString("id") == template
            val button = Ui.label(this, templateTitle(item), 14f, if (picked) R.color.on_brand else R.color.text, weight = 600).apply {
                gravity = Gravity.CENTER_VERTICAL
                minHeight = Ui.dp(this@TaskActivity, 52)
                setPadding(Ui.dp(this@TaskActivity, 12), Ui.dp(this@TaskActivity, 6), Ui.dp(this@TaskActivity, 12), Ui.dp(this@TaskActivity, 6))
                background = Ui.rounded(this@TaskActivity, if (picked) R.color.brand else R.color.card, 16)
            }
            Ui.tap(button, 16, onDark = picked) { useTemplate(item) }
            buttons.add(button)
        }
        for (pair in buttons.chunked(2)) {
            templatesBox.addView(Ui.pair(this, pair[0], pair.getOrNull(1), 8))
            templatesBox.addView(Ui.gap(this, 8))
        }
    }

    private fun useTemplate(item: JSONObject) {
        if (exercise.isNotEmpty()) clearExercise()
        template = item.optString("id")
        titleField.setText(templateTitle(item))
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
            notice(tr("Vazifa nomini yozing yoki tayyor vazifani tanlang"), error = true)
            return
        }
        val points = pointsField.text.toString().toIntOrNull()?.coerceIn(0, 1000) ?: 10
        val bonus = bonusField.text.toString().toIntOrNull()?.coerceIn(0, 240) ?: 15
        val body = JSONObject().put("title", title.take(120)).put("repeat", repeat)
        if (!own) body.put("points", points).put("bonus_minutes", bonus).put("requires_photo", photo.isChecked)
        val chosen = uz.famillyapp.health.Exercises.byCode(exercise)
        if (!own && chosen != null) {
            val limit = if (chosen.timed) 600 else 200
            val target = targetField.text.toString().toIntOrNull()?.coerceIn(1, limit)
            if (target == null) {
                notice(if (chosen.timed) tr("Necha soniya ekanini yozing") else tr("Necha marta ekanini yozing"), error = true)
                return
            }
            body.put("exercise", chosen.code).put("exercise_target", target).put("requires_photo", false)
        }
        if (template.isNotEmpty()) body.put("template", template)
        Ui.busy(save, true, tr("Saqlanmoqda…"))
        val done: (Reply) -> Unit = { reply ->
            Ui.busy(save, false, if (editing) tr("Saqlash") else if (own) tr("Qoʻshish") else tr("Vazifa berish"))
            if (!failed(reply)) {
                finishWith(
                    when {
                        editing -> tr("Saqlandi")
                        own -> tr("Vazifa qoʻshildi. Bajarganingizda belgilang.")
                        else -> tr("Vazifa berildi. Bola telefonida 30 soniya ichida chiqadi.")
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
        confirm(tr("«{0}» olib tashlansinmi?", task?.optString("title")), tr("Olib tashlash")) {
            call("DELETE", "tasks/$id/") { reply -> if (!failed(reply)) finishWith(tr("Vazifa olib tashlandi")) }
        }
    }
}
