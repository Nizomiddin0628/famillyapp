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
import uz.famillyapp.health.PoseSmoother

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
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
import kotlin.random.Random

/**
 * Yoʻlak poygasi (Runner.kt): the child runs on the spot in front of the phone; a step to the
 * side changes lane, a jump clears a fence, a crouch passes under a bar. The camera picture stays
 * on the phone (PoseKit reads the joints, nothing is saved or sent). The road waits while the child
 * is out of the picture. A run is 20 obstacles and goes to the server like any game (Games.finish).
 */
class RunnerActivity : BaseActivity() {

    private companion object {
        const val WAITING = 0
        const val READY = 1
        const val PLAYING = 2
        const val DONE = 3

        const val COUNTDOWN_S = 3
        const val SEEN_MS = 1_000L
        const val LOST_MS = 800L
        const val MIN_JOINTS = 9
        const val FLASH_MS = 700L
    }

    private var level = 1
    private var course: List<Obstacle> = emptyList()
    private var judged = 0
    private var cleared = 0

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
    private var playMs = 0L
    private var stopped = false
    private var shownRotation = -1

    private var stance: Stance? = null
    private var lastBody: PoseFrame? = null
    private var lane = 1
    private var lastJump = -1L
    private var lastDuck = -1L
    private var flashGood = true
    private var flashAt = -10_000L

    private lateinit var picture: PoseView
    private lateinit var road: RoadView
    private lateinit var head: TextView
    private lateinit var score: TextView
    /** The game's name and level: hidden while the road runs, so only the score is over the road. */
    private lateinit var titlePanel: View
    private lateinit var cue: TextView
    private lateinit var tip: TextView
    private lateinit var buttons: LinearLayout
    private lateinit var result: LinearLayout

    private val ticker = object : Runnable {
        override fun run() {
            tick()
            if (state != DONE) handler.postDelayed(this, 40L)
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
            // Lighter steadying than the other games: a jump is quick, and must not be smoothed away.
            PoseKit(PoseSmoother(minCutoff = 3f, beta = 8f))
        } catch (e: Throwable) {
            null
        }
        newRun()
        if (kit == null) problem(tr("Kamera bilan oʻyin bu telefonda ishlamadi."))
        handler.post(ticker)
    }

    override fun onResume() {
        super.onResume()
        // Back from the cast settings (or anything else) the bars stay hidden.
        GameFrame.immersive(this)
        if (stopped || state == DONE || kit == null) return
        feed.start()
        shownRotation = -1
    }

    override fun onPause() {
        // Away from the screen the road waits; back here, the child is found again first.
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

    // --- The run ---------------------------------------------------------------------------------

    private fun newRun() {
        level = Games.state(this).level(Brain.RUNNER)
        course = Runner.course(level, Random(System.nanoTime()))
        judged = 0
        cleared = 0
        playMs = 0L
        lane = 1
        lastJump = -1L
        lastDuck = -1L
        stance = null
        state = WAITING
        seenSince = -1L
        stopped = false
        buttons.visibility = View.VISIBLE
        result.removeAllViews()
        result.visibility = View.GONE
        road.course = course
        road.travelMs = Runner.travelMs(level)
        road.playing = false
        road.invalidate()
        draw()
    }

    private fun bodySeen(frame: PoseFrame): Boolean =
        Joints.ALL.count { frame.seen(it) != null } >= MIN_JOINTS && Runner.stance(frame) != null

    private fun tick() {
        val now = SystemClock.elapsedRealtime()
        if (state == READY && now >= nextSecond) {
            countdown--
            nextSecond = now + 1_000L
            if (countdown <= 0) begin(now) else beep(ToneGenerator.TONE_PROP_BEEP, 80)
        }
        if (state == PLAYING) {
            val dt = (now - lastTick).coerceIn(0L, 200L)
            lastTick = now
            // Out of the picture, the road waits for the child.
            if (now - lastSeen < LOST_MS) playMs += dt
            while (judged < course.size && Runner.judgeAt(course[judged]) <= playMs) {
                val o = course[judged]
                val ok = Runner.cleared(o, lane, lastJump, lastDuck)
                if (ok) cleared++
                judged++
                flashGood = ok
                flashAt = playMs
                beep(if (ok) ToneGenerator.TONE_PROP_ACK else ToneGenerator.TONE_PROP_NACK, 150)
            }
            if (playMs >= Runner.endMs(course)) {
                finishRun()
                return
            }
            road.playMs = playMs
            road.lane = lane
            road.jumping = lastJump >= 0 && playMs - lastJump < 350L
            road.ducking = lastDuck >= 0 && playMs - lastDuck < 300L
            road.flash = if (playMs - flashAt < FLASH_MS) (if (flashGood) 1 else -1) else 0
            road.judged = judged
            road.invalidate()
        }
        draw()
    }

    private fun begin(now: Long) {
        val body = lastBody
        stance = body?.let { Runner.stance(it) }
        if (stance == null) {
            // Lost at the last moment: look for the child again.
            state = WAITING
            seenSince = -1L
            return
        }
        state = PLAYING
        lastTick = now
        lastSeen = now
        road.playing = true
        beep(ToneGenerator.TONE_PROP_ACK, 300)
    }

    // --- Pictures in -----------------------------------------------------------------------------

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
        picture.good = true
        val now = SystemClock.elapsedRealtime()
        val visible = bodySeen(frame)
        if (visible) {
            lastSeen = now
            lastBody = frame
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
            PLAYING -> {
                val start = stance
                if (visible && start != null) {
                    Runner.lane(frame, start, feed.front)?.let { lane = it }
                    if (Runner.jumping(frame, start)) lastJump = playMs
                    if (Runner.ducking(frame, start)) lastDuck = playMs
                    stance = Runner.follow(start, frame)
                }
            }
        }
        draw()
    }

    // --- The screen ------------------------------------------------------------------------------

    private fun panel(radius: Int, color: Int = 0xC70B0E22.toInt()): GradientDrawable = GradientDrawable().apply {
        cornerRadius = Ui.dp(this@RunnerActivity, radius).toFloat()
        setColor(color)
    }

    private fun padded(view: View, h: Int, v: Int) {
        view.setPadding(Ui.dp(this, h), Ui.dp(this, v), Ui.dp(this, h), Ui.dp(this, v))
    }

    private fun build() {
        val root = FrameLayout(this).apply { setBackgroundColor(getColor(R.color.block_bg)) }
        picture = PoseView(this).apply { alpha = 0.55f }
        root.addView(picture, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        road = RoadView(this)
        root.addView(road, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))

        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            isBaselineAligned = false
        }
        val title = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = panel(18)
        }
        padded(title, 12, 8)
        title.addView(Ui.label(this, GameArt.name(Brain.RUNNER), 15f, R.color.block_text, heading = true))
        head = Ui.label(this, "", 12f, R.color.block_text_second, weight = 600)
        title.addView(head)
        titlePanel = title
        top.addView(title, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = Ui.dp(this@RunnerActivity, 10) })
        top.gravity = Gravity.END
        score = Ui.label(this, "0", 30f, R.color.saffron, heading = true).apply {
            gravity = Gravity.CENTER
            background = panel(18)
            minWidth = Ui.dp(this@RunnerActivity, 76)
        }
        padded(score, 12, 6)
        top.addView(score, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.MATCH_PARENT))
        root.addView(top, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP))

        val bottom = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = panel(18)
        }
        padded(bottom, 12, 10)
        cue = Ui.label(this, "", 16f, R.color.block_text, heading = true).apply {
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
            (top.layoutParams as FrameLayout.LayoutParams).setMargins(side + bars[0], side + bars[1], side + bars[2], 0)
            (bottom.layoutParams as FrameLayout.LayoutParams).setMargins(side + bars[0], 0, side + bars[2], side + bars[3])
            top.requestLayout()
            bottom.requestLayout()
            insets
        }
        setContentView(root)
        GameFrame.immersive(this)
    }

    private fun draw() {
        // Once the camera has failed, its reason stays on the screen.
        if (state == DONE || stopped) return
        head.text = tr("{0}-daraja · {1} / {2}", level, judged, course.size)
        score.text = cleared.toString()
        when (state) {
            WAITING -> {
                cue.text = tr("Kameraga koʻrining")
                tip.text = tr("Telefonni tik qoʻyib, 2–3 metr orqaga tur: butun gavdang koʻrinsin.")
            }
            READY -> {
                cue.text = tr("{0} soniyadan keyin boshlaymiz", countdown)
                tip.text = tr("Joyingda yugur. Yashikni chetlab oʻtish uchun yonga qadam qoʻy, toʻsiqdan sakra, ustun tagidan engashib oʻt.")
            }
            PLAYING -> {
                val lost = SystemClock.elapsedRealtime() - lastSeen >= LOST_MS
                val next = course.getOrNull(judged)
                cue.text = when {
                    lost -> tr("Kameraga koʻrining")
                    road.flash == 1 -> tr("Barakalla!")
                    road.flash == -1 -> tr("Urilib qolding")
                    else -> tr("Yugur!")
                }
                tip.text = when {
                    lost -> tr("Seni koʻrmayapman. Telefon oldiga qayt: yoʻl kutib turadi.")
                    next == null || next.at - playMs > Runner.travelMs(level) -> ""
                    next.kind == Runner.FENCE -> tr("Toʻsiq: sakra!")
                    next.kind == Runner.BAR -> tr("Ustun: engash!")
                    else -> tr("Yashik: boʻsh yoʻlakka oʻt!")
                }
            }
        }
        tip.visibility = if (tip.text.isNullOrEmpty()) View.GONE else View.VISIBLE
        // While the road runs only the cue stays at the bottom: the screen is the road.
        if (state == PLAYING) {
            val lost = SystemClock.elapsedRealtime() - lastSeen >= LOST_MS
            buttons.visibility = if (lost) View.VISIBLE else View.GONE
            titlePanel.visibility = if (lost) View.VISIBLE else View.GONE
            score.text = "$cleared / ${course.size}"
        } else {
            buttons.visibility = View.VISIBLE
            titlePanel.visibility = View.VISIBLE
        }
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

    // --- The end of the run ----------------------------------------------------------------------

    private fun finishRun() {
        state = DONE
        feed.stop()
        road.playing = false
        road.invalidate()
        val total = Brain.OBSTACLES
        val seconds = (playMs / 1000L).toInt()
        val games = Games.state(this)
        val worth = Games.finish(this, Brain.RUNNER, level, cleared, total, seconds)
        val after = Games.state(this).level(Brain.RUNNER)
        head.text = tr("{0}-daraja", level)
        score.text = cleared.toString()
        beep(if (Brain.passed(cleared, total)) ToneGenerator.TONE_CDMA_CONFIRM else ToneGenerator.TONE_PROP_ACK, 600)
        cue.text = tr("{0} / {1} toʻsiqdan oʻtding", cleared, total) + " · " + when {
            cleared == total -> tr("Barakalla! Hammasi toʻgʻri.")
            Brain.passed(cleared, total) -> tr("Zoʻr natija!")
            else -> tr("Yana urinib koʻr, har safar yaxshiroq chiqadi.")
        }
        val levelLine = when {
            seconds < Brain.shortest(Brain.RUNNER, total) -> tr("Juda tez boʻldi: bu safar hisobga olinmadi.")
            after > level -> tr("Yangi daraja: {0}", after)
            after < level -> tr("Keyingi safar biroz osonroq boʻladi.")
            else -> tr("Daraja: {0}", after)
        }
        val pointsLine = when {
            worth > 0 -> tr("+{0} ball", worth)
            Brain.passed(cleared, total) && games.enabled && games.dailyPoints > 0 && games.pointsLeft == 0 ->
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
            newRun()
            if (kit != null) {
                feed.start()
                shownRotation = -1
                handler.removeCallbacks(ticker)
                handler.post(ticker)
            }
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = Ui.dp(this@RunnerActivity, 10) })
        row.addView(button(tr("Tayyor"), primary = true) { finish() }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        result.addView(row)
    }

    private fun button(text: String, primary: Boolean, onTap: () -> Unit): TextView =
        Ui.label(this, text, 15f, if (primary) R.color.on_saffron else R.color.block_text, weight = 700).apply {
            gravity = Gravity.CENTER
            minHeight = Ui.dp(this@RunnerActivity, 44)
            background = Ui.rounded(this@RunnerActivity, if (primary) R.color.saffron else R.color.block_button, 16)
            Ui.tap(this, 16, onDark = !primary) { onTap() }
        }
}

/**
 * The road of Yoʻlak poygasi, drawn over the camera picture: three lanes going away to the top,
 * the obstacles coming down them, and the runner (a simple figure in Birga's colours) at the bottom.
 */
@SuppressLint("ViewConstructor")
class RoadView(context: Context) : View(context) {
    var course: List<Obstacle> = emptyList()
    var travelMs = 3_000L
    var playMs = 0L
    var playing = false
    var lane = 1
    var jumping = false
    var ducking = false
    /** 1 just cleared, -1 just hit, 0 nothing. */
    var flash = 0
    var judged = 0

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val crate = 0xFFE0A800.toInt()
    private val fence = 0xFF1F9D55.toInt()
    private val bar = 0xFF8A4FD3.toInt()
    private val runner = 0xFF2F6FD6.toInt()

    private val far get() = height * 0.30f
    private val near get() = height * 0.80f

    /** The road's half width at height [y]: narrow far away, wide near. */
    private fun half(y: Float): Float {
        val t = ((y - far) / (near - far)).coerceIn(0f, 1.2f)
        return width * (0.12f + 0.32f * t)
    }

    /** The middle of [lane] at height [y]. */
    private fun laneX(lane: Int, y: Float): Float = width / 2f + (lane - 1) * (2f * half(y) / 3f)

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        // The road: a dark band, the lane lines, a glow under the runner when a move counts.
        paint.style = Paint.Style.FILL
        paint.color = when (flash) {
            1 -> 0x6022C55E
            -1 -> 0x60E5484D
            else -> 0x500B0E22
        }
        val road = Path().apply {
            moveTo(w / 2f - half(far), far)
            lineTo(w / 2f + half(far), far)
            lineTo(w / 2f + half(near + height * 0.1f), near + height * 0.1f)
            lineTo(w / 2f - half(near + height * 0.1f), near + height * 0.1f)
            close()
        }
        canvas.drawPath(road, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = w * 0.006f
        paint.color = 0xB3FFFFFF.toInt()
        val bottom = near + height * 0.1f
        for (edge in listOf(-1f, -1f / 3f, 1f / 3f, 1f)) {
            canvas.drawLine(w / 2f + edge * half(far), far, w / 2f + edge * half(bottom), bottom, paint)
        }

        // The obstacles still to come, the far ones first so near ones cover them.
        for (i in course.indices.reversed()) {
            if (i < judged - 1) continue
            val o = course[i]
            val left = o.at - playMs
            if (left > travelMs || left < -400L) continue
            val t = 1f - left.toFloat() / travelMs
            // Things speed up as they come near, as on a real road.
            val y = far + (near - far) * t * t
            val scale = half(y) / half(near)
            when (o.kind) {
                Runner.CRATE -> for (l in o.lanes) {
                    val cx = laneX(l, y)
                    val size = w * 0.16f * scale
                    paint.style = Paint.Style.FILL
                    paint.color = crate
                    canvas.drawRoundRect(RectF(cx - size / 2, y - size, cx + size / 2, y), size * 0.12f, size * 0.12f, paint)
                    paint.style = Paint.Style.STROKE
                    paint.strokeWidth = size * 0.07f
                    paint.color = 0x66000000
                    canvas.drawLine(cx - size / 2, y - size, cx + size / 2, y, paint)
                    canvas.drawLine(cx + size / 2, y - size, cx - size / 2, y, paint)
                }
                Runner.FENCE -> {
                    val h = w * 0.06f * scale
                    paint.style = Paint.Style.FILL
                    paint.color = fence
                    canvas.drawRoundRect(RectF(w / 2f - half(y), y - h, w / 2f + half(y), y - h * 0.55f), h * 0.2f, h * 0.2f, paint)
                    for (x in listOf(-0.9f, 0f, 0.9f)) {
                        canvas.drawRect(w / 2f + x * half(y) - h * 0.15f, y - h, w / 2f + x * half(y) + h * 0.15f, y, paint)
                    }
                }
                else -> {
                    val h = w * 0.22f * scale
                    paint.style = Paint.Style.FILL
                    paint.color = bar
                    canvas.drawRoundRect(RectF(w / 2f - half(y), y - h, w / 2f + half(y), y - h * 0.82f), h * 0.06f, h * 0.06f, paint)
                    canvas.drawRect(w / 2f - half(y), y - h, w / 2f - half(y) + h * 0.06f, y, paint)
                    canvas.drawRect(w / 2f + half(y) - h * 0.06f, y - h, w / 2f + half(y), y, paint)
                }
            }
        }

        // The runner: a round head and a body, up when jumping, low when crouching.
        val ground = near
        val cx = laneX(lane, ground)
        val unit = w * 0.035f
        val lift = if (jumping) unit * 2.5f else 0f
        val body = if (ducking) unit * 1.6f else unit * 3.2f
        paint.style = Paint.Style.FILL
        paint.color = 0x55000000
        canvas.drawOval(RectF(cx - unit * 1.6f, ground - unit * 0.4f, cx + unit * 1.6f, ground + unit * 0.4f), paint)
        paint.color = runner
        val feet = ground - lift
        canvas.drawRoundRect(RectF(cx - unit, feet - body, cx + unit, feet), unit, unit, paint)
        paint.color = 0xFFFFFFFF.toInt()
        canvas.drawCircle(cx, feet - body - unit * 1.05f, unit * 1.05f, paint)
        paint.color = runner
        canvas.drawCircle(cx, feet - body - unit * 1.05f, unit * 0.8f, paint)

        if (playing) postInvalidateOnAnimation()
    }
}
