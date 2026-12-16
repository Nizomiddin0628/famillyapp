package uz.famillyapp.child

import uz.famillyapp.tr

import uz.famillyapp.BaseActivity
import uz.famillyapp.R
import uz.famillyapp.Ui

import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import kotlin.random.Random

/**
 * One round of a brain game: ten questions (five boards in Yodda tut), a word after each answer,
 * then the result: how many were right, the new level and the points. The round is kept on the
 * phone and sent to the server (Games.finish), so it counts even without the internet.
 */
class GameActivity : BaseActivity() {

    companion object {
        const val GAME = "game"
        private const val NEXT_AFTER_MS = 700L
        /** Wrong squares on one Xotira board before it ends. */
        private const val MEMORY_MISSES = 3
    }

    private val handler = Handler(Looper.getMainLooper())
    private lateinit var game: String
    private var level = 1
    private var questions: List<Question> = emptyList()
    private var boards: List<Board> = emptyList()
    private var index = 0
    private var correct = 0
    /** Right answers in a row, shown from three on. */
    private var streak = 0
    private var startedAt = 0L
    /** An answer was given and the next question is on its way: further taps do nothing. */
    private var waiting = false

    /** A parent playing the family game in the parents' app ([AdultPlay]); null for the child. */
    private val adultFamily by lazy { intent.getStringExtra(AdultPlay.EXTRA) }

    private lateinit var head: TextView
    private lateinit var bar: ProgressBar
    private lateinit var help: HintButton
    private lateinit var stage: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        game = intent.getStringExtra(GAME)?.takeIf { it in Brain.GAMES } ?: Brain.COUNT
        val page = Ui.page(this)
        page.addView(GameFrame.header(this, GameArt.name(game)) { playing() })
        GameFrame.catchBack(this) { playing() }
        head = Ui.label(this, "", 14f, R.color.text_second)
        page.addView(head)
        bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = Brain.total(game)
            progressDrawable.setTint(this@GameActivity.getColor(R.color.brand))
        }
        page.addView(bar, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 8)).apply {
            topMargin = Ui.dp(this@GameActivity, 10)
            bottomMargin = Ui.dp(this@GameActivity, 20)
        })
        stage = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        page.addView(stage)
        help = HintButton(this)
        page.addView(help, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            topMargin = Ui.dp(this@GameActivity, 20)
        })
        pick()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    /** When the screen left the front in the middle of a round (elapsedRealtime); 0 = it did not. */
    private var pausedAt = 0L

    /** The result card is on the screen: nothing of the round is running. */
    private var roundOver = false

    /**
     * A call, a notification that was tapped, the screen going off: the round waits. Until 0.12.1
     * the question's clock went on behind the other app and the question was counted as wrong.
     */
    override fun onPause() {
        if (!roundOver) {
            handler.removeCallbacksAndMessages(null)
            pausedAt = SystemClock.elapsedRealtime()
        }
        super.onPause()
    }

    /** Back in front: the question that was on the screen starts again with its whole time (the board is lit again). */
    override fun onResume() {
        super.onResume()
        if (pausedAt != 0L && !roundOver) {
            startedAt += SystemClock.elapsedRealtime() - pausedAt
            showNext()
        }
        pausedAt = 0L
    }

    private fun current(): Int = adultFamily?.let { AdultPlay.level(this, game) } ?: Games.state(this).level(game)

    /** Before a round: the game's card and the ten levels to choose from. */
    private fun pick() {
        handler.removeCallbacksAndMessages(null)
        roundOver = true
        head.text = ""
        bar.visibility = View.GONE
        help.visibility = View.GONE
        stage.removeAllViews()
        val rules = if (game == Brain.MEMORY) {
            tr("{0} ta taxta: kataklar bir zum yonadi, keyin oʻshalarni bos.", Brain.total(game))
        } else {
            tr("{0} ta savol. Tez va toʻgʻri javob ber: 10 tadan 8 tasi toʻgʻri boʻlsa, keyingi daraja ochiladi.", Brain.total(game))
        }
        stage.addView(GameFrame.picker(this, game, current(), rules, adult = adultFamily != null) { start(it) })
    }

    private fun start(chosen: Int = current()) {
        handler.removeCallbacksAndMessages(null)
        level = chosen
        val random = Random(System.nanoTime())
        if (game == Brain.MEMORY) boards = Brain.boards(level, random) else questions = Brain.round(game, level, random)
        index = 0
        correct = 0
        streak = 0
        roundOver = false
        startedAt = SystemClock.elapsedRealtime()
        bar.visibility = View.VISIBLE
        help.reset()
        help.visibility = View.VISIBLE
        showNext()
    }

    private fun showNext() {
        waiting = false
        val total = Brain.total(game)
        if (index >= total) {
            finishRound()
            return
        }
        head.text = progressLine(total)
        bar.progress = index
        stage.removeAllViews()
        if (game == Brain.MEMORY) showBoard(boards[index]) else showQuestion(questions[index])
    }

    private fun progressLine(total: Int): String {
        var line = tr("{0}-daraja · {1} / {2}", level, index + 1, total) + " · " + tr("{0} ta toʻgʻri", correct)
        if (streak >= 3) line += " · " + tr("ketma-ket {0}!", streak)
        return line
    }

    /** A round with answers already given: leaving asks first. */
    private fun playing(): Boolean = !roundOver && index > 0

    @Deprecated("Android 12 and older; newer ones use the callback in onCreate")
    override fun onBackPressed() = GameFrame.leave(this) { playing() }

    private fun answered(right: Boolean) {
        if (right) correct++
        streak = if (right) streak + 1 else 0
        index++
        handler.postDelayed({ if (!isFinishing) showNext() }, NEXT_AFTER_MS)
    }

    // --- Questions with choices ----------------------------------------------------------

    private fun showQuestion(q: Question) {
        val ask = when (game) {
            Brain.ODD -> tr("Qaysi biri ortiqcha?")
            Brain.COLORS -> tr("Harflar qaysi rangda yozilgan?")
            Brain.COMPARE -> tr("Qaysi biri katta? Teng boʻlsa, “=” ni bos.")
            Brain.NEXT -> tr("Keyingi son qaysi?")
            Brain.CLOCK -> if (q.plus > 0) tr("{0} daqiqadan keyin soat necha boʻladi?", q.plus) else tr("Soat necha?")
            Brain.MONEY -> if (q.price > 0) tr("Narxi {0} soʻm. Qancha qaytim beriladi?", Brain.sum(q.price)) else tr("Hammasi qancha soʻm?")
            Brain.ARROWS -> tr("Oʻrtadagi strelka qayerga qarab turibdi?")
            else -> tr("Javobni top")
        }
        stage.addView(Ui.label(this, ask, 16f, R.color.text_second).apply { gravity = Gravity.CENTER_HORIZONTAL })
        stage.addView(Ui.gap(this, 14))
        if (q.prompt.isNotEmpty()) {
            val size = when {
                game == Brain.ARROWS -> if (q.prompt.length > 10) 40f else 48f
                q.prompt.length > 16 -> 30f
                else -> 38f
            }
            stage.addView(Ui.label(this, q.prompt, size, heading = true).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                if (game == Brain.ARROWS) contentDescription = tr("Strelkalar qatori")
            })
            stage.addView(Ui.gap(this, 24))
        }
        if (q.clock >= 0) {
            val face = ClockView(this, q.clock).apply { contentDescription = tr("Soat") }
            val side = Ui.dp(this, 200)
            stage.addView(face, LinearLayout.LayoutParams(side, side).apply { gravity = Gravity.CENTER_HORIZONTAL })
            stage.addView(Ui.gap(this, 20))
        }
        if (q.notes.isNotEmpty()) {
            showNotes(q.notes)
            stage.addView(Ui.gap(this, 20))
        }
        if (game == Brain.COLORS) {
            stage.addView(Ui.label(this, GameArt.colorName(q.word).uppercase(), 46f, heading = true).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                setTextColor(GameArt.COLORS[q.ink])
                contentDescription = tr("{0} soʻzi, {1} rangda", GameArt.colorName(q.word), GameArt.colorName(q.ink))
            })
            stage.addView(Ui.gap(this, 24))
        }
        val tiles = ArrayList<View>()
        val columns = when {
            game == Brain.COMPARE -> 3
            game == Brain.COLORS && q.options.size == 3 -> 3
            game == Brain.COLORS && q.options.size == 5 -> 3
            game == Brain.ARROWS && q.options.size == 4 -> 4
            else -> 2
        }
        var timer: ProgressBar? = null
        val pressed: (Int) -> Unit = { chosen ->
            if (!waiting) {
                waiting = true
                handler.removeCallbacksAndMessages(null)
                timer?.visibility = View.INVISIBLE
                mark(tiles, q.answer, chosen)
                answered(chosen == q.answer)
            }
        }
        for ((i, option) in q.options.withIndex()) {
            tiles.add(tile(option, i) { pressed(i) })
        }
        grid(tiles, columns)
        // Yordam: one wrong answer fades out; two answers always stay.
        help.onHint = hint@{
            if (waiting) return@hint false
            val left = tiles.indices.filter { it != q.answer && tiles[it].isEnabled }
            if (left.size + 1 <= 2) return@hint false
            val gone = tiles[left.random()]
            gone.isEnabled = false
            gone.isClickable = false
            gone.animate().alpha(0.2f).setDuration(250).start()
            true
        }
        if (q.seconds > 0) {
            val clock = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
                max = q.seconds * 10
                progress = q.seconds * 10
                progressDrawable.setTint(this@GameActivity.getColor(R.color.saffron))
            }
            timer = clock
            stage.addView(Ui.gap(this, 16))
            stage.addView(clock, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 6)))
            val tick = object : Runnable {
                override fun run() {
                    if (waiting || isFinishing) return
                    clock.progress = clock.progress - 1
                    if (clock.progress <= 0) {
                        waiting = true
                        mark(tiles, q.answer, -1)
                        answered(false)
                    } else {
                        handler.postDelayed(this, 100)
                    }
                }
            }
            handler.postDelayed(tick, 100)
        }
    }

    /** Pul sanash: the notes and coins, three to a row, each in the colour of its value. */
    private fun showNotes(notes: List<Int>) {
        val gap = Ui.dp(this, 8)
        for (start in notes.indices step 3) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_HORIZONTAL
            }
            for (value in notes.subList(start, minOf(notes.size, start + 3))) {
                val note = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    background = GradientDrawable().apply {
                        cornerRadius = Ui.dp(this@GameActivity, if (value < 1_000) 40 else 10).toFloat()
                        setColor(GameArt.noteColor(value))
                    }
                    setPadding(gap, gap, gap, gap)
                    contentDescription = tr("{0} soʻm", Brain.sum(value))
                }
                note.addView(Ui.label(this, Brain.sum(value), 20f, heading = true).apply {
                    gravity = Gravity.CENTER
                    setTextColor(0xFFFFFFFF.toInt())
                })
                note.addView(Ui.label(this, tr("soʻm"), 12f).apply {
                    gravity = Gravity.CENTER
                    setTextColor(0xE6FFFFFF.toInt())
                })
                row.addView(note, LinearLayout.LayoutParams(Ui.dp(this, 96), Ui.dp(this, 64)).apply {
                    leftMargin = gap / 2
                    rightMargin = gap / 2
                })
            }
            stage.addView(row)
            stage.addView(Ui.gap(this, 8))
        }
    }

    /** One choice: a number, an expression, a shape or a colour. */
    private fun tile(option: Choice, index: Int, onTap: () -> Unit): View {
        val box = Square(this)
        box.background = Ui.rounded(this, R.color.card, 16)
        when {
            option.shape >= 0 -> {
                box.addView(ShapeView(this, option.shape, GameArt.COLORS[option.color]))
                box.contentDescription = "${GameArt.colorName(option.color)} ${GameArt.shapeName(option.shape)}"
            }
            option.color >= 0 && option.text.isEmpty() -> {
                val swatch = View(this).apply { background = GradientDrawable().apply {
                    cornerRadius = Ui.dp(this@GameActivity, 14).toFloat()
                    setColor(GameArt.COLORS[option.color])
                } }
                val inset = Ui.dp(this, 12)
                box.addView(swatch, android.widget.FrameLayout.LayoutParams(
                    android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
                    android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
                ).apply { setMargins(inset, inset, inset, inset) })
                box.contentDescription = GameArt.colorName(option.color)
            }
            else -> {
                val size = when {
                    option.text.length > 10 -> 17f
                    option.text.length > 6 -> 21f
                    else -> 30f
                }
                box.addView(Ui.label(this, option.text, size, heading = true).apply { gravity = Gravity.CENTER },
                    android.widget.FrameLayout.LayoutParams(
                        android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
                        android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
                    ))
            }
        }
        box.tag = index
        Ui.tap(box, 16, onClick = onTap)
        return box
    }

    /** Green on the right answer; red on a wrong one that was pressed. */
    private fun mark(tiles: List<View>, answer: Int, chosen: Int) {
        tiles.getOrNull(answer)?.background = edged(0xFF1F9D55.toInt())
        if (chosen >= 0 && chosen != answer) tiles.getOrNull(chosen)?.background = edged(getColor(R.color.danger))
    }

    private fun edged(color: Int) = Ui.rounded(this, R.color.card, 16).apply { setStroke(Ui.dp(this@GameActivity, 4), color) }

    private fun grid(tiles: List<View>, columns: Int) {
        val gap = Ui.dp(this, 10)
        for (start in tiles.indices step columns) {
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            for (column in 0 until columns) {
                val view = tiles.getOrNull(start + column) ?: View(this)
                row.addView(view, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    if (column > 0) leftMargin = gap
                })
            }
            stage.addView(row)
            stage.addView(Ui.gap(this, 10))
        }
    }

    // --- Yodda tut -----------------------------------------------------------------------

    /**
     * Xotira: the lit squares show, go dark, then the child taps them. A wrong square is marked
     * and the board goes on (until [MEMORY_MISSES] wrong ones): the child sees the mistake and
     * may still remember the rest. Yordam lights one square still to find for a moment. The board
     * counts as right with at most one slip (a wrong square or a hint).
     */
    private fun showBoard(board: Board) {
        val hint = Ui.label(this, tr("Yonayotgan kataklarni yodda tut"), 16f, R.color.text_second).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }
        stage.addView(hint)
        stage.addView(Ui.gap(this, 16))
        val cells = ArrayList<View>()
        val tapped = HashSet<Int>()
        var open = false
        var misses = 0
        val hintsAtStart = help.used
        fun found() = tapped.count { it in board.lit }
        fun end(right: Boolean) {
            waiting = true
            answered(right)
        }
        for (i in 0 until board.size * board.size) {
            val cell = Square(this)
            cell.background = Ui.rounded(this, if (i in board.lit) R.color.brand else R.color.card, 12)
            cell.contentDescription = tr("Katak {0}", i + 1)
            Ui.tap(cell, 12) {
                if (!open || waiting || i in tapped) return@tap
                tapped.add(i)
                if (i in board.lit) {
                    cell.background = Ui.rounded(this, R.color.brand, 12)
                    if (found() == board.lit.size) {
                        val slips = misses + (help.used - hintsAtStart)
                        hint.text = if (slips == 0) tr("Toʻgʻri!") else tr("Hammasini topding!")
                        end(slips <= 1)
                    } else {
                        hint.text = tr("Yana {0} ta katak qoldi", board.lit.size - found())
                    }
                } else {
                    misses++
                    cell.background = edged(this@GameActivity.getColor(R.color.danger))
                    if (misses >= MEMORY_MISSES) {
                        // Show where they were.
                        for (j in board.lit) {
                            if (j !in tapped) cells[j].background = Ui.rounded(this, R.color.brand_tint, 12)
                        }
                        hint.text = tr("Bu yerda emas edi. Qolganlari shu yerda edi")
                        end(false)
                    } else {
                        hint.text = tr("Bu yerda emas edi. Davom et: yana {0} ta katak qoldi", board.lit.size - found())
                    }
                }
            }
            cells.add(cell)
        }
        grid(cells, board.size)
        help.onHint = hint@{
            if (!open || waiting) return@hint false
            val still = board.lit.filter { it !in tapped }
            if (still.isEmpty()) return@hint false
            val shown = still.random()
            val cell = cells[shown]
            cell.background = Ui.rounded(this, R.color.saffron_tint, 12)
            handler.postDelayed({
                if (!isFinishing && !waiting && shown !in tapped) cell.background = Ui.rounded(this, R.color.card, 12)
            }, 700)
            true
        }
        handler.postDelayed({
            if (isFinishing) return@postDelayed
            for (cell in cells) cell.background = Ui.rounded(this, R.color.card, 12)
            hint.text = tr("Endi oʻsha {0} ta katakni bos", board.lit.size)
            open = true
        }, board.showMs)
    }

    // --- The end of the round ------------------------------------------------------------

    private fun finishRound() {
        val total = Brain.total(game)
        val seconds = ((SystemClock.elapsedRealtime() - startedAt) / 1000).toInt()
        bar.progress = total
        help.visibility = View.GONE
        head.text = tr("{0}-daraja", level)
        roundOver = true
        RoundEnd.show(this, stage, game, level, correct, total, seconds, adultFamily = adultFamily, choose = { pick() }) { start(it) }
    }
}
