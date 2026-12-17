package uz.famillyapp.child

import uz.famillyapp.tr

import uz.famillyapp.BaseActivity
import uz.famillyapp.R
import uz.famillyapp.Ui
import uz.famillyapp.health.CameraFeed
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
import kotlin.math.hypot
import kotlin.random.Random

/**
 * Pufaklarni yor: the phone stands up, the child steps back, and bubbles come up around them on the
 * screen, one every two seconds. A hand that reaches a bubble pops it; from level 4 some bubbles
 * are red, and those are left alone. The model finds the hands on the phone itself (nothing is
 * saved or sent); Moves.kt places the bubbles within reach. Twenty bubbles a round, sent like
 * every game (Games.finish). Out of the picture, the round waits.
 */
class BubbleGameActivity : BaseActivity() {

    private companion object {
        const val WAITING = 0
        const val READY = 1
        const val PLAYING = 2
        const val DONE = 3

        const val COUNTDOWN_S = 3
        const val SEEN_MS = 1_000L
        const val LOST_MS = 800L
        const val BURST_MS = 350L
    }

    /** One bubble on the screen, in the view's pixels. */
    private class Live(val bubble: Bubble, val x: Float, val y: Float, val r: Float, val bornMs: Long) {
        /** 0 up, 1 popped by a hand, 2 gone by itself. */
        var end = 0
        var endedAt = 0L
    }

    private var level = 1
    private var bubbles: List<Bubble> = emptyList()
    private val live = ArrayList<Live>()
    private var spawned = 0
    private var correct = 0
    private var popped = 0
    private var nextSpawnMs = 0L

    private lateinit var feed: CameraFeed
    private var kit: PoseKit? = null
    private var tones: ToneGenerator? = null
    private val handler = Handler(Looper.getMainLooper())

    private var state = WAITING
    private var countdown = COUNTDOWN_S
    private var nextSecond = 0L
    private var seenSince = -1L
    private var lastSeen = 0L
    private var lastTick = 0L
    /** The time the round has been played, without the moments the child was out of the picture. */
    private var activeMs = 0L
    private var stopped = false
    private var lastFrame: PoseFrame? = null
    private var message = ""
    private var shownRotation = -1

    private lateinit var picture: PoseView
    private lateinit var upper: LinearLayout
    private lateinit var bottom: LinearLayout
    private lateinit var head: TextView
    private lateinit var score: TextView
    private lateinit var cue: TextView
    private lateinit var tip: TextView
    private lateinit var buttons: LinearLayout
    private lateinit var result: LinearLayout

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

    private val ticker = object : Runnable {
        override fun run() {
            tick()
            if (state != DONE) handler.postDelayed(this, 50L)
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

    // --- The round -------------------------------------------------------------------------------

    private fun newRound() {
        level = Games.state(this).level(Brain.BUBBLES)
        bubbles = Moves.bubbleRound(level, Random(System.nanoTime()))
        live.clear()
        spawned = 0
        correct = 0
        popped = 0
        activeMs = 0L
        nextSpawnMs = 0L
        state = WAITING
        seenSince = -1L
        stopped = false
        message = ""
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

    private fun seen(found: PoseFrame?) {
        val frame = found ?: PoseFrame(0, 0, emptyMap())
        picture.show(found)
        val now = SystemClock.elapsedRealtime()
        val visible = Moves.upperBodySeen(frame)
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
            PLAYING -> if (found != null) touch(found)
        }
        draw()
    }

    /** A hand on a bubble pops it: a blue one is a point, a red one is a mistake. */
    private fun touch(frame: PoseFrame) {
        val hands = Moves.handPoints(frame).mapNotNull { picture.toScreen(it.x, it.y) }
        if (hands.isEmpty()) return
        val leeway = shoulderWidth(frame) * 0.2f * picture.scale
        for (b in live) {
            if (b.end != 0) continue
            if (hands.none { (x, y) -> hypot(x - b.x, y - b.y) <= b.r + leeway }) continue
            b.end = 1
            b.endedAt = activeMs
            if (b.bubble.good) {
                correct++
                popped++
                message = tr("Pop!")
                beep(ToneGenerator.TONE_PROP_BEEP2, 90)
            } else {
                message = tr("Qizilga tegma!")
                beep(ToneGenerator.TONE_SUP_ERROR, 200)
            }
        }
    }

    private fun shoulderWidth(frame: PoseFrame): Float {
        val l = frame.seen(uz.famillyapp.health.Joints.LEFT_SHOULDER) ?: return 60f
        val r = frame.seen(uz.famillyapp.health.Joints.RIGHT_SHOULDER) ?: return 60f
        return kotlin.math.abs(l.x - r.x).coerceAtLeast(20f)
    }

    /** The next bubble, within reach of the body last seen and inside the screen between the panels. */
    private fun spawn(): Boolean {
        val frame = lastFrame ?: return false
        val bubble = bubbles.getOrNull(spawned) ?: return false
        val (px, py, pr) = Moves.place(bubble, level, frame) ?: return false
        val (sx, sy) = picture.toScreen(px, py) ?: return false
        val r = pr * picture.scale
        val margin = Ui.dp(this, 8).toFloat()
        val left = margin + r
        val right = picture.width - margin - r
        val top = upper.bottom + margin + r
        val low = bottom.top - margin - r
        val x = if (left < right) sx.coerceIn(left, right) else picture.width / 2f
        val y = if (top < low) sy.coerceIn(top, low) else picture.height / 2f
        live.add(Live(bubble, x, y, r, activeMs))
        spawned++
        return true
    }

    private fun begin(now: Long) {
        state = PLAYING
        lastTick = now
        lastSeen = now
        beep(ToneGenerator.TONE_PROP_ACK, 300)
    }

    private fun tick() {
        val now = SystemClock.elapsedRealtime()
        if (state == READY && now >= nextSecond) {
            countdown--
            nextSecond = now + 1_000L
            if (countdown <= 0) begin(now) else beep(ToneGenerator.TONE_PROP_BEEP, 80)
        }
        if (state == PLAYING) {
            val dt = (now - lastTick).coerceIn(0L, 500L)
            lastTick = now
            // Out of the picture, the round waits: the bubbles neither come nor go.
            if (now - lastSeen < LOST_MS) {
                activeMs += dt
                if (spawned < bubbles.size && activeMs >= nextSpawnMs && spawn()) nextSpawnMs = activeMs + Moves.BUBBLE_GAP_MS
                for (b in live) {
                    if (b.end == 0 && activeMs - b.bornMs >= b.bubble.lifeMs) {
                        b.end = 2
                        b.endedAt = activeMs
                        // A red one left alone is right; a blue one gone is a missed point.
                        if (!b.bubble.good) correct++
                    }
                }
                live.removeAll { it.end != 0 && activeMs - it.endedAt > BURST_MS }
                if (spawned >= bubbles.size && live.isEmpty()) {
                    finishRound()
                    return
                }
            }
        }
        if (state != DONE) draw()
        picture.invalidate()
    }

    // --- The screen ------------------------------------------------------------------------------

    private fun panel(radius: Int, color: Int = 0xC70B0E22.toInt()): GradientDrawable = GradientDrawable().apply {
        cornerRadius = Ui.dp(this@BubbleGameActivity, radius).toFloat()
        setColor(color)
    }

    private fun padded(view: View, h: Int, v: Int) {
        view.setPadding(Ui.dp(this, h), Ui.dp(this, v), Ui.dp(this, h), Ui.dp(this, v))
    }

    private fun build() {
        val root = FrameLayout(this).apply { setBackgroundColor(getColor(R.color.block_bg)) }
        picture = PoseView(this)
        picture.overlay = { canvas -> drawBubbles(canvas) }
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
        title.addView(Ui.label(this, GameArt.name(Brain.BUBBLES), 15f, R.color.block_text, heading = true))
        head = Ui.label(this, "", 12f, R.color.block_text_second, weight = 600)
        title.addView(head)
        upper.addView(title, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = Ui.dp(this@BubbleGameActivity, 10) })
        score = Ui.label(this, "0", 30f, R.color.saffron, heading = true).apply {
            gravity = Gravity.CENTER
            background = panel(18)
            minWidth = Ui.dp(this@BubbleGameActivity, 76)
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

    /** The bubbles: blue ones with a shine, red ones with a cross; a popped one bursts into a ring. */
    private fun drawBubbles(canvas: Canvas) {
        val blue = GameArt.COLORS[1]
        val red = GameArt.COLORS[0]
        for (b in live) {
            val color = if (b.bubble.good) blue else red
            if (b.end == 0) {
                // The last part of its life, a bubble fades: it is about to go.
                val left = (b.bubble.lifeMs - (activeMs - b.bornMs)).coerceAtLeast(0L)
                val fade = if (left < 700L) 0.45f + 0.55f * left / 700f else 1f
                fill.style = Paint.Style.FILL
                fill.color = (color and 0x00FFFFFF) or ((0x99 * fade).toInt() shl 24)
                canvas.drawCircle(b.x, b.y, b.r, fill)
                ring.color = (0xFFFFFF) or ((0xEE * fade).toInt() shl 24)
                ring.strokeWidth = b.r * 0.08f
                canvas.drawCircle(b.x, b.y, b.r, ring)
                fill.color = 0xAAFFFFFF.toInt()
                canvas.drawCircle(b.x - b.r * 0.35f, b.y - b.r * 0.35f, b.r * 0.16f, fill)
                if (!b.bubble.good) {
                    ring.strokeWidth = b.r * 0.12f
                    ring.color = 0xEEFFFFFF.toInt()
                    val d = b.r * 0.38f
                    canvas.drawLine(b.x - d, b.y - d, b.x + d, b.y + d, ring)
                    canvas.drawLine(b.x - d, b.y + d, b.x + d, b.y - d, ring)
                }
            } else if (b.end == 1) {
                val t = ((activeMs - b.endedAt).toFloat() / BURST_MS).coerceIn(0f, 1f)
                ring.color = (if (b.bubble.good) getColor(R.color.saffron) else red and 0x00FFFFFF or 0xFF000000.toInt())
                ring.alpha = (255 * (1f - t)).toInt()
                ring.strokeWidth = b.r * 0.12f
                canvas.drawCircle(b.x, b.y, b.r * (1f + 0.6f * t), ring)
                ring.alpha = 255
            }
        }
    }

    private fun draw() {
        if (state == DONE || stopped) return
        head.text = tr("{0}-daraja", level) + " · " + tr("{0} / {1}", spawned, Brain.ITEMS)
        score.text = popped.toString()
        when (state) {
            WAITING -> {
                cue.text = tr("Kameraga koʻrining")
                tip.text = tr("Telefondan 1,5–2 metr uzoqlikda tur: boshing, yelkalaring va qoʻllaring koʻrinsin.")
            }
            READY -> {
                cue.text = tr("{0} soniyadan keyin boshlaymiz", countdown)
                tip.text = if (bubbles.any { !it.good }) tr("Koʻk pufaklarni qoʻling bilan yor. Qizillariga tegma!") else tr("Pufaklarga qoʻlingni tekkiz: ular yoriladi.")
            }
            PLAYING -> {
                if (SystemClock.elapsedRealtime() - lastSeen >= LOST_MS) {
                    cue.text = tr("Kameraga koʻrining")
                    tip.text = tr("Seni koʻrmayapman. Telefon oldiga qayt.")
                } else {
                    cue.text = message.ifEmpty { tr("Pufaklarni yor!") }
                    tip.text = ""
                }
            }
        }
        tip.visibility = if (tip.text.isNullOrEmpty()) View.GONE else View.VISIBLE
    }

    private fun beep(tone: Int, ms: Int) {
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

    // --- The end of the round ----------------------------------------------------------------------

    private fun finishRound() {
        state = DONE
        feed.stop()
        live.clear()
        picture.invalidate()
        val total = Brain.ITEMS
        val seconds = (activeMs / 1000L).toInt()
        val before = level
        val games = Games.state(this)
        val worth = Games.finish(this, Brain.BUBBLES, level, correct, total, seconds)
        val after = Games.state(this).level(Brain.BUBBLES)
        head.text = tr("{0}-daraja", before)
        score.text = popped.toString()
        beep(if (Brain.passed(correct, total)) ToneGenerator.TONE_CDMA_CONFIRM else ToneGenerator.TONE_PROP_ACK, 600)
        cue.text = tr("{0} / {1} toʻgʻri", correct, total) + " · " + when {
            correct == total -> tr("Barakalla! Hammasi toʻgʻri.")
            Brain.passed(correct, total) -> tr("Zoʻr natija!")
            else -> tr("Yana urinib koʻr, har safar yaxshiroq chiqadi.")
        }
        val levelLine = when {
            seconds < Brain.shortest(Brain.BUBBLES, total) -> tr("Juda tez boʻldi: bu safar hisobga olinmadi.")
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
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = Ui.dp(this@BubbleGameActivity, 10) })
        row.addView(button(tr("Tayyor"), primary = true) { finish() }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        result.addView(row)
    }

    private fun button(text: String, primary: Boolean, onTap: () -> Unit): TextView =
        Ui.label(this, text, 15f, if (primary) R.color.on_saffron else R.color.block_text, weight = 700).apply {
            gravity = Gravity.CENTER
            minHeight = Ui.dp(this@BubbleGameActivity, 44)
            background = Ui.rounded(this@BubbleGameActivity, if (primary) R.color.saffron else R.color.block_button, 16)
            Ui.tap(this, 16, onDark = !primary) { onTap() }
        }
}
