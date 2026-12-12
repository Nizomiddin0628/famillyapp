package uz.famillyapp.health

import uz.famillyapp.tr

import uz.famillyapp.BaseActivity
import uz.famillyapp.R
import uz.famillyapp.Ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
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
        private const val ASK_CAMERA = 51
    }

    private lateinit var exercise: Exercise
    private var target = 0
    private lateinit var targetView: TextView
    private lateinit var methods: LinearLayout

    /**
     * Count with the camera: the usual way (0.9.3). Without a camera, or when its permission is
     * refused, the phone's own sensors count instead; that choice is kept for the exercise.
     */
    private var camera = true
    private val hasCamera by lazy { packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY) }
    private fun prefs() = getSharedPreferences("health", Context.MODE_PRIVATE)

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
            background = Ui.rounded(this@ExerciseActivity, R.color.card, 16)
            contentDescription = tr("Orqaga")
        }
        Ui.tap(back, 16) { finish() }
        head.addView(back, LinearLayout.LayoutParams(Ui.dp(this, 44), Ui.dp(this, 44)))
        head.addView(View(this), LinearLayout.LayoutParams(Ui.dp(this, 12), 1))
        val title = intent.getStringExtra(EXTRA_TITLE).orEmpty().ifEmpty { exercise.name }
        head.addView(Ui.label(this, title, 22f, heading = true), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        page.addView(head)
        page.addView(Ui.gap(this, 16))

        // --- The move in pictures ---
        val pictures = Ui.card(this, radiusDp = 20)
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        for ((index, picture) in Pictures.of(exercise.code).withIndex()) {
            val figure = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                background = Ui.rounded(this@ExerciseActivity, R.color.brand_tint, 14)
                setPadding(Ui.dp(this@ExerciseActivity, 8), Ui.dp(this@ExerciseActivity, 14), Ui.dp(this@ExerciseActivity, 8), Ui.dp(this@ExerciseActivity, 10))
            }
            figure.addView(ImageView(this).apply {
                setImageResource(picture.first)
                scaleType = ImageView.ScaleType.FIT_CENTER
                contentDescription = picture.second
            }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 92)))
            figure.addView(Ui.label(this, "${index + 1}. ${picture.second}", 13f, R.color.brand_text, weight = 700).apply {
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
        val how = Ui.card(this, radiusDp = 20)
        how.addView(Ui.label(this, tr("Qanday qilinadi"), 17f, heading = true))
        for ((index, step) in exercise.steps.withIndex()) {
            how.addView(Ui.gap(this, 12))
            val line = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            line.addView(Ui.label(this, "${index + 1}", 14f, R.color.brand_text, weight = 700).apply {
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
        mistake.addView(Ui.label(this, tr("Koʻp uchraydigan xato"), 15f, weight = 700))
        mistake.addView(Ui.gap(this, 4))
        mistake.addView(Ui.label(this, exercise.mistake, 14f))
        mistake.addView(Ui.gap(this, 6))
        mistake.addView(Ui.label(this, tr("Biror joyingiz ogʻrisa, toʻxtang."), 14f, R.color.text_second))
        page.addView(mistake)
        page.addView(Ui.gap(this, 12))

        // --- How it is counted ---
        // A new key: the camera is the default for everyone, also where 0.9 kept "no camera".
        camera = hasCamera && prefs().getBoolean("count_camera_${exercise.code}", true)
        val counted = Ui.card(this, radiusDp = 20)
        counted.addView(Ui.label(this, tr("Qanday sanaladi"), 15f, weight = 700))
        counted.addView(Ui.gap(this, 2))
        counted.addView(Ui.label(this, tr("Telefonni qoʻying, «Boshlash» ni bosing va kameradan 2–3 metr uzoqlashing."), 13f, R.color.text_second))
        counted.addView(Ui.gap(this, 8))
        methods = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        counted.addView(methods)
        drawMethods()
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
        page.addView(Ui.button(this, tr("Boshlash")) { start() })
    }

    private fun start() {
        if (camera && checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.CAMERA), ASK_CAMERA)
            return
        }
        val screen = when {
            !camera -> CountActivity::class.java
            exercise.cameraWide -> CameraCountWideActivity::class.java
            else -> CameraCountActivity::class.java
        }
        startActivity(Intent(this, screen).putExtras(intent).putExtra(CountActivity.EXTRA_TARGET, target))
        finish()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != ASK_CAMERA) return
        if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) {
            start()
        } else {
            // No camera: the phone counts as before.
            pick(false)
            android.widget.Toast.makeText(this, tr("Kamera ruxsati berilmadi: kamerasiz sanaymiz"), android.widget.Toast.LENGTH_LONG).show()
        }
    }

    private fun pick(withCamera: Boolean) {
        camera = withCamera && hasCamera
        prefs().edit().putBoolean("count_camera_${exercise.code}", camera).apply()
        drawMethods()
    }

    private fun drawMethods() {
        methods.removeAllViews()
        val line = if (hasCamera) {
            exercise.camera + tr(" Kamera har takrorlashni koʻrib sanaydi va toʻgʻri bajarishni tekshiradi; video hech qayerga yuborilmaydi va saqlanmaydi.")
        } else {
            tr("Bu telefonda kamera topilmadi.")
        }
        methods.addView(method(tr("Kamera bilan (AI)"), line, chosen = camera, enabled = hasCamera) { pick(true) })
        methods.addView(Ui.gap(this, 8))
        val without = when (exercise.sensing) {
            Sensing.TIMER -> tr("Kamerasiz: vaqtni telefon sanaydi")
            Sensing.TAP -> tr("Kamerasiz: ekranga bosib sanaysiz")
            else -> tr("Kamerasiz: telefon sensori")
        }
        methods.addView(method(without, exercise.phone + tr(" Kamera ishlamasa."), chosen = !camera, enabled = true) { pick(false) })
    }

    private fun setTarget(value: Int) {
        target = value.coerceIn(if (exercise.timed) 10 else 1, if (exercise.timed) 600 else 200)
        val points = intent.getIntExtra(EXTRA_POINTS, 0)
        targetView.text = tr("Maqsad: {0} {1}", target, exercise.unit) + if (points > 0) tr(" · +{0} ball", points) else ""
    }

    private fun small(text: String, onTap: () -> Unit): View = Ui.label(this, text, 22f, R.color.brand_text, weight = 700).apply {
        gravity = Gravity.CENTER
        background = Ui.rounded(this@ExerciseActivity, R.color.brand_tint, 16)
        contentDescription = if (text == "+") tr("Koʻpaytirish") else tr("Kamaytirish")
        layoutParams = LinearLayout.LayoutParams(Ui.dp(this@ExerciseActivity, 52), Ui.dp(this@ExerciseActivity, 48))
        Ui.tap(this, 16) { onTap() }
    }

    /** One way of counting: the chosen one in the brand tint with a mark; a tap chooses it. */
    private fun method(name: String, line: String, chosen: Boolean, enabled: Boolean, onPick: () -> Unit): View {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = Ui.rounded(this@ExerciseActivity, if (chosen) R.color.brand_tint else R.color.bg, 16)
            setPadding(Ui.dp(this@ExerciseActivity, 14), Ui.dp(this@ExerciseActivity, 10), Ui.dp(this@ExerciseActivity, 12), Ui.dp(this@ExerciseActivity, 10))
            alpha = if (enabled) 1f else 0.55f
            contentDescription = "$name. $line" + if (chosen) tr(". Tanlangan") else ""
        }
        val words = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        words.addView(Ui.label(this, name, 15f, if (chosen) R.color.brand_text else R.color.text, weight = 700))
        words.addView(Ui.label(this, line, 13f, R.color.text_second))
        box.addView(words, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        val mark = View(this).apply {
            background = android.graphics.drawable.GradientDrawable().apply {
                shape = android.graphics.drawable.GradientDrawable.OVAL
                if (chosen) {
                    setColor(getColor(R.color.card))
                    setStroke(Ui.dp(this@ExerciseActivity, 6), getColor(R.color.brand))
                } else {
                    setColor(android.graphics.Color.TRANSPARENT)
                    setStroke(Ui.dp(this@ExerciseActivity, 2), getColor(R.color.text_second))
                }
            }
        }
        box.addView(mark, LinearLayout.LayoutParams(Ui.dp(this, 22), Ui.dp(this, 22)).apply { leftMargin = Ui.dp(this@ExerciseActivity, 10) })
        if (enabled) Ui.tap(box, 16) { onPick() }
        return box
    }
}
