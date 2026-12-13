package uz.famillyapp.parent

import uz.famillyapp.tr

import uz.famillyapp.R
import uz.famillyapp.Ui

import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import org.json.JSONObject

/**
 * Shaxsiy maʼlumotlar: the adult's name, the colour of their letter avatar and their daily steps
 * goal. The phone number is the sign-in itself and cannot be changed here.
 */
class AccountActivity : Screen() {
    private var color = 0
    private var goal = 8000
    private var letter = "?"
    private lateinit var nameField: EditText
    private lateinit var picture: LinearLayout
    private lateinit var dots: LinearLayout
    private lateinit var goalView: TextView
    private lateinit var weightField: EditText
    private lateinit var heightField: EditText
    private lateinit var save: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        loading(tr("Shaxsiy maʼlumotlar"))
        load()
    }

    private fun load() {
        call("GET", "me/") { reply ->
            val me = reply.obj
            if (!reply.ok || me == null) return@call trouble(tr("Shaxsiy maʼlumotlar"), reply) { load() }
            draw(me)
        }
    }

    private fun draw(me: JSONObject) {
        clear()
        title(tr("Shaxsiy maʼlumotlar"))
        color = me.optInt("avatar")
        goal = me.optInt("steps_goal", 8000)
        letter = me.optString("full_name").trim().ifEmpty { "?" }

        // --- The avatar and its colour ---
        val look = Ui.card(this, radiusDp = 20)
        look.gravity = Gravity.CENTER_HORIZONTAL
        picture = LinearLayout(this).apply { gravity = Gravity.CENTER }
        look.addView(picture)
        look.addView(Ui.gap(this, 12))
        look.addView(text(tr("Belgi rangi"), 14f, R.color.text_second).apply { gravity = Gravity.CENTER })
        look.addView(Ui.gap(this, 10))
        dots = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        look.addView(dots)
        page.addView(look)
        drawColors()
        gap(12)

        // --- Name and phone ---
        val form = Ui.card(this)
        form.addView(text(tr("Ism"), 14f, R.color.text_second, 600))
        form.addView(Ui.gap(this, 6))
        nameField = field(tr("Ismingiz"), me.optString("full_name"), Kind.NAME)
        form.addView(nameField)
        form.addView(Ui.gap(this, 16))
        form.addView(text(tr("Telefon raqami"), 14f, R.color.text_second, 600))
        form.addView(Ui.gap(this, 6))
        val number = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            isBaselineAligned = false
            minimumHeight = Ui.dp(this@AccountActivity, 52)
            background = Ui.rounded(this@AccountActivity, R.color.bg, 14)
            setPadding(Ui.dp(this@AccountActivity, 14), 0, Ui.dp(this@AccountActivity, 14), 0)
        }
        number.addView(text(phone(me.optString("phone")), 17f, R.color.text_second, 500), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        number.addView(ImageView(this).apply {
            setImageResource(R.drawable.ic_lock)
            imageTintList = android.content.res.ColorStateList.valueOf(getColor(R.color.text_second))
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }, LinearLayout.LayoutParams(Ui.dp(this, 18), Ui.dp(this, 18)))
        form.addView(number)
        form.addView(Ui.gap(this, 6))
        form.addView(text(tr("Raqam hisobga kirish uchun ishlatiladi. Almashtirish uchun «Yordam va fikr» orqali yozing."), 13f, R.color.text_second))
        page.addView(form)
        gap(12)

        // --- The steps goal ---
        val steps = Ui.card(this)
        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            isBaselineAligned = false
        }
        head.addView(iconBox(R.drawable.ic_walk, R.color.teal_tint))
        val words = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        words.addView(text(tr("Kunlik qadam maqsadi"), 16f, weight = 600))
        words.addView(text(tr("Sogʻlom hayot boʻlimida"), 13f, R.color.text_second))
        head.addView(words, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { leftMargin = Ui.dp(this@AccountActivity, 12) })
        steps.addView(head)
        steps.addView(Ui.gap(this, 14))
        val counter = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            isBaselineAligned = false
        }
        goalView = Ui.label(this, "", 24f, heading = true).apply { gravity = Gravity.CENTER }
        counter.addView(step("−", tr("Kamaytirish")) { changeGoal(-STEP) })
        counter.addView(goalView, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        counter.addView(step("+", tr("Koʻpaytirish")) { changeGoal(STEP) })
        steps.addView(counter)
        page.addView(steps)
        changeGoal(0)
        gap(12)

        // --- Weight and height: only for the calories and the metres walked (0.10) ---
        val body = Ui.card(this)
        body.addView(text(tr("Vazn va boʻy"), 16f, weight = 600))
        body.addView(text(tr("Faqat sarflangan kaloriya va yurilgan masofani hisoblash uchun. Boʻsh qolsa, oʻrtacha olinadi."), 13f, R.color.text_second))
        body.addView(Ui.gap(this, 12))
        fun known(key: String) = if (me.isNull(key)) "" else me.optInt(key).toString()
        weightField = field(tr("Vazn, kg"), known("weight_kg"), Kind.NUMBER)
        heightField = field(tr("Boʻy, sm"), known("height_cm"), Kind.NUMBER)
        fun column(label: String, input: EditText): LinearLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(text(label, 14f, R.color.text_second, 600))
            addView(Ui.gap(this@AccountActivity, 6))
            addView(input)
        }
        body.addView(Ui.pair(this, column(tr("Vazn, kg"), weightField), column(tr("Boʻy, sm"), heightField), 10))
        page.addView(body)
        gap(16)

        save = Ui.button(this, tr("Saqlash")) { submit() }
        page.addView(save)
    }

    private fun drawColors() {
        picture.removeAllViews()
        picture.addView(avatar(letter, Ui.avatarColor(color), 88))
        dots.removeAllViews()
        for (index in Ui.AVATAR_COLORS.indices) {
            val picked = index == color
            val dot = View(this).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(getColor(Ui.AVATAR_COLORS[index]))
                    // The chosen colour has a brand ring; the others a hairline, so a pale colour shows on the card.
                    setStroke(Ui.dp(this@AccountActivity, if (picked) 3 else 1), getColor(if (picked) R.color.brand else R.color.line))
                }
                contentDescription = "${index + 1}-rang" + if (picked) tr(", tanlangan") else ""
            }
            Ui.tap(dot, 22) {
                color = index
                drawColors()
            }
            dots.addView(dot, LinearLayout.LayoutParams(Ui.dp(this, 44), Ui.dp(this, 44)).apply {
                leftMargin = Ui.dp(this@AccountActivity, 5)
                rightMargin = Ui.dp(this@AccountActivity, 5)
            })
        }
    }

    private fun step(sign: String, what: String, onTap: () -> Unit): TextView =
        Ui.label(this, sign, 24f, R.color.brand_text, 600).apply {
            gravity = Gravity.CENTER
            background = Ui.rounded(this@AccountActivity, R.color.brand_tint, 14)
            contentDescription = what
            layoutParams = LinearLayout.LayoutParams(Ui.dp(this@AccountActivity, 52), Ui.dp(this@AccountActivity, 52))
            Ui.tap(this, 14) { onTap() }
        }

    private fun changeGoal(by: Int) {
        goal = (goal + by).coerceIn(MIN_GOAL, MAX_GOAL)
        goalView.text = String.format(java.util.Locale.US, "%,d", goal).replace(',', ' ')
    }

    private fun submit() {
        val name = nameField.text.toString().trim()
        if (name.isEmpty()) {
            notice(tr("Ismingizni yozing."), error = true)
            return
        }
        val weightText = weightField.text.toString().trim()
        val heightText = heightField.text.toString().trim()
        val weight = weightText.toIntOrNull()
        val height = heightText.toIntOrNull()
        if (weightText.isNotEmpty() && (weight == null || weight !in 20..300)) {
            notice(tr("Vazn 20 dan 300 kg gacha boʻlsin."), error = true)
            return
        }
        if (heightText.isNotEmpty() && (height == null || height !in 100..250)) {
            notice(tr("Boʻy 100 dan 250 sm gacha boʻlsin."), error = true)
            return
        }
        Ui.busy(save, true, tr("Saqlanmoqda…"))
        val body = JSONObject().put("full_name", name.take(120)).put("avatar", color).put("steps_goal", goal)
            .put("weight_kg", weight ?: JSONObject.NULL).put("height_cm", height ?: JSONObject.NULL)
        call("PATCH", "me/", body) { reply ->
            Ui.busy(save, false, tr("Saqlash"))
            if (failed(reply)) return@call
            finishWith(tr("Saqlandi"))
        }
    }

    private companion object {
        const val STEP = 500
        const val MIN_GOAL = 500
        const val MAX_GOAL = 50_000
    }
}
