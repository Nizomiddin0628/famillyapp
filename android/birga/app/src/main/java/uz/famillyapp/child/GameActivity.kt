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
    }

    private val handler = Handler(Looper.getMainLooper())
    private lateinit var game: String
    private var level = 1
    private var questions: List<Question> = emptyList()
    private var boards: List<Board> = emptyList()
    private var index = 0
    private var correct = 0
    private var startedAt = 0L
    /** An answer was given and the next question is on its way: further taps do nothing. */
    private var waiting = false

    private lateinit var head: TextView
    private lateinit var bar: ProgressBar
    private lateinit var stage: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        game = intent.getStringExtra(GAME)?.takeIf { it in Brain.GAMES } ?: Brain.COUNT
        val page = Ui.page(this)
        page.addView(Ui.label(this, GameArt.name(game), 22f, heading = true))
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
        start()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    private fun start() {
        handler.removeCallbacksAndMessages(null)
        level = Games.state(this).level(game)
        val random = Random(System.nanoTime())
        if (game == Brain.MEMORY) boards = Brain.boards(level, random) else questions = Brain.round(game, level, random)
        index = 0
        correct = 0
        startedAt = SystemClock.elapsedRealtime()
        bar.visibility = View.VISIBLE
        showNext()
    }

    private fun showNext() {
        waiting = false
        val total = Brain.total(game)
        if (index >= total) {
            finishRound()
            return
        }
        head.text = tr("{0}-daraja · {1} / {2}", level, index + 1, total)
        bar.progress = index
        stage.removeAllViews()
        if (game == Brain.MEMORY) showBoard(boards[index]) else showQuestion(questions[index])
    }

    private fun answered(right: Boolean) {
        if (right) correct++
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
            else -> tr("Javobni top")
        }
        stage.addView(Ui.label(this, ask, 16f, R.color.text_second).apply { gravity = Gravity.CENTER_HORIZONTAL })
        stage.addView(Ui.gap(this, 14))
        if (q.prompt.isNotEmpty()) {
            stage.addView(Ui.label(this, q.prompt, if (q.prompt.length > 16) 30f else 38f, heading = true).apply {
                gravity = Gravity.CENTER_HORIZONTAL
            })
            stage.addView(Ui.gap(this, 24))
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

    private fun showBoard(board: Board) {
        val hint = Ui.label(this, tr("Yonayotgan kataklarni yodda tut"), 16f, R.color.text_second).apply {
            gravity = Gravity.CENTER_HORIZONTAL
        }
        stage.addView(hint)
        stage.addView(Ui.gap(this, 16))
        val cells = ArrayList<View>()
        val tapped = HashSet<Int>()
        var open = false
        for (i in 0 until board.size * board.size) {
            val cell = Square(this)
            cell.background = Ui.rounded(this, if (i in board.lit) R.color.brand else R.color.card, 12)
            cell.contentDescription = tr("Katak {0}", i + 1)
            Ui.tap(cell, 12) {
                if (!open || waiting || i in tapped) return@tap
                tapped.add(i)
                if (i in board.lit) {
                    cell.background = Ui.rounded(this, R.color.brand, 12)
                    if (tapped.count { it in board.lit } == board.lit.size) {
                        waiting = true
                        hint.text = tr("Toʻgʻri!")
                        answered(true)
                    }
                } else {
                    waiting = true
                    cell.background = edged(this@GameActivity.getColor(R.color.danger))
                    // Show where they were.
                    for (j in board.lit) {
                        if (j !in tapped) cells[j].background = Ui.rounded(this, R.color.brand_tint, 12)
                    }
                    hint.text = tr("Bu yerda emas edi")
                    answered(false)
                }
            }
            cells.add(cell)
        }
        grid(cells, board.size)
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
        val before = level
        val state = Games.state(this)
        val worth = Games.finish(this, game, level, correct, total, seconds)
        val after = Games.state(this).level(game)
        bar.progress = total
        head.text = tr("{0}-daraja", before)
        stage.removeAllViews()

        val card = Ui.card(this, radiusDp = 20)
        card.gravity = Gravity.CENTER_HORIZONTAL
        card.addView(Ui.label(this, tr("{0} / {1}", correct, total), 44f, heading = true).apply { gravity = Gravity.CENTER })
        card.addView(Ui.label(this, tr("toʻgʻri javob"), 14f, R.color.text_second).apply { gravity = Gravity.CENTER })
        card.addView(Ui.gap(this, 12))
        val praise = when {
            correct == total -> tr("Barakalla! Hammasi toʻgʻri.")
            Brain.passed(correct, total) -> tr("Zoʻr natija!")
            else -> tr("Yana urinib koʻr, har safar yaxshiroq chiqadi.")
        }
        card.addView(Ui.label(this, praise, 18f, weight = 600).apply { gravity = Gravity.CENTER })
        val levelLine = when {
            seconds < Brain.shortest(game, total) -> tr("Juda tez boʻldi: bu safar hisobga olinmadi.")
            after > before -> tr("Yangi daraja: {0}", after)
            after < before -> tr("Keyingi safar biroz osonroq boʻladi.")
            else -> tr("Daraja: {0}", after)
        }
        card.addView(Ui.label(this, levelLine, 15f, R.color.text_second).apply { gravity = Gravity.CENTER })
        val pointsLine = when {
            worth > 0 -> tr("+{0} ball", worth)
            Brain.passed(correct, total) && state.enabled && state.dailyPoints > 0 && state.pointsLeft == 0 ->
                tr("Bugungi oʻyin ballari allaqachon yigʻilgan.")
            else -> ""
        }
        if (pointsLine.isNotEmpty()) {
            card.addView(Ui.gap(this, 10))
            card.addView(Ui.label(this, pointsLine, if (worth > 0) 22f else 14f, if (worth > 0) R.color.saffron_text else R.color.text_second, weight = 700).apply {
                gravity = Gravity.CENTER
            })
        }
        stage.addView(card)
        stage.addView(Ui.gap(this, 16))
        stage.addView(Ui.button(this, tr("Yana oʻynash")) { start() })
        stage.addView(Ui.gap(this, 10))
        stage.addView(Ui.button(this, tr("Boshqa oʻyin"), primary = false) { finish() })
    }
}
