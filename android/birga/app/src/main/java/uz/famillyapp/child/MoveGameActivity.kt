package uz.famillyapp.child

import uz.famillyapp.tr

import uz.famillyapp.BaseActivity
import uz.famillyapp.L
import uz.famillyapp.R
import uz.famillyapp.Ui
import uz.famillyapp.health.CameraFeed
import uz.famillyapp.health.Joints
import uz.famillyapp.health.PoseFrame
import uz.famillyapp.health.PoseView
import uz.famillyapp.lib.PoseKit

import android.Manifest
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
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import kotlin.random.Random

/**
 * Harakatli oʻyinlar with the camera: Qoʻl bilan javob (raise the hand on the side of the right
 * answer) and Aytganimni qil (do the move the phone says). The phone stands up, the child steps
 * back; the model finds the body's joints in each picture on the phone itself (nothing is saved or
 * sent), and Moves.kt reads them. A round is 10 questions and goes to the server like a brain game.
 *
 * It waits until the child is in the picture, counts down three seconds, then asks. Before each
 * question the hands go down, so a hand still up from the last answer does not answer the next one.
 * Leaving the screen stops the round; coming back starts the same question again.
 */
class MoveGameActivity : BaseActivity() {

    companion object {
        const val GAME = "game"

        private const val WAITING = 0
        private const val READY = 1
        private const val PLAYING = 2
        private const val DONE = 3

        // A question's steps.
        private const val CALM = 0
        private const val ASK = 1
        private const val RESULT = 2

        private const val COUNTDOWN_S = 3
        private const val SEEN_MS = 1_000L
        private const val CALM_MS = 300L
        /** Aytganimni qil goes on after this long even if the child is not quite still. */
        private const val CALM_WAIT_MS = 3_000L
        private const val RESULT_MS = 1_300L
        /** Out of the picture this long: the clock of the question stops. */
        private const val LOST_MS = 800L
        private const val MIN_JOINTS = 9
    }

    private lateinit var game: String
    private var level = 1
    private var sides: List<SideQuestion> = emptyList()
    private var commands: List<Command> = emptyList()
    /** Toʻxta-yur: the calls of the round, the one being judged, and the last picture to measure speed from. */
    private var calls: List<FreezeCall> = emptyList()
    private var judge: FreezeJudge? = null
    private var lastFrame: PoseFrame? = null
    private var lastFrameAt = 0L
    private var legs = false
    private var index = 0
    private var correct = 0

    private lateinit var feed: CameraFeed
    private var kit: PoseKit? = null
    private var voice: Voice? = null
    private var tones: ToneGenerator? = null
    private val handler = Handler(Looper.getMainLooper())

    private var state = WAITING
    private var phase = CALM
    private var phaseSince = 0L
    private var countdown = COUNTDOWN_S
    private var nextSecond = 0L
    private var seenSince = -1L
    private var lastSeen = 0L
    private var questionMs = 1L
    private var leftMs = 0L
    private var lastTick = 0L
    private var activeMs = 0L
    private var stopped = false
    private var shownRotation = -1
    private val hold = Hold()
    private val calm = Hold(CALM_MS)
    /** The side the child holds a hand on now, to light it up. */
    private var holding = Moves.NONE
    private var resultText = ""

    private lateinit var picture: PoseView
    private lateinit var head: TextView
    private lateinit var score: TextView
    private lateinit var question: LinearLayout
    private lateinit var prompt: TextView
    private lateinit var timer: ProgressBar
    private lateinit var sidesRow: LinearLayout
    private lateinit var leftPanel: TextView
    private lateinit var rightPanel: TextView
    private lateinit var cue: TextView
    private lateinit var tip: TextView
    private lateinit var buttons: LinearLayout
    private lateinit var result: LinearLayout

    private val ticker = object : Runnable {
        override fun run() {
            tick()
            if (state != DONE) handler.postDelayed(this, 100L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        game = intent.getStringExtra(GAME)?.takeIf { it == Brain.HANDS || it == Brain.SIMON || it == Brain.FREEZE } ?: run {
            finish()
            return
        }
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
        voice = Voice(this) {}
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
        // Back from the cast settings (or anything else) the bars stay hidden.
        GameFrame.immersive(this)
        if (stopped || state == DONE || kit == null) return
        feed.start()
        shownRotation = -1
    }

    override fun onPause() {
        // Nobody plays while the screen is away: back here, the same question starts again. A
        // question already answered stays answered.
        if (state == PLAYING && phase == RESULT) {
            index++
            if (index >= Brain.QUESTIONS) finishRound()
        }
        if (state == PLAYING || state == READY) {
            state = WAITING
            seenSince = -1L
        }
        if (::feed.isInitialized) feed.stop()
        voice?.stopListening()
        super.onPause()
    }

    override fun onDestroy() {
        handler.removeCallbacks(ticker)
        handler.removeCallbacksAndMessages(null)
        kit?.close()
        kit = null
        voice?.close()
        voice = null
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
        level = Games.state(this).level(game)
        val random = Random(System.nanoTime())
        when (game) {
            Brain.HANDS -> sides = Moves.sideRound(level, random)
            Brain.FREEZE -> calls = Moves.freezeRound(level, random)
            else -> commands = Moves.commands(level, random)
        }
        legs = game == Brain.SIMON && Moves.needsLegs(commands)
        index = 0
        correct = 0
        activeMs = 0L
        state = WAITING
        seenSince = -1L
        stopped = false
        buttons.visibility = View.VISIBLE
        result.removeAllViews()
        result.visibility = View.GONE
        question.visibility = View.GONE
        draw()
    }

    private fun bodySeen(frame: PoseFrame): Boolean =
        if (legs) Joints.ALL.count { frame.seen(it) != null } >= MIN_JOINTS else Moves.upperBodySeen(frame)

    private fun begin(now: Long) {
        state = PLAYING
        lastTick = now
        lastSeen = now
        beep(ToneGenerator.TONE_PROP_ACK, 300)
        startQuestion(now)
    }

    private fun startQuestion(now: Long) {
        phase = CALM
        phaseSince = now
        calm.reset()
        hold.reset()
        holding = Moves.NONE
        question.visibility = View.VISIBLE
        if (game == Brain.HANDS) {
            val q = sides[index]
            prompt.text = q.prompt + " = ?"
            leftPanel.text = q.left.toString()
            rightPanel.text = q.right.toString()
            sidesRow.visibility = View.VISIBLE
        } else {
            prompt.text = ""
            sidesRow.visibility = View.GONE
        }
        timer.progress = 1000
        paintSides(null)
        // Toʻxta-yur goes straight on: the next call is the game.
        if (game == Brain.FREEZE) ask(now)
    }

    private fun ask(now: Long) {
        phase = ASK
        phaseSince = now
        hold.reset()
        val lang = L.lang
        if (game == Brain.HANDS) {
            questionMs = Moves.SIDE_SECONDS * 1000L
            voice?.say(Moves.spoken(sides[index].prompt, lang), lang)
        } else if (game == Brain.FREEZE) {
            val c = calls[index]
            questionMs = c.seconds * 1000L
            judge = FreezeJudge(c)
            prompt.text = freezeText(c.go)
            if (voice?.say(freezeText(c.go), lang) != true) beep(ToneGenerator.TONE_PROP_BEEP, 120)
        } else {
            val c = commands[index]
            questionMs = c.seconds * 1000L
            prompt.text = if (c.trick) moveText(c.pose) else tr("Birga aytadi:") + "\n" + moveText(c.pose)
            val said = if (c.trick) moveText(c.pose) else tr("Birga aytadi: {0}", moveText(c.pose))
            if (voice?.say(said, lang) != true) beep(ToneGenerator.TONE_PROP_BEEP, 120)
        }
        leftMs = questionMs
    }

    private fun answer(right: Boolean, text: String) {
        phase = RESULT
        phaseSince = SystemClock.elapsedRealtime()
        if (right) correct++
        resultText = text
        beep(if (right) ToneGenerator.TONE_PROP_ACK else ToneGenerator.TONE_PROP_NACK, 250)
        if (game == Brain.HANDS) paintSides(sides[index].answerLeft)
        draw()
    }

    private fun freezeText(go: Boolean): String = if (go) tr("Yur!") else tr("Toʻxta!")

    private fun timeUp() {
        if (game == Brain.FREEZE) {
            if (calls[index].go) answer(false, tr("Harakat qilmading")) else answer(true, tr("Barakalla, qotib turding!"))
        } else if (game == Brain.HANDS) {
            answer(false, tr("Vaqt tugadi"))
        } else if (commands[index].trick) {
            answer(true, tr("Barakalla, aldanmading!"))
        } else {
            answer(false, tr("Vaqt tugadi"))
        }
    }

    private fun nextQuestion(now: Long) {
        index++
        if (index >= Brain.QUESTIONS) finishRound() else startQuestion(now)
    }

    private fun moveText(pose: Int): String = when (pose) {
        Moves.BOTH_UP -> tr("Ikkala qoʻlingni koʻtar")
        Moves.LEFT_UP -> tr("Chap qoʻlingni koʻtar")
        Moves.RIGHT_UP -> tr("Oʻng qoʻlingni koʻtar")
        Moves.ARMS_OUT -> tr("Qoʻllaringni yonga yoy")
        else -> tr("Choʻqqayib oʻtir")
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
        if (visible) lastSeen = now
        val before = lastFrame
        val speed = if (before != null && found != null) Moves.speed(before, frame, now - lastFrameAt) else null
        val dt = now - lastFrameAt
        if (found != null) {
            lastFrame = found
            lastFrameAt = now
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
            PLAYING -> if (game == Brain.FREEZE) freeze(speed, dt) else play(frame, now)
        }
        draw()
    }

    /** Toʻxta-yur: the speed of the body since the last picture, judged against the call. */
    private fun freeze(speed: Float?, dt: Long) {
        if (phase != ASK || speed == null) return
        when (judge?.feed(speed, dt.coerceIn(0L, 500L))) {
            1 -> answer(true, if (calls[index].go) tr("Barakalla!") else tr("Barakalla, qotib turding!"))
            -1 -> answer(false, tr("Qimirlab qolding!"))
        }
    }

    private fun play(frame: PoseFrame, now: Long) {
        when (phase) {
            CALM -> {
                val quiet = if (game == Brain.HANDS) {
                    Moves.upperBodySeen(frame) && Moves.raisedSide(frame, feed.front) == Moves.NONE
                } else {
                    Moves.still(frame)
                }
                if (calm.feed(if (quiet) 1 else 0, now) && quiet) ask(now)
            }
            ASK -> if (game == Brain.HANDS) {
                val side = Moves.raisedSide(frame, feed.front)
                val held = hold.feed(side, now)
                if (side != holding) {
                    holding = side
                    paintSides(null)
                }
                if (side != Moves.NONE && held) {
                    val right = (side == Moves.LEFT) == sides[index].answerLeft
                    answer(right, if (right) tr("Toʻgʻri!") else tr("Notoʻgʻri"))
                }
            } else {
                val c = commands[index]
                val doing = Moves.matches(c.pose, frame)
                if (hold.feed(if (doing) 1 else 0, now) && doing) {
                    if (c.trick) answer(false, tr("Men «Birga aytadi» demagandim!")) else answer(true, tr("Barakalla!"))
                }
            }
        }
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
            activeMs += dt
            // Out of the picture, the clock of the question waits: the child is coming back.
            val visible = now - lastSeen < LOST_MS
            when (phase) {
                CALM -> if (game == Brain.SIMON && visible && now - phaseSince >= CALM_WAIT_MS) ask(now)
                ASK -> if (visible) {
                    leftMs -= dt
                    if (leftMs <= 0) timeUp()
                }
                RESULT -> if (now - phaseSince >= RESULT_MS) nextQuestion(now)
            }
        }
        if (state != DONE) draw()
    }

    // --- The screen ------------------------------------------------------------------------------

    private fun panel(radius: Int, color: Int = 0xC70B0E22.toInt()): GradientDrawable = GradientDrawable().apply {
        cornerRadius = Ui.dp(this@MoveGameActivity, radius).toFloat()
        setColor(color)
    }

    private fun padded(view: View, h: Int, v: Int) {
        view.setPadding(Ui.dp(this, h), Ui.dp(this, v), Ui.dp(this, h), Ui.dp(this, v))
    }

    private fun build() {
        val root = FrameLayout(this).apply { setBackgroundColor(getColor(R.color.block_bg)) }
        picture = PoseView(this)
        root.addView(picture, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))

        // --- Top: the game and the score, then the question and the two answers ---
        val upper = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val top = LinearLayout(this).apply {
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
        top.addView(title, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = Ui.dp(this@MoveGameActivity, 10) })
        score = Ui.label(this, "0", 30f, R.color.saffron, heading = true).apply {
            gravity = Gravity.CENTER
            background = panel(18)
            minWidth = Ui.dp(this@MoveGameActivity, 76)
        }
        padded(score, 12, 6)
        top.addView(score, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.MATCH_PARENT))
        upper.addView(top)

        question = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            background = panel(22)
            visibility = View.GONE
        }
        padded(question, 16, 12)
        // Big: it is read from two metres away.
        prompt = Ui.label(this, "", 34f, R.color.block_text, heading = true).apply {
            gravity = Gravity.CENTER
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }
        question.addView(prompt)
        timer = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 1000
            progressDrawable.setTint(this@MoveGameActivity.getColor(R.color.saffron))
        }
        question.addView(timer, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 6)).apply { topMargin = Ui.dp(this@MoveGameActivity, 10) })
        upper.addView(question, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = Ui.dp(this@MoveGameActivity, 10) })

        sidesRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            visibility = View.GONE
        }
        leftPanel = sidePanel()
        rightPanel = sidePanel()
        sidesRow.addView(leftPanel, LinearLayout.LayoutParams(0, Ui.dp(this, 110), 1f).apply { rightMargin = Ui.dp(this@MoveGameActivity, 60) })
        sidesRow.addView(rightPanel, LinearLayout.LayoutParams(0, Ui.dp(this, 110), 1f))
        upper.addView(sidesRow, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = Ui.dp(this@MoveGameActivity, 10) })
        root.addView(upper, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP))

        // --- Bottom: what to do, the way out, the result ---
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

        // From Android 15 the app draws behind the bars: the panels keep clear of them.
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

    private fun sidePanel(): TextView = Ui.label(this, "", 46f, R.color.block_text, heading = true).apply {
        gravity = Gravity.CENTER
        background = panel(24)
    }

    /** The answers' colours: the held side lit, and after the answer the right one in gold. */
    private fun paintSides(answerLeft: Boolean?) {
        val dark = 0xC70B0E22.toInt()
        val lit = 0xE02F6FD6.toInt()
        val good = getColor(R.color.saffron)
        fun color(isLeft: Boolean): Int = when {
            answerLeft != null -> if (answerLeft == isLeft) good else dark
            holding == (if (isLeft) Moves.LEFT else Moves.RIGHT) -> lit
            else -> dark
        }
        leftPanel.background = panel(24, color(true))
        rightPanel.background = panel(24, color(false))
        val onGood = getColor(R.color.on_saffron)
        val onDark = getColor(R.color.block_text)
        leftPanel.setTextColor(if (answerLeft == true) onGood else onDark)
        rightPanel.setTextColor(if (answerLeft == false) onGood else onDark)
    }

    private fun draw() {
        // Once the camera has failed, its reason stays on the screen.
        if (state == DONE || stopped) return
        head.text = tr("{0}-daraja · {1} / {2}", level, minOf(index + 1, Brain.QUESTIONS), Brain.QUESTIONS)
        score.text = correct.toString()
        when (state) {
            WAITING -> {
                question.visibility = View.GONE
                sidesRow.visibility = View.GONE
                cue.text = tr("Kameraga koʻrining")
                tip.text = when {
                    legs -> tr("Telefondan 2–3 metr uzoqlikda tur: butun gavdang koʻrinsin.")
                    else -> tr("Telefondan 1,5–2 metr uzoqlikda tur: boshing, yelkalaring va qoʻllaring koʻrinsin.")
                }
            }
            READY -> {
                cue.text = tr("{0} soniyadan keyin boshlaymiz", countdown)
                tip.text = if (game == Brain.HANDS) {
                    tr("Toʻgʻri javob qaysi tomonda boʻlsa, oʻsha tomondagi qoʻlingni koʻtarib tur.")
                } else if (game == Brain.FREEZE) {
                    tr("«Yur» deganda joyingda yugur yoki raqs qil. «Toʻxta» deganda qotib qol.")
                } else if (commands.any { it.trick }) {
                    tr("«Birga aytadi» deyilsa, bajar. Deyilmasa, qimirlama!")
                } else {
                    tr("Aytilgan harakatni bajar va biroz ushlab tur.")
                }
            }
            PLAYING -> {
                val total = questionMs.coerceAtLeast(1L)
                timer.progress = when (phase) {
                    ASK -> (leftMs.coerceAtLeast(0L) * 1000L / total).toInt()
                    RESULT -> timer.progress
                    else -> 1000
                }
                val lost = SystemClock.elapsedRealtime() - lastSeen >= LOST_MS
                when {
                    phase == RESULT -> {
                        cue.text = resultText
                        tip.text = ""
                    }
                    lost -> {
                        cue.text = tr("Kameraga koʻrining")
                        tip.text = tr("Seni koʻrmayapman. Telefon oldiga qayt.")
                    }
                    phase == CALM -> {
                        cue.text = tr("Qoʻllaringni tushir")
                        tip.text = if (game == Brain.HANDS) tr("Keyingi misol tayyorlanmoqda") else tr("Tik tur va keyingi buyruqni kut")
                        if (game == Brain.SIMON) prompt.text = tr("Tayyor tur…")
                    }
                    game == Brain.HANDS -> {
                        cue.text = if (holding == Moves.NONE) tr("Toʻgʻri javob tomonidagi qoʻlingni koʻtar") else tr("Ushlab tur…")
                        tip.text = ""
                    }
                    game == Brain.FREEZE -> {
                        cue.text = if (calls[index].go) tr("Harakat qil!") else tr("Qimirlama!")
                        tip.text = ""
                    }
                    else -> {
                        cue.text = tr("Bajar!")
                        tip.text = ""
                    }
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

    /** The camera or the model cannot work: say why, and offer the way back. */
    private fun problem(text: String) {
        if (state == DONE) return
        stopped = true
        if (::feed.isInitialized) feed.stop()
        question.visibility = View.GONE
        sidesRow.visibility = View.GONE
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
        voice?.stopListening()
        val total = Brain.QUESTIONS
        val seconds = (activeMs / 1000L).toInt()
        val before = level
        val games = Games.state(this)
        val worth = Games.finish(this, game, level, correct, total, seconds)
        val after = Games.state(this).level(game)
        question.visibility = View.GONE
        sidesRow.visibility = View.GONE
        head.text = tr("{0}-daraja", before)
        score.text = correct.toString()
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
                shownRotation = -1
                handler.removeCallbacks(ticker)
                handler.post(ticker)
            }
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = Ui.dp(this@MoveGameActivity, 10) })
        row.addView(button(tr("Tayyor"), primary = true) { finish() }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        result.addView(row)
    }

    private fun button(text: String, primary: Boolean, onTap: () -> Unit): TextView =
        Ui.label(this, text, 15f, if (primary) R.color.on_saffron else R.color.block_text, weight = 700).apply {
            gravity = Gravity.CENTER
            minHeight = Ui.dp(this@MoveGameActivity, 44)
            background = Ui.rounded(this@MoveGameActivity, if (primary) R.color.saffron else R.color.block_button, 16)
            Ui.tap(this, 16, onDark = !primary) { onTap() }
        }
}
