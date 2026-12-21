package uz.famillyapp.child

import uz.famillyapp.tr

import uz.famillyapp.BaseActivity
import uz.famillyapp.R
import uz.famillyapp.Ui
import uz.famillyapp.health.CameraFeed
import uz.famillyapp.health.Joints
import uz.famillyapp.health.PoseFrame
import uz.famillyapp.health.PoseView
import uz.famillyapp.lib.PoseKit

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.drawable.GradientDrawable
import android.media.AudioManager
import android.media.Image
import android.media.ToneGenerator
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * What the newer camera games share (Ninja chaqqonligi, Shakl devori): the phone stands up, the
 * child steps back until the camera sees them, a countdown, the round played while the child is
 * in the picture (out of it, the round waits), and the end of the round with its points, sent like
 * every game (Games.finish). The model finds the body on the phone itself: nothing is saved or
 * sent. A game says what happens in a round; this draws the panels, the sparks and the shake.
 */
abstract class BodyGameActivity : BaseActivity() {

    protected companion object {
        const val WAITING = 0
        const val READY = 1
        const val PLAYING = 2
        const val DONE = 3

        const val COUNTDOWN_S = 3
        const val SEEN_MS = 1_000L
        const val LOST_MS = 800L
        const val MIN_JOINTS = 9
    }

    // --- What a game says ------------------------------------------------------------------------

    /** The game's code (Brain.NINJA...). */
    protected abstract val game: String

    /** How many answers a round has (correct out of this). */
    protected abstract val total: Int

    /** A new round at [level]: make its things. */
    protected abstract fun prepare(level: Int, random: Random)

    /** Whether the round needs the legs in the picture (the whole body, the phone further away). */
    protected open fun needsLegs(): Boolean = false

    /** The game's time went on by [dtMs] (the child in the picture); true when the round is over. */
    protected abstract fun advance(dtMs: Long): Boolean

    /** A new picture of the body while the round is played. */
    protected abstract fun watch(frame: PoseFrame)

    /** The game's things on top of the camera's picture. */
    protected abstract fun paint(canvas: Canvas)

    /** What to do, said before the round starts. */
    protected abstract fun readyTip(): String

    /** The big line while playing, when nothing just happened. */
    protected abstract fun playingCue(): String

    /** The count at the top right: stars hit, walls passed. */
    protected abstract fun scoreText(): String

    /** How far the round is, under the game's name: "3 / 10". */
    protected abstract fun progressText(): String

    // --- The round, for the games ----------------------------------------------------------------

    protected var level = 1
    protected var correct = 0
    /** The time the round has been played, without the moments the child was out of the picture. */
    protected var activeMs = 0L
    /** The last picture with the body in it. */
    protected var lastFrame: PoseFrame? = null
    /** Said in the big line for a moment after something happened. */
    protected var message = ""
    private var messageUntil = 0L

    protected lateinit var picture: PoseView
    protected lateinit var upper: LinearLayout
    protected lateinit var bottom: LinearLayout

    /** Whether the picture is shown as in a mirror (the front camera). */
    protected val mirror: Boolean get() = !::feed.isInitialized || feed.front

    protected fun say(text: String, forMs: Long = 900L) {
        message = text
        messageUntil = activeMs + forMs
    }

    // --- Sparks and shake ------------------------------------------------------------------------

    private class Spark(var x: Float, var y: Float, val vx: Float, val vy: Float, val color: Int, val bornMs: Long, val lifeMs: Long, val size: Float)

    private class Float1(val text: String, val x: Float, val y: Float, val color: Int, val bornMs: Long)

    private val sparks = ArrayList<Spark>()
    private val floats = ArrayList<Float1>()
    private var shakeUntil = 0L
    private var flashUntil = 0L
    private var flashColor = 0
    private val sparkPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val floatPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val random = Random(System.nanoTime())

    /** A burst of [count] sparks from ([x], [y]) on the screen. */
    protected fun burst(x: Float, y: Float, color: Int, count: Int = 14, speed: Float = Ui.dp(this, 260).toFloat()) {
        for (i in 0 until count) {
            val angle = (i * 2.0 * Math.PI / count) + random.nextDouble() * 0.4
            val v = speed * (0.5f + random.nextFloat() * 0.7f)
            sparks.add(Spark(x, y, (cos(angle) * v).toFloat(), (sin(angle) * v).toFloat(), color, activeMs, 450L + random.nextLong(250L),
                Ui.dp(this, 4).toFloat() + random.nextFloat() * Ui.dp(this, 4)))
        }
    }

    /** "+1" or another short word rising from ([x], [y]). */
    protected fun rise(text: String, x: Float, y: Float, color: Int) {
        floats.add(Float1(text, x, y, color, activeMs))
    }

    /** The screen shakes and flashes [color] for a moment: something hit the child. */
    protected fun shake(color: Int) {
        shakeUntil = activeMs + 350L
        flashUntil = activeMs + 250L
        flashColor = color
    }

    private fun paintEffects(canvas: Canvas) {
        val dt = 1f / 60f
        sparks.removeAll { activeMs - it.bornMs > it.lifeMs }
        for (s in sparks) {
            val age = (activeMs - s.bornMs).toFloat() / s.lifeMs
            s.x += s.vx * dt
            s.y += s.vy * dt + 400f * age * dt
            sparkPaint.color = (s.color and 0x00FFFFFF) or ((255 * (1f - age)).toInt().coerceIn(0, 255) shl 24)
            canvas.drawCircle(s.x, s.y, s.size * (1f - 0.5f * age), sparkPaint)
        }
        floats.removeAll { activeMs - it.bornMs > 800L }
        floatPaint.textSize = Ui.dp(this, 30).toFloat()
        floatPaint.typeface = Ui.typeface(this, true, 800)
        for (f in floats) {
            val age = (activeMs - f.bornMs) / 800f
            floatPaint.color = (f.color and 0x00FFFFFF) or ((255 * (1f - age)).toInt().coerceIn(0, 255) shl 24)
            canvas.drawText(f.text, f.x, f.y - Ui.dp(this, 70) * age, floatPaint)
        }
        if (activeMs < flashUntil) {
            val left = (flashUntil - activeMs) / 250f
            canvas.drawColor((flashColor and 0x00FFFFFF) or ((0x70 * left).toInt() shl 24))
        }
    }

    // --- The camera and the screen ---------------------------------------------------------------

    private lateinit var feed: CameraFeed
    private var kit: PoseKit? = null
    private var tones: ToneGenerator? = null
    private val handler = Handler(Looper.getMainLooper())

    protected var state = WAITING
        private set
    private var countdown = COUNTDOWN_S
    private var nextSecond = 0L
    private var seenSince = -1L
    private var lastSeen = 0L
    private var lastTick = 0L
    private var stopped = false
    private var shownRotation = -1
    private var legs = false

    private lateinit var head: TextView
    private lateinit var score: TextView
    private lateinit var cue: TextView
    private lateinit var tip: TextView
    private lateinit var buttons: LinearLayout
    private lateinit var result: LinearLayout

    private val ticker = object : Runnable {
        override fun run() {
            tick()
            if (state != DONE) handler.postDelayed(this, 16L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            Toast.makeText(this, tr("Bu oʻyin uchun kamera ruxsati kerak"), Toast.LENGTH_SHORT).show()
            finish()
            return
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        tones = try {
            ToneGenerator(AudioManager.STREAM_MUSIC, 80)
        } catch (e: Exception) {
            null
        }
        build()
        feed = CameraFeed(this, ::frame, ::problem)
        kit = try {
            PoseKit()
        } catch (e: Throwable) {
            null
        }
        newRound()
        if (kit == null) problem(tr("Kamera bilan oʻyin bu telefonda ishlamadi."))
        handler.post(ticker)
    }

    override fun onResume() {
        super.onResume()
        GameFrame.immersive(this)
        if (stopped || state == DONE || kit == null) return
        shownRotation = -1
        feed.start()
    }

    override fun onPause() {
        // Nobody plays while the screen is away: back here, the round goes on from where it was.
        if (state == PLAYING || state == READY) {
            state = WAITING
            seenSince = -1L
        }
        if (::feed.isInitialized) feed.stop()
        super.onPause()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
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

    private fun newRound() {
        level = Games.state(this).level(game)
        correct = 0
        activeMs = 0L
        message = ""
        sparks.clear()
        floats.clear()
        prepare(level, Random(System.nanoTime()))
        legs = needsLegs()
        state = WAITING
        seenSince = -1L
        stopped = false
        buttons.visibility = View.VISIBLE
        result.removeAllViews()
        result.visibility = View.GONE
        draw()
    }

    private fun frame(image: Image) {
        val model = kit
        if (model == null || stopped) {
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

    private fun bodySeen(frame: PoseFrame): Boolean =
        if (legs) Joints.ALL.count { frame.seen(it) != null } >= MIN_JOINTS else Moves.upperBodySeen(frame)

    private fun seen(found: PoseFrame?) {
        val frame = found ?: PoseFrame(0, 0, emptyMap())
        picture.show(found)
        val now = SystemClock.elapsedRealtime()
        val visible = bodySeen(frame)
        if (visible) {
            lastSeen = now
            lastFrame = frame
        }
        when (state) {
            WAITING -> {
                if (!visible) {
                    seenSince = -1L
                } else if (seenSince < 0) {
                    seenSince = now
                } else if (now - seenSince >= SEEN_MS) {
                    state = READY
                    countdown = COUNTDOWN_S
                    nextSecond = now + 1_000L
                    beep(ToneGenerator.TONE_PROP_BEEP, 80)
                }
            }
            PLAYING -> if (found != null && Moves.upperBodySeen(frame)) watch(frame)
        }
        draw()
    }

    private fun tick() {
        val now = SystemClock.elapsedRealtime()
        if (state == READY && now >= nextSecond) {
            countdown--
            nextSecond = now + 1_000L
            if (countdown <= 0) {
                state = PLAYING
                lastTick = now
                lastSeen = now
                beep(ToneGenerator.TONE_PROP_ACK, 300)
            } else {
                beep(ToneGenerator.TONE_PROP_BEEP, 80)
            }
        }
        if (state == PLAYING) {
            val dt = (now - lastTick).coerceIn(0L, 200L)
            lastTick = now
            // Out of the picture, the round waits: nothing comes, nothing moves.
            if (now - lastSeen < LOST_MS) {
                activeMs += dt
                if (activeMs >= messageUntil) message = ""
                if (advance(dt)) {
                    finishRound()
                    return
                }
            }
        }
        if (state != DONE) draw()
        picture.invalidate()
    }

    private fun panel(radius: Int, color: Int = 0xC70B0E22.toInt()): GradientDrawable = GradientDrawable().apply {
        cornerRadius = Ui.dp(this@BodyGameActivity, radius).toFloat()
        setColor(color)
    }

    private fun padded(view: View, h: Int, v: Int) {
        view.setPadding(Ui.dp(this, h), Ui.dp(this, v), Ui.dp(this, h), Ui.dp(this, v))
    }

    private fun build() {
        val root = FrameLayout(this).apply { setBackgroundColor(getColor(R.color.block_bg)) }
        picture = PoseView(this)
        picture.overlay = { canvas ->
            val shaking = activeMs < shakeUntil
            if (shaking) {
                canvas.save()
                val amount = Ui.dp(this, 10) * (shakeUntil - activeMs) / 350f
                canvas.translate((random.nextFloat() - 0.5f) * 2f * amount, (random.nextFloat() - 0.5f) * 2f * amount)
            }
            if (state == PLAYING) paint(canvas)
            paintEffects(canvas)
            if (shaking) canvas.restore()
        }
        root.addView(picture, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))

        upper = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            isBaselineAligned = false
        }
        val title = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = panel(18)
        }
        padded(title, 12, 8)
        title.addView(Ui.label(this, GameArt.name(game), 15f, R.color.block_text, heading = true))
        head = Ui.label(this, "", 12f, R.color.block_text_second, weight = 600)
        title.addView(head)
        upper.addView(title, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = Ui.dp(this@BodyGameActivity, 10) })
        score = Ui.label(this, "0", 30f, R.color.saffron, heading = true).apply {
            gravity = Gravity.CENTER
            background = panel(18)
            minWidth = Ui.dp(this@BodyGameActivity, 76)
        }
        padded(score, 12, 6)
        upper.addView(score, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.MATCH_PARENT))
        root.addView(upper, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP))

        bottom = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = panel(18)
        }
        padded(bottom, 12, 10)
        cue = Ui.label(this, "", 18f, R.color.block_text, heading = true).apply {
            gravity = Gravity.CENTER
            maxLines = 2
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }
        tip = Ui.label(this, "", 13f, R.color.saffron, weight = 600).apply {
            gravity = Gravity.CENTER
            maxLines = 3
        }
        bottom.addView(cue)
        bottom.addView(Ui.gap(this, 2))
        bottom.addView(tip)
        bottom.addView(Ui.gap(this, 8))
        buttons = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        buttons.addView(button(tr("Tugatish"), primary = false) { finish() }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        buttons.addView(View(this), LinearLayout.LayoutParams(Ui.dp(this, 10), 1))
        buttons.addView(button(tr("Televizorda"), primary = false) { GameFrame.cast(this) }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        bottom.addView(buttons)
        result = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
        }
        bottom.addView(result)
        root.addView(bottom, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM))

        val side = Ui.dp(this, 10)
        root.setOnApplyWindowInsetsListener { _, insets ->
            val bars = if (Build.VERSION.SDK_INT >= 30) {
                insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout()).let { intArrayOf(it.left, it.top, it.right, it.bottom) }
            } else {
                @Suppress("DEPRECATION")
                intArrayOf(insets.systemWindowInsetLeft, insets.systemWindowInsetTop, insets.systemWindowInsetRight, insets.systemWindowInsetBottom)
            }
            (upper.layoutParams as FrameLayout.LayoutParams).setMargins(side + bars[0], side + bars[1], side + bars[2], 0)
            (bottom.layoutParams as FrameLayout.LayoutParams).setMargins(side + bars[0], 0, side + bars[2], side + bars[3])
            upper.requestLayout()
            bottom.requestLayout()
            insets
        }
        setContentView(root)
        GameFrame.immersive(this)
    }

    private fun draw() {
        if (state == DONE || stopped) return
        head.text = tr("{0}-daraja", level) + " · " + progressText()
        score.text = scoreText()
        when (state) {
            WAITING -> {
                cue.text = tr("Kameraga koʻrining")
                tip.text = if (legs) tr("Telefondan 2–3 metr uzoqlikda tur: butun gavdang koʻrinsin.")
                else tr("Telefondan 1,5–2 metr uzoqlikda tur: boshing, yelkalaring va qoʻllaring koʻrinsin.")
            }
            READY -> {
                cue.text = tr("{0} soniyadan keyin boshlaymiz", countdown)
                tip.text = readyTip()
            }
            PLAYING -> {
                if (SystemClock.elapsedRealtime() - lastSeen >= LOST_MS) {
                    cue.text = tr("Kameraga koʻrining")
                    tip.text = tr("Seni koʻrmayapman. Telefon oldiga qayt.")
                } else {
                    cue.text = message.ifEmpty { playingCue() }
                    tip.text = ""
                }
            }
        }
        tip.visibility = if (tip.text.isNullOrEmpty()) View.GONE else View.VISIBLE
    }

    protected fun beep(tone: Int, ms: Int) {
        try {
            tones?.startTone(tone, ms)
        } catch (e: Exception) {
            // No sound: the screen says it too.
        }
    }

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
        result.addView(button(tr("Orqaga"), primary = true) { finish() })
        state = DONE
    }

    private fun finishRound() {
        state = DONE
        feed.stop()
        picture.invalidate()
        val seconds = (activeMs / 1000L).toInt()
        val before = level
        val games = Games.state(this)
        val worth = Games.finish(this, game, level, correct, total, seconds)
        val after = Games.state(this).level(game)
        head.text = tr("{0}-daraja", before)
        score.text = scoreText()
        beep(if (Brain.passed(correct, total)) ToneGenerator.TONE_CDMA_CONFIRM else ToneGenerator.TONE_PROP_ACK, 600)
        cue.text = tr("{0} / {1} toʻgʻri", correct, total) + " · " + when {
            correct == total -> tr("Barakalla! Hammasi toʻgʻri.")
            Brain.passed(correct, total) -> tr("Zoʻr natija!")
            else -> tr("Yana urinib koʻr, har safar yaxshiroq chiqadi.")
        }
        val levelLine = when {
            seconds < Brain.shortest(game, total) -> tr("Juda tez boʻldi: bu safar hisobga olinmadi.")
            after > before -> tr("Yangi daraja: {0}", after)
            after < before -> tr("Keyingi safar biroz osonroq boʻladi.")
            else -> tr("Daraja: {0}", after)
        }
        val pointsLine = when {
            worth > 0 -> tr("+{0} ball", worth)
            Brain.passed(correct, total) && games.enabled && games.dailyPoints > 0 && games.pointsLeft == 0 ->
                tr("Bugungi oʻyin ballari allaqachon yigʻilgan.")
            else -> ""
        }
        tip.text = if (pointsLine.isEmpty()) levelLine else "$levelLine · $pointsLine"
        tip.visibility = View.VISIBLE
        buttons.visibility = View.GONE
        result.removeAllViews()
        result.visibility = View.VISIBLE
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        row.addView(button(tr("Yana oʻynash"), primary = false) {
            newRound()
            if (kit != null) {
                feed.start()
                handler.removeCallbacks(ticker)
                handler.post(ticker)
            }
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = Ui.dp(this@BodyGameActivity, 10) })
        row.addView(button(tr("Tayyor"), primary = true) { finish() }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        result.addView(row)
    }

    private fun button(text: String, primary: Boolean, onTap: () -> Unit): TextView =
        Ui.label(this, text, 15f, if (primary) R.color.on_saffron else R.color.block_text, weight = 700).apply {
            gravity = Gravity.CENTER
            minHeight = Ui.dp(this@BodyGameActivity, 44)
            background = Ui.rounded(this@BodyGameActivity, if (primary) R.color.saffron else R.color.block_button, 16)
            Ui.tap(this, 16, onDark = !primary) { onTap() }
        }
}
