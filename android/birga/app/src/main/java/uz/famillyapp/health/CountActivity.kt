package uz.famillyapp.health

import uz.famillyapp.BaseActivity
import uz.famillyapp.R
import uz.famillyapp.Ui

import android.content.Intent
import android.graphics.drawable.GradientDrawable
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import org.json.JSONObject
import uz.famillyapp.parent.Ring
import java.time.Instant
import java.util.UUID

/**
 * Counting one set: a few seconds to put the phone in place, then every repetition (or second,
 * for the plank) on a big ring, with a beep. The set ends by itself at the target, or with
 * "Tugatish"; then it is saved and sent (an exercise task is handed in for the parent to review).
 *
 * With the phone in a pocket the screen is pressed by accident: there the buttons need a long press.
 * A phone without the sensor the exercise needs is counted by hand: a tap on the ring is one time.
 */
class CountActivity : BaseActivity(), SensorEventListener {

    companion object {
        const val EXTRA_TARGET = ExerciseActivity.EXTRA_TARGET
        private const val COUNTDOWN_S = 5
        private const val READY = 0
        private const val COUNTING = 1
        private const val PAUSED = 2
        private const val DONE = 3
    }

    private lateinit var exercise: Exercise
    private var target = 1
    private var who = HealthSync.CHILD
    private var task = ""
    private var points = 0

    private var sensors: SensorManager? = null
    private var sensor: Sensor? = null
    private var manual = false
    private var proximity: ProximityCounter? = null
    private var motion: MotionCounter? = null
    private var handCount = 0

    private var state = READY
    private var countdown = COUNTDOWN_S
    private var activeMs = 0L
    private var resumedAt = 0L
    private var startedAt = ""
    private var tones: ToneGenerator? = null
    private val handler = Handler(Looper.getMainLooper())

    private lateinit var timer: TextView
    private lateinit var ring: Ring
    private lateinit var number: TextView
    private lateinit var of: TextView
    private lateinit var cue: TextView
    private lateinit var hint: TextView
    private lateinit var buttons: LinearLayout
    private lateinit var pause: TextView
    private lateinit var stop: TextView
    private lateinit var result: LinearLayout

    private val ticker = object : Runnable {
        override fun run() {
            tick()
            if (state == READY || state == COUNTING || state == PAUSED) handler.postDelayed(this, if (state == READY) 1_000L else 250L)
        }
    }

    private val pocket get() = exercise.sensing == Sensing.MOTION && !manual

    /** Push-ups: some phones' proximity sensor is not a real one and sees nothing outside calls. A tap on the ring then counts too. */
    private val tappable get() = manual || exercise.sensing == Sensing.PROXIMITY
    private var tapped = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        exercise = Exercises.byCode(intent.getStringExtra(ExerciseActivity.EXTRA_CODE).orEmpty()) ?: run {
            finish()
            return
        }
        target = intent.getIntExtra(EXTRA_TARGET, exercise.defaultTarget).coerceAtLeast(1)
        who = intent.getStringExtra(ExerciseActivity.EXTRA_WHO) ?: HealthSync.CHILD
        task = intent.getStringExtra(ExerciseActivity.EXTRA_TASK).orEmpty()
        points = intent.getIntExtra(ExerciseActivity.EXTRA_POINTS, 0)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        sensors = getSystemService(SensorManager::class.java)
        sensor = when (exercise.sensing) {
            Sensing.PROXIMITY -> sensors?.getDefaultSensor(Sensor.TYPE_PROXIMITY)
            Sensing.MOTION -> sensors?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
            Sensing.TIMER -> null
        }
        manual = exercise.sensing != Sensing.TIMER && sensor == null
        when {
            manual -> Unit
            exercise.sensing == Sensing.PROXIMITY -> proximity = ProximityCounter()
            exercise.sensing == Sensing.MOTION -> motion = MotionCounter(exercise.high, exercise.low, exercise.minGapMs, exercise.peaksPerRep)
            else -> Unit
        }
        tones = try {
            ToneGenerator(AudioManager.STREAM_MUSIC, 80)
        } catch (e: Exception) {
            null
        }
        build()
        handler.postDelayed(ticker, 1_000L)
    }

    override fun onDestroy() {
        handler.removeCallbacks(ticker)
        sensors?.unregisterListener(this)
        tones?.release()
        tones = null
        super.onDestroy()
    }

    // --- The screen ------------------------------------------------------------------------------

    private fun translucent(radius: Int): GradientDrawable = GradientDrawable().apply {
        cornerRadius = Ui.dp(this@CountActivity, radius).toFloat()
        setColor(0x29FFFFFF)
    }

    private fun build() {
        val page = Ui.page(this)
        (page.parent as? View)?.setBackgroundColor(getColor(R.color.brand))
        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        head.addView(Ui.label(this, exercise.name, 20f, R.color.on_brand, heading = true), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        timer = Ui.label(this, "00:00", 16f, R.color.on_brand, weight = 600).apply {
            background = translucent(12)
            setPadding(Ui.dp(this@CountActivity, 12), Ui.dp(this@CountActivity, 6), Ui.dp(this@CountActivity, 12), Ui.dp(this@CountActivity, 6))
        }
        head.addView(timer)
        page.addView(head)
        page.addView(Ui.gap(this, 28))

        val box = FrameLayout(this)
        ring = Ring(this).apply {
            trackColor = 0x29FFFFFF
            arcColor = getColor(R.color.saffron)
            strokePx = Ui.dp(this@CountActivity, 16).toFloat()
        }
        box.addView(ring, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        val inside = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
        }
        number = Ui.label(this, "", 88f, R.color.on_brand, heading = true).apply { gravity = Gravity.CENTER }
        of = Ui.label(this, "", 18f, R.color.on_brand, weight = 600).apply { gravity = Gravity.CENTER }
        inside.addView(number)
        inside.addView(of)
        box.addView(inside, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        if (tappable) {
            Ui.tap(box, 130, onDark = true) { countByHand() }
            box.contentDescription = "Bir marta qoʻshish"
        }
        page.addView(box, LinearLayout.LayoutParams(Ui.dp(this, 260), Ui.dp(this, 260)).apply { gravity = Gravity.CENTER_HORIZONTAL })
        page.addView(Ui.gap(this, 22))
        cue = Ui.label(this, "", 24f, R.color.on_brand, heading = true).apply {
            gravity = Gravity.CENTER
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }
        page.addView(cue)
        page.addView(Ui.gap(this, 8))
        hint = Ui.label(this, "", 15f, R.color.on_brand).apply { gravity = Gravity.CENTER }
        page.addView(hint)
        page.addView(Ui.gap(this, 28))

        buttons = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        pause = Ui.label(this, "Pauza", 16f, R.color.on_brand, weight = 700).apply {
            gravity = Gravity.CENTER
            minHeight = Ui.dp(this@CountActivity, 56)
            background = translucent(16)
        }
        stop = Ui.label(this, "Tugatish", 16f, R.color.brand, weight = 700).apply {
            gravity = Gravity.CENTER
            minHeight = Ui.dp(this@CountActivity, 56)
            background = Ui.rounded(this@CountActivity, R.color.on_brand, 16)
        }
        press(pause, onDark = true) { togglePause() }
        press(stop, onDark = false) { finishSet() }
        buttons.addView(pause, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        buttons.addView(View(this), LinearLayout.LayoutParams(Ui.dp(this, 10), 1))
        buttons.addView(stop, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        page.addView(buttons)

        result = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
        }
        page.addView(result)
        draw()
    }

    /** A tap, or with the phone in a pocket a long press (a tap only says so). */
    private fun press(view: TextView, onDark: Boolean, action: () -> Unit) {
        if (!pocket) {
            Ui.tap(view, 16, onDark) { action() }
            return
        }
        Ui.tap(view, 16, onDark) { Toast.makeText(this, "Choʻntakdan tasodifan bosilmasin: tugmani bosib turing", Toast.LENGTH_SHORT).show() }
        view.setOnLongClickListener {
            action()
            true
        }
    }

    private fun achieved(): Int = when {
        exercise.timed -> seconds()
        manual -> handCount
        proximity != null -> (proximity?.count ?: 0) + handCount
        else -> motion?.count ?: 0
    }

    private fun seconds(): Int {
        val now = if (state == COUNTING) SystemClock.elapsedRealtime() - resumedAt else 0L
        return ((activeMs + now) / 1000L).toInt()
    }

    private fun draw() {
        timer.text = Format.clock(seconds())
        if (state == READY) {
            number.text = countdown.toString()
            of.text = "soniyadan keyin"
            ring.fraction = 0f
            cue.text = "Tayyorlaning"
            hint.text = exercise.phone
            pause.visibility = View.INVISIBLE
            return
        }
        pause.visibility = View.VISIBLE
        val done = achieved()
        number.text = done.toString()
        of.text = "$target ${if (exercise.timed) "soniyadan" else "dan"}"
        ring.fraction = done / target.toFloat()
        pause.text = if (state == PAUSED) "Davom etish" else "Pauza"
        cue.text = when {
            state == PAUSED -> "Pauza"
            manual -> "Har safar doirani bosing"
            exercise.timed -> "Ushlab turing"
            proximity != null -> if (proximity?.near == true) "Yuqoriga chiqing" else "Pastga tushing"
            else -> "Davom eting"
        }
        hint.text = when {
            manual -> "Bu telefonda kerakli sensor yoʻq, shuning uchun qoʻlda sanaymiz."
            exercise.timed -> "Telefon vaqtni sanaydi. Maqsadga yetganda oʻzi toʻxtaydi."
            proximity != null && achieved() == 0 && seconds() >= 12 -> "Sanamayaptimi? Telefon sensori sezmasa, har safar doirani bosing."
            proximity != null -> "Har safar koʻkragingiz telefonga yaqinlashganda bir marta sanaladi."
            else -> "Telefon choʻntakda. Toʻxtatish uchun tugmani bosib turing."
        }
    }

    // --- Counting --------------------------------------------------------------------------------

    private fun tick() {
        if (state == READY) {
            countdown--
            if (countdown <= 0) begin() else beep(ToneGenerator.TONE_PROP_BEEP, 80)
        }
        if (state == COUNTING && exercise.timed && seconds() >= target) {
            finishSet()
            return
        }
        if (state != DONE) draw()
    }

    private fun begin() {
        state = COUNTING
        startedAt = Instant.now().toString()
        resumedAt = SystemClock.elapsedRealtime()
        beep(ToneGenerator.TONE_PROP_ACK, 300)
        sensor?.let { sensors?.registerListener(this, it, if (exercise.sensing == Sensing.MOTION) SensorManager.SENSOR_DELAY_GAME else SensorManager.SENSOR_DELAY_NORMAL) }
    }

    private fun togglePause() {
        when (state) {
            COUNTING -> {
                activeMs += SystemClock.elapsedRealtime() - resumedAt
                state = PAUSED
            }
            PAUSED -> {
                resumedAt = SystemClock.elapsedRealtime()
                state = COUNTING
            }
        }
        draw()
    }

    override fun onSensorChanged(event: SensorEvent) {
        if (state != COUNTING) return
        val time = event.timestamp / 1_000_000L
        val counted = when {
            proximity != null -> {
                val range = sensor?.maximumRange ?: 5f
                val before = proximity?.near
                val made = proximity?.feed(event.values[0] < minOf(4f, range), time) == true
                if (before != proximity?.near) draw()
                made
            }
            else -> motion?.feed(event.values[0], event.values[1], event.values[2], time) == true
        }
        if (counted) repetition()
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

    private fun countByHand() {
        if (state != COUNTING) return
        handCount++
        tapped = true
        repetition()
    }

    private fun repetition() {
        if (achieved() >= target) {
            finishSet()
            return
        }
        beep(ToneGenerator.TONE_PROP_BEEP, 100)
        draw()
    }

    private fun beep(tone: Int, ms: Int) {
        try {
            tones?.startTone(tone, ms)
        } catch (e: Exception) {
            // No sound: the numbers on the screen are enough.
        }
    }

    // --- The end of the set ------------------------------------------------------------------------

    private fun finishSet() {
        if (state == DONE) return
        if (state == READY) {
            finish()
            return
        }
        if (state == COUNTING) activeMs += SystemClock.elapsedRealtime() - resumedAt
        state = DONE
        sensors?.unregisterListener(this)
        handler.removeCallbacks(ticker)
        val done = achieved()
        val seconds = (activeMs / 1000L).toInt()
        if (done <= 0) {
            finish()
            return
        }
        val reached = done >= target
        beep(if (reached) ToneGenerator.TONE_CDMA_CONFIRM else ToneGenerator.TONE_PROP_ACK, 600)
        val body = JSONObject()
            .put("client_id", UUID.randomUUID().toString())
            .put("kind", exercise.code)
            .put("method", if (manual || tapped) "manual" else "sensor")
            .put("date", Steps.day())
            .put("started_at", startedAt)
            .put("count", if (exercise.timed) 0 else done)
            .put("seconds", seconds)
        if (task.isNotEmpty()) body.put("task", task)

        number.text = done.toString()
        of.text = exercise.unit + " · " + Format.clock(seconds)
        ring.fraction = done / target.toFloat()
        cue.text = if (reached) "Barakalla!" else "Yaxshi urinish"
        hint.text = "Yuborilmoqda…"
        buttons.visibility = View.GONE
        showButtons()
        HealthSync.saveWorkout(this, who, body) { problem -> runOnUiThread { if (!isFinishing) hint.text = said(problem, reached) } }
    }

    /** What the server's answer means for the child (or adult), in one line. */
    private fun said(problem: String?, reached: Boolean): String = when {
        problem == null -> "Saqlandi. Internet paydo boʻlganda yuboriladi."
        task.isEmpty() -> "Saqlandi."
        problem.isEmpty() -> "Ota-onangga yuborildi: tasdiqlasa" + (if (points > 0) " +$points ball." else " ball olasan.")
        problem == "target_not_reached" || !reached -> "Maqsadga $target ${exercise.unit} kerak edi. Yana urinib koʻr!"
        problem == "already_approved" -> "Bu mashq bugun tasdiqlangan. Barakalla!"
        problem == "task_not_due" -> "Bu mashq bugun uchun emas. Natija saqlandi."
        else -> "Natija saqlandi."
    }

    private fun showButtons() {
        result.removeAllViews()
        result.visibility = View.VISIBLE
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val again = Ui.label(this, "Yana bir marta", 16f, R.color.on_brand, weight = 700).apply {
            gravity = Gravity.CENTER
            minHeight = Ui.dp(this@CountActivity, 56)
            background = translucent(16)
        }
        Ui.tap(again, 16, onDark = true) {
            startActivity(Intent(this, CountActivity::class.java).putExtras(intent))
            finish()
        }
        val ready = Ui.label(this, "Tayyor", 16f, R.color.brand, weight = 700).apply {
            gravity = Gravity.CENTER
            minHeight = Ui.dp(this@CountActivity, 56)
            background = Ui.rounded(this@CountActivity, R.color.on_brand, 16)
        }
        Ui.tap(ready, 16) { finish() }
        row.addView(again, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(View(this), LinearLayout.LayoutParams(Ui.dp(this, 10), 1))
        row.addView(ready, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        result.addView(row)
    }
}
