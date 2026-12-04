package uz.famillyapp.health

import uz.famillyapp.BaseActivity
import uz.famillyapp.R
import uz.famillyapp.Ui

import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/**
 * One exercise before it starts: two pictures of the move, how it is done step by step, the
 * mistake to avoid, where the phone goes, how it is counted and the target. "Boshlash" opens the
 * counting screen. A task's target is the parent's; for one's own practice it can be changed.
 */
class ExerciseActivity : BaseActivity() {

    companion object {
        const val EXTRA_CODE = "code"
        const val EXTRA_TARGET = "target"
        const val EXTRA_WHO = "who"
        const val EXTRA_TASK = "task"
        const val EXTRA_TITLE = "title"
        const val EXTRA_POINTS = "points"
    }

    private lateinit var exercise: Exercise
    private var target = 0
    private lateinit var targetView: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        exercise = Exercises.byCode(intent.getStringExtra(EXTRA_CODE).orEmpty()) ?: run {
            finish()
            return
        }
        val task = intent.getStringExtra(EXTRA_TASK).orEmpty()
        target = intent.getIntExtra(EXTRA_TARGET, exercise.defaultTarget).coerceAtLeast(1)
        val page = Ui.page(this)

        // --- The title ---
        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val back = ImageView(this).apply {
            setImageResource(R.drawable.ic_back)
            scaleType = ImageView.ScaleType.CENTER
            background = Ui.rounded(this@ExerciseActivity, R.color.card, 22)
            contentDescription = "Orqaga"
        }
        Ui.tap(back, 22) { finish() }
        head.addView(back, LinearLayout.LayoutParams(Ui.dp(this, 44), Ui.dp(this, 44)))
        head.addView(View(this), LinearLayout.LayoutParams(Ui.dp(this, 12), 1))
        val title = intent.getStringExtra(EXTRA_TITLE).orEmpty().ifEmpty { exercise.name }
        head.addView(Ui.label(this, title, 22f, heading = true), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        page.addView(head)
        page.addView(Ui.gap(this, 16))

        // --- The move in pictures ---
        val pictures = Ui.card(this, radiusDp = 28)
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        for ((index, picture) in Pictures.of(exercise.code).withIndex()) {
            val figure = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                background = Ui.rounded(this@ExerciseActivity, R.color.brand_tint, 18)
                setPadding(Ui.dp(this@ExerciseActivity, 8), Ui.dp(this@ExerciseActivity, 14), Ui.dp(this@ExerciseActivity, 8), Ui.dp(this@ExerciseActivity, 10))
            }
            figure.addView(ImageView(this).apply {
                setImageResource(picture.first)
                scaleType = ImageView.ScaleType.FIT_CENTER
                contentDescription = picture.second
            }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 92)))
            figure.addView(Ui.label(this, "${index + 1}. ${picture.second}", 13f, R.color.brand, weight = 700).apply {
                gravity = Gravity.CENTER
                setPadding(0, Ui.dp(this@ExerciseActivity, 6), 0, 0)
            })
            row.addView(figure, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                if (index > 0) leftMargin = Ui.dp(this@ExerciseActivity, 10)
            })
        }
        pictures.addView(row)
        page.addView(pictures)
        page.addView(Ui.gap(this, 12))

        // --- How it is done ---
        val how = Ui.card(this, radiusDp = 28)
        how.addView(Ui.label(this, "Qanday qilinadi", 17f, heading = true))
        for ((index, step) in exercise.steps.withIndex()) {
            how.addView(Ui.gap(this, 12))
            val line = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            line.addView(Ui.label(this, "${index + 1}", 14f, R.color.brand, weight = 700).apply {
                gravity = Gravity.CENTER
                background = Ui.rounded(this@ExerciseActivity, R.color.brand_tint, 14)
            }, LinearLayout.LayoutParams(Ui.dp(this, 28), Ui.dp(this, 28)))
            line.addView(Ui.label(this, step, 15f).apply { setPadding(Ui.dp(this@ExerciseActivity, 12), Ui.dp(this@ExerciseActivity, 3), 0, 0) },
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            how.addView(line)
        }
        page.addView(how)
        page.addView(Ui.gap(this, 12))

        val mistake = Ui.card(this, R.color.saffron_tint)
        mistake.addView(Ui.label(this, "Koʻp uchraydigan xato", 15f, weight = 700))
        mistake.addView(Ui.gap(this, 4))
        mistake.addView(Ui.label(this, exercise.mistake, 14f))
        mistake.addView(Ui.gap(this, 6))
        mistake.addView(Ui.label(this, "Biror joyingiz ogʻrisa, toʻxtang.", 14f, R.color.text_second))
        page.addView(mistake)
        page.addView(Ui.gap(this, 12))

        // --- How it is counted ---
        val counted = Ui.card(this, radiusDp = 28)
        counted.addView(Ui.label(this, "Qanday sanaladi", 15f, weight = 700))
        counted.addView(Ui.gap(this, 8))
        counted.addView(method("Telefon bilan", exercise.phone, chosen = true))
        counted.addView(Ui.gap(this, 8))
        counted.addView(method("Kamera bilan (AI)", "Telefonni 2 metr narida qoʻyasiz, toʻgʻri bajarishni ham tekshiradi. Keyingi versiyada.", chosen = false))
        page.addView(counted)
        page.addView(Ui.gap(this, 14))

        // --- The target ---
        val goal = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        targetView = Ui.label(this, "", 16f, weight = 600)
        goal.addView(targetView, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        if (task.isEmpty()) {
            val step = if (exercise.timed) 10 else 5
            goal.addView(small("–") { setTarget(target - step) })
            goal.addView(View(this), LinearLayout.LayoutParams(Ui.dp(this, 8), 1))
            goal.addView(small("+") { setTarget(target + step) })
        }
        page.addView(goal)
        setTarget(target)
        page.addView(Ui.gap(this, 12))
        page.addView(Ui.button(this, "Boshlash") {
            startActivity(
                Intent(this, CountActivity::class.java)
                    .putExtras(intent)
                    .putExtra(CountActivity.EXTRA_TARGET, target),
            )
            finish()
        })
    }

    private fun setTarget(value: Int) {
        target = value.coerceIn(if (exercise.timed) 10 else 1, if (exercise.timed) 600 else 200)
        val points = intent.getIntExtra(EXTRA_POINTS, 0)
        targetView.text = "Maqsad: $target ${exercise.unit}" + if (points > 0) " · +$points ball" else ""
    }

    private fun small(text: String, onTap: () -> Unit): View = Ui.label(this, text, 22f, R.color.brand, weight = 700).apply {
        gravity = Gravity.CENTER
        background = Ui.rounded(this@ExerciseActivity, R.color.brand_tint, 16)
        contentDescription = if (text == "+") "Koʻpaytirish" else "Kamaytirish"
        layoutParams = LinearLayout.LayoutParams(Ui.dp(this@ExerciseActivity, 52), Ui.dp(this@ExerciseActivity, 48))
        Ui.tap(this, 16) { onTap() }
    }

    /** One way of counting; the camera is shown but not chosen until it comes (0.8). */
    private fun method(name: String, line: String, chosen: Boolean): View {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.rounded(this@ExerciseActivity, if (chosen) R.color.brand_tint else R.color.bg, 16)
            setPadding(Ui.dp(this@ExerciseActivity, 14), Ui.dp(this@ExerciseActivity, 10), Ui.dp(this@ExerciseActivity, 14), Ui.dp(this@ExerciseActivity, 10))
            alpha = if (chosen) 1f else 0.6f
            contentDescription = "$name. $line" + if (chosen) ". Tanlangan" else ""
        }
        box.addView(Ui.label(this, name, 15f, if (chosen) R.color.brand else R.color.text, weight = 700))
        box.addView(Ui.label(this, line, 13f, R.color.text_second))
        return box
    }
}
