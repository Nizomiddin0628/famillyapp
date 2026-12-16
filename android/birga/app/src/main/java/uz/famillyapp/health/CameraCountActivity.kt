package uz.famillyapp.health

import uz.famillyapp.tr

import uz.famillyapp.BaseActivity
import uz.famillyapp.R
import uz.famillyapp.Ui
import uz.famillyapp.lib.PoseKit

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.GradientDrawable
import android.media.AudioManager
import android.media.Image
import android.media.ToneGenerator
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.time.Instant

/**
 * Counting one set with the camera: the phone stands 2–3 metres away, the model finds the body's
 * joints in each picture (on the phone itself, nothing is saved or sent) and PoseCounter turns
 * them into repetitions, seconds held and advice on the form. The screen shows the skeleton over
 * a dim picture, the count, what to do now and what to fix.
 *
 * It waits until the whole body is in the picture, counts down five seconds, then counts. The set
 * ends by itself at the target, or with "Tugatish"; then it is saved and sent like a set counted
 * by the phone (CountActivity), with method "camera".
 *
 * Push-ups and the plank are seen from the side with the phone on its side: they open in
 * CameraCountWideActivity, which differs only in the screen's turn (AndroidManifest.xml).
 */
open class CameraCountActivity : BaseActivity() {

    private companion object {
        const val COUNTDOWN_S = 5
        const val WAITING = 0
        const val READY = 1
        const val COUNTING = 2
        const val PAUSED = 3
        const val DONE = 4
        const val SEEN_MS = 1_000L
        const val MIN_JOINTS = 9
    }

    private lateinit var exercise: Exercise
    private var target = 1
    private var who = HealthSync.CHILD
    private var task = ""
    private var points = 0

    private lateinit var feed: CameraFeed
    private var kit: PoseKit? = null
    private lateinit var counter: PoseCounter

    private var state = WAITING
    private var countdown = COUNTDOWN_S
    private var seenSince = -1L
    private var activeMs = 0L
    private var resumedAt = 0L
    private var startedAt = ""
    private var stopped = false
    private var tones: ToneGenerator? = null
    private val handler = Handler(Looper.getMainLooper())
    private var nextSecond = 0L
    /** The turn the picture is drawn with; it changes when a phone on its side is turned over. */
    private var shownRotation = -1

    private lateinit var picture: PoseView
    private lateinit var timer: TextView
    private lateinit var number: TextView
    private lateinit var of: TextView
    private lateinit var cue: TextView
    private lateinit var tip: TextView
    private lateinit var buttons: LinearLayout
    private lateinit var pause: TextView
    private lateinit var result: LinearLayout

    private val ticker = object : Runnable {
        override fun run() {
            tick()
            if (state != DONE) handler.postDelayed(this, 250L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        exercise = Exercises.byCode(intent.getStringExtra(ExerciseActivity.EXTRA_CODE).orEmpty()) ?: run {
            finish()
            return
        }
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            Toast.makeText(this, tr("Kamera ruxsati kerak"), Toast.LENGTH_SHORT).show()
            finish()
            return
        }
        target = intent.getIntExtra(CountActivity.EXTRA_TARGET, exercise.defaultTarget).coerceAtLeast(1)
        who = intent.getStringExtra(ExerciseActivity.EXTRA_WHO) ?: HealthSync.CHILD
        task = intent.getStringExtra(ExerciseActivity.EXTRA_TASK).orEmpty()
        points = intent.getIntExtra(ExerciseActivity.EXTRA_POINTS, 0)
        counter = PoseCounter(exercise.code)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        tones = try {
            ToneGenerator(AudioManager.STREAM_MUSIC, 80)
        } catch (e: Exception) {
            null
        }
        build()
        // Every repetition beeps: with the media sound off it would go unheard 2–3 metres away.
        val audio = getSystemService(AudioManager::class.java)
        if (audio != null && audio.getStreamVolume(AudioManager.STREAM_MUSIC) == 0) {
            Toast.makeText(this, tr("Ovozni balandlating: har takrorlashda signal chalinadi"), Toast.LENGTH_LONG).show()
        }
        feed = CameraFeed(this, ::frame, ::problem)
        kit = try {
            PoseKit()
        } catch (e: Throwable) {
            null
        }
        if (kit == null) problem(tr("Kamera bilan sanash bu telefonda ishlamadi. Orqaga qaytib, «Kamerasiz» ni tanlang."))
        handler.post(ticker)
    }

    override fun onResume() {
        super.onResume()
        if (stopped || state == DONE || kit == null) return
        feed.start()
        shownRotation = -1
    }

    override fun onPause() {
        // Leaving the screen pauses the set: nothing is counted while nobody watches. Left during
        // the countdown, it starts again from "show yourself" (else it would begin without a camera).
        if (state == COUNTING) togglePause()
        if (state == READY) {
            state = WAITING
            seenSince = -1L
        }
        if (::feed.isInitialized) feed.stop()
        super.onPause()
    }

    override fun onDestroy() {
        handler.removeCallbacks(ticker)
        kit?.close()
        kit = null
        tones?.release()
        tones = null
        super.onDestroy()
    }

    private fun displayRotation(): Int =
        if (Build.VERSION.SDK_INT >= 30) {
            display?.rotation ?: 0
        } else {
            @Suppress("DEPRECATION")
            windowManager.defaultDisplay.rotation
        }

    // --- The screen ----------------------------------------------------------------------------

    private fun panel(radius: Int): GradientDrawable = GradientDrawable().apply {
        cornerRadius = Ui.dp(this@CameraCountActivity, radius).toFloat()
        setColor(0xC70B0E22.toInt())
    }

    private fun build() {
        val root = FrameLayout(this).apply { setBackgroundColor(getColor(R.color.block_bg)) }
        picture = PoseView(this)
        root.addView(picture, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        // On a phone on its side the panels are kept narrow, so the picture stays in view.
        // How wide the screen really is is known once it is laid out (see the end of build()).
        val narrow = Ui.dp(this, 460)

        // --- Top: the move as a short loop with one line on where the phone goes, and the count ---
        // Small on purpose: the child looks at the picture of the move, not at words.
        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.TOP
            isBaselineAligned = false
        }
        val guide = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = panel(16)
            setPadding(Ui.dp(this@CameraCountActivity, 8), Ui.dp(this@CameraCountActivity, 8), Ui.dp(this@CameraCountActivity, 12), Ui.dp(this@CameraCountActivity, 8))
        }
        guide.addView(MoveDemo(this, exercise.code), LinearLayout.LayoutParams(Ui.dp(this, 84), Ui.dp(this, 60)))
        val words = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dp(this@CameraCountActivity, 10), 0, 0, 0)
        }
        words.addView(Ui.label(this, exercise.name, 15f, R.color.block_text, heading = true).apply {
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        })
        timer = Ui.label(this, "", 12f, R.color.block_text_second, weight = 600).apply { maxLines = 2 }
        words.addView(timer)
        guide.addView(words, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        val guideParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = Ui.dp(this@CameraCountActivity, 8) }
        top.addView(guide, guideParams)
        val spacer = View(this)
        top.addView(spacer, LinearLayout.LayoutParams(0, 1, 0f))
        val count = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = panel(16)
            setPadding(Ui.dp(this@CameraCountActivity, 12), Ui.dp(this@CameraCountActivity, 2), Ui.dp(this@CameraCountActivity, 12), Ui.dp(this@CameraCountActivity, 6))
            minimumWidth = Ui.dp(this@CameraCountActivity, 76)
        }
        // The one big thing on the screen: the count is read from 2–3 metres away.
        number = Ui.label(this, "0", 40f, R.color.saffron, heading = true).apply { gravity = Gravity.CENTER }
        of = Ui.label(this, "", 11f, R.color.block_text_second, weight = 600).apply { gravity = Gravity.CENTER }
        count.addView(number)
        count.addView(of)
        top.addView(count, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.MATCH_PARENT))
        root.addView(top, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP))

        // --- Bottom: one short line on what to do or fix, and the buttons ---
        val bottom = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = panel(18)
            setPadding(Ui.dp(this@CameraCountActivity, 12), Ui.dp(this@CameraCountActivity, 10), Ui.dp(this@CameraCountActivity, 12), Ui.dp(this@CameraCountActivity, 10))
        }
        cue = Ui.label(this, "", 16f, R.color.block_text, heading = true).apply {
            gravity = Gravity.CENTER
            maxLines = 2
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }
        tip = Ui.label(this, "", 13f, R.color.saffron, weight = 600).apply {
            gravity = Gravity.CENTER
            maxLines = 2
        }
        bottom.addView(cue)
        bottom.addView(tip, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = Ui.dp(this@CameraCountActivity, 2) })
        buttons = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        pause = Ui.label(this, tr("Pauza"), 15f, R.color.block_text, weight = 700).apply {
            gravity = Gravity.CENTER
            minHeight = Ui.dp(this@CameraCountActivity, 44)
            background = Ui.rounded(this@CameraCountActivity, R.color.block_button, 14)
        }
        val stop = Ui.label(this, tr("Tugatish"), 15f, R.color.on_saffron, weight = 700).apply {
            gravity = Gravity.CENTER
            minHeight = Ui.dp(this@CameraCountActivity, 44)
            background = Ui.rounded(this@CameraCountActivity, R.color.saffron, 14)
        }
        Ui.tap(pause, 14, onDark = true) { togglePause() }
        Ui.tap(stop, 14) { finishSet() }
        buttons.addView(pause, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = Ui.dp(this@CameraCountActivity, 8) })
        buttons.addView(stop, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        bottom.addView(buttons, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = Ui.dp(this@CameraCountActivity, 8) })
        result = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
        }
        bottom.addView(result)
        root.addView(bottom, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL))
        // On a wide screen (the phone on its side) the panels stay narrow, so the picture stays in view.
        var laidWide: Boolean? = null
        root.addOnLayoutChangeListener { _, left, _, right, _, _, _, _, _ ->
            val wide = (right - left) / resources.displayMetrics.density >= 600
            if (wide == laidWide) return@addOnLayoutChangeListener
            laidWide = wide
            guideParams.width = if (wide) narrow else 0
            guideParams.weight = if (wide) 0f else 1f
            (spacer.layoutParams as LinearLayout.LayoutParams).weight = if (wide) 1f else 0f
            (bottom.layoutParams as FrameLayout.LayoutParams).width = if (wide) narrow else FrameLayout.LayoutParams.MATCH_PARENT
            root.post { top.requestLayout(); bottom.requestLayout() }
        }

        // From Android 15 the app draws behind the bars: the panels keep clear of them.
        val side = Ui.dp(this, 10)
        root.setOnApplyWindowInsetsListener { _, insets ->
            val bars = if (Build.VERSION.SDK_INT >= 30) {
                insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout()).let { intArrayOf(it.left, it.top, it.right, it.bottom) }
            } else {
                @Suppress("DEPRECATION")
                intArrayOf(insets.systemWindowInsetLeft, insets.systemWindowInsetTop, insets.systemWindowInsetRight, insets.systemWindowInsetBottom)
            }
            (top.layoutParams as FrameLayout.LayoutParams).setMargins(side + bars[0], side + bars[1], side + bars[2], 0)
            (bottom.layoutParams as FrameLayout.LayoutParams).setMargins(side + bars[0], 0, side + bars[2], side + bars[3])
            top.requestLayout()
            bottom.requestLayout()
            insets
        }
        setContentView(root)
        draw()
    }

    /** One short line on where the phone goes; the long one is on the exercise's page. */
    private fun placement(): String =
        if (exercise.cameraWide) tr("Telefonni yotiq qoʻying, 2 metr yon tomoningizda") else tr("Telefonni tik qoʻying, 2–3 metr uzoqlashing")

    private fun done(): Int = if (exercise.timed) (counter.heldMs / 1000L).toInt() else counter.count

    private fun activeSeconds(): Int {
        val now = if (state == COUNTING) SystemClock.elapsedRealtime() - resumedAt else 0L
        return ((activeMs + now) / 1000L).toInt()
    }

    private fun draw() {
        // Once the camera has failed, its reason stays on the screen (the clock no longer redraws it).
        if (stopped) return
        timer.text = if (state == WAITING || state == READY) placement() else Format.clock(activeSeconds())
        number.text = if (state == READY) countdown.toString() else done().toString()
        of.text = if (state == READY) tr("soniyadan keyin") else if (exercise.timed) tr("{0} soniyadan", target) else tr("{0} dan", target)
        when (state) {
            WAITING -> {
                cue.text = tr("Butun tanangiz kadrda koʻrinsin")
                tip.text = ""
                pause.visibility = View.INVISIBLE
            }
            READY -> {
                cue.text = tr("Tayyorlaning")
                tip.text = tr("Joyingizdan qimirlamang")
                pause.visibility = View.INVISIBLE
            }
            COUNTING -> {
                cue.text = counter.cue
                tip.text = counter.tip
                pause.visibility = View.VISIBLE
                pause.text = tr("Pauza")
            }
            PAUSED -> {
                cue.text = tr("Pauza")
                tip.text = ""
                pause.visibility = View.VISIBLE
                pause.text = tr("Davom etish")
            }
        }
        tip.visibility = if (tip.text.isNullOrEmpty()) View.GONE else View.VISIBLE
    }

    // --- Pictures in, counts out -------------------------------------------------------------------

    private fun frame(image: Image) {
        val model = kit
        if (model == null || state == DONE) {
            image.close()
            feed.done()
            return
        }
        val rotation = feed.rotation(displayRotation())
        if (rotation != shownRotation) {
            shownRotation = rotation
            picture.setGeometry(feed.size.width, feed.size.height, rotation, feed.front)
        }
        picture.picture(image)
        model.find(image, rotation) { found ->
            feed.done()
            if (!isFinishing && !isDestroyed) seen(found)
        }
    }

    private fun seen(found: PoseFrame?) {
        val frame = found ?: PoseFrame(0, 0, emptyMap())
        picture.show(found)
        val now = SystemClock.elapsedRealtime()
        when (state) {
            WAITING -> {
                val enough = Joints.ALL.count { frame.seen(it) != null } >= MIN_JOINTS
                if (!enough) {
                    seenSince = -1L
                } else if (seenSince < 0) {
                    seenSince = now
                } else if (now - seenSince >= SEEN_MS) {
                    state = READY
                    countdown = COUNTDOWN_S
                    nextSecond = now + 1_000L
                    beep(ToneGenerator.TONE_PROP_BEEP, 80)
                }
                picture.good = true
                draw()
            }
            COUNTING -> {
                val before = done()
                if (counter.feed(frame, now)) repetition()
                picture.good = counter.tip.isEmpty()
                if (exercise.timed && done() != before) {
                    if (done() >= target) {
                        finishSet()
                        return
                    }
                    if (done() % 10 == 0) beep(ToneGenerator.TONE_PROP_BEEP, 100)
                }
                draw()
            }
        }
    }

    private fun tick() {
        val now = SystemClock.elapsedRealtime()
        if (state == READY && now >= nextSecond) {
            countdown--
            nextSecond = now + 1_000L
            if (countdown <= 0) begin() else beep(ToneGenerator.TONE_PROP_BEEP, 80)
        }
        if (state != DONE) draw()
    }

    private fun begin() {
        state = COUNTING
        startedAt = Instant.now().toString()
        resumedAt = SystemClock.elapsedRealtime()
        beep(ToneGenerator.TONE_PROP_ACK, 300)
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

    private fun repetition() {
        if (done() >= target) {
            finishSet()
            return
        }
        beep(ToneGenerator.TONE_PROP_BEEP, 100)
    }

    private fun beep(tone: Int, ms: Int) {
        try {
            tones?.startTone(tone, ms)
        } catch (e: Exception) {
            // No sound: the numbers on the screen are enough.
        }
    }

    /** The camera or the model cannot work: say why, and offer the way back. */
    private fun problem(text: String) {
        if (state == DONE) return
        stopped = true
        if (::feed.isInitialized) feed.stop()
        cue.text = tr("Kamera ishlamadi")
        tip.text = text
        tip.maxLines = 6
        tip.visibility = View.VISIBLE
        buttons.visibility = View.GONE
        result.removeAllViews()
        result.visibility = View.VISIBLE
        result.addView(Ui.gap(this, 4))
        result.addView(button(tr("Orqaga"), primary = true) { finish() })
    }

    // --- The end of the set ------------------------------------------------------------------------

    private fun finishSet() {
        if (state == DONE) return
        if (state == WAITING || state == READY) {
            finish()
            return
        }
        if (state == COUNTING) activeMs += SystemClock.elapsedRealtime() - resumedAt
        state = DONE
        feed.stop()
        handler.removeCallbacks(ticker)
        val done = done()
        val active = (activeMs / 1000L).toInt()
        if (done <= 0) {
            finish()
            return
        }
        val reached = done >= target
        beep(if (reached) ToneGenerator.TONE_CDMA_CONFIRM else ToneGenerator.TONE_PROP_ACK, 600)
        // The plank's seconds are the seconds held well, not the time on the screen.
        val seconds = if (exercise.timed) done else active
        val body = Sets.body(exercise, "camera", startedAt, done, seconds, task)
        number.text = done.toString()
        of.text = exercise.unit + " · " + Format.clock(seconds)
        cue.text = if (reached) tr("Barakalla!") else tr("Yaxshi urinish")
        tip.text = tr("Yuborilmoqda…")
        tip.visibility = View.VISIBLE
        picture.good = true
        buttons.visibility = View.GONE
        result.removeAllViews()
        result.visibility = View.VISIBLE
        result.addView(Ui.gap(this, 8))
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        row.addView(button(tr("Yana bir marta"), primary = false) {
            startActivity(Intent(this, javaClass).putExtras(intent))
            finish()
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = Ui.dp(this@CameraCountActivity, 10) })
        row.addView(button(tr("Tayyor"), primary = true) { finish() }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        result.addView(row)
        HealthSync.saveWorkout(this, who, body) { problem ->
            runOnUiThread { if (!isFinishing) tip.text = Sets.said(problem, reached, task, points, target, exercise.unit) }
        }
    }

    private fun button(text: String, primary: Boolean, onTap: () -> Unit): TextView =
        Ui.label(this, text, 15f, if (primary) R.color.on_saffron else R.color.block_text, weight = 700).apply {
            gravity = Gravity.CENTER
            minHeight = Ui.dp(this@CameraCountActivity, 44)
            background = Ui.rounded(this@CameraCountActivity, if (primary) R.color.saffron else R.color.block_button, 14)
            Ui.tap(this, 14, onDark = !primary) { onTap() }
        }
}

/** The same screen for moves seen from the side (push-ups, the plank): the phone lies on its side. */
class CameraCountWideActivity : CameraCountActivity()
