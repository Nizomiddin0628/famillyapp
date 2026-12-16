package uz.famillyapp.child

import uz.famillyapp.tr

import uz.famillyapp.BaseActivity
import uz.famillyapp.R
import uz.famillyapp.Ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.random.Random

/**
 * Jumboqlar: one round of a puzzle (Puzzles.kt). Two boards (one in Juftini top); a wrong move is
 * not kept and counts as a mistake. The round scores 10 less the mistakes and goes to the server
 * like every game (RoundEnd, Games.finish): levels, points, the parents' report and the daily limit.
 */
class PuzzleActivity : BaseActivity() {

    companion object {
        const val GAME = "game"
        private const val NEXT_BOARD_MS = 900L
        private const val WRONG_MS = 500L
    }

    private val handler = Handler(Looper.getMainLooper())
    private lateinit var game: String
    private var level = 1
    private var board = 0
    private var mistakes = 0
    private var startedAt = 0L
    private var done = false
    /** The result card is on the screen. */
    private var roundOver = false

    private lateinit var head: TextView
    private lateinit var hint: TextView
    private lateinit var stage: LinearLayout
    private lateinit var help: HintButton

    // Kichik sudoku and Ikki rang.
    private var grid: Grid? = null
    // Raqamli yoʻl.
    private var trail: Trail? = null
    private var lastTouched = -1
    // Juftini top.
    private var cards: List<Int> = emptyList()
    private var misses = 0

    private var view: BoardView? = null

    /** A parent playing the family game in the parents' app ([AdultPlay]); null for the child. */
    private val adultFamily by lazy { intent.getStringExtra(AdultPlay.EXTRA) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        game = intent.getStringExtra(GAME)?.takeIf { it in Brain.PUZZLES } ?: Brain.SUDOKU
        val page = Ui.page(this)
        page.addView(GameFrame.header(this, GameArt.name(game)) { playing() })
        GameFrame.catchBack(this) { playing() }
        head = Ui.label(this, "", 14f, R.color.text_second)
        page.addView(head)
        page.addView(Ui.gap(this, 10))
        hint = Ui.label(this, "", 15f, R.color.text_second).apply { accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE }
        page.addView(hint)
        page.addView(Ui.gap(this, 16))
        stage = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        page.addView(stage)
        help = HintButton(this)
        page.addView(help, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            topMargin = Ui.dp(this@PuzzleActivity, 20)
        })
        pick()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    private fun rules(): String = when (game) {
        Brain.SUDOKU -> tr("Har qator, ustun va qalin chiziqli qutida har raqam bir marta boʻlsin. Katakni tanla, keyin raqamni bos.")
        Brain.BINARY -> tr("Har qator va ustunda ikki rang teng boʻlsin, bir xil rang uchtasi yonma-yon tushmasin. Katakni tanla, keyin rangni bos.")
        Brain.PATH -> tr("1 dan boshlab barmogʻingni yurgiz: raqamlarni tartib bilan ulab, hamma katakdan bir martadan oʻt. Eng katta raqam oxirida.")
        else -> tr("Ikkita kartani och. Rasmi bir xil boʻlsa, ochiq qoladi.")
    }

    private fun current(): Int = adultFamily?.let { AdultPlay.level(this, game) } ?: Games.state(this).level(game)

    /** Before a round: the puzzle's card, how it is solved and the ten levels to choose from. */
    private fun pick() {
        handler.removeCallbacksAndMessages(null)
        roundOver = true
        head.text = ""
        hint.text = ""
        help.visibility = View.GONE
        stage.removeAllViews()
        stage.addView(GameFrame.picker(this, game, current(), rules(), adult = adultFamily != null) { start(it) })
    }

    private fun start(chosen: Int = current()) {
        handler.removeCallbacksAndMessages(null)
        level = chosen
        board = 0
        mistakes = 0
        done = false
        roundOver = false
        startedAt = SystemClock.elapsedRealtime()
        help.reset()
        help.visibility = View.VISIBLE
        newBoard()
    }

    private fun showHead() {
        head.text = tr("{0}-daraja · {1} / {2}", level, board + 1, Puzzles.boards(game)) + " · " + tr("Xatolar: {0}", mistakes)
    }

    private fun newBoard() {
        done = false
        stage.removeAllViews()
        hint.text = rules()
        showHead()
        val random = Random(System.nanoTime())
        when (game) {
            Brain.PAIRS -> showPairs(Puzzles.pairs(level, random))
            Brain.PATH -> showPath(Puzzles.path(level, random))
            Brain.BINARY -> showGrid(Puzzles.binary(level, random))
            else -> showGrid(Puzzles.sudoku(level, random))
        }
    }

    private fun mistake(text: String) {
        mistakes++
        hint.text = text
        showHead()
    }

    private fun boardDone() {
        if (done) return
        done = true
        board++
        hint.text = tr("Toʻgʻri! Barakalla.")
        handler.postDelayed({
            if (isFinishing) return@postDelayed
            if (board >= Puzzles.boards(game)) finishRound() else newBoard()
        }, NEXT_BOARD_MS)
    }

    /** A round some seconds in: leaving asks first. Just opened or on the result card: leaves at once. */
    private fun playing(): Boolean = !roundOver && (board > 0 || mistakes > 0 || SystemClock.elapsedRealtime() - startedAt > 8_000)

    @Deprecated("Android 12 and older; newer ones use the callback in onCreate")
    override fun onBackPressed() = GameFrame.leave(this) { playing() }

    private fun finishRound() {
        roundOver = true
        help.visibility = View.GONE
        val seconds = ((SystemClock.elapsedRealtime() - startedAt) / 1000).toInt()
        // Two hints weigh as much as one mistake.
        val correct = Puzzles.score(mistakes + help.used / 2)
        head.text = tr("{0}-daraja", level)
        hint.text = ""
        RoundEnd.show(
            this, stage, game, level, correct, Brain.QUESTIONS, seconds,
            score = tr("{0} / {1}", correct, Brain.QUESTIONS),
            scoreLine = (if (mistakes == 0) tr("bitta ham xato yoʻq") else tr("{0} ta xato", mistakes)) +
                if (help.used > 0) " · " + tr("{0} marta yordam", help.used) else "",
            adultFamily = adultFamily,
            choose = { pick() },
        ) { start(it) }
    }

    // --- Kichik sudoku and Ikki rang -----------------------------------------------------------

    private fun showGrid(g: Grid) {
        grid = g
        val binary = game == Brain.BINARY
        val values = IntArray(g.size * g.size) { if (it in g.given) g.solution[it] else if (binary) -1 else 0 }
        val boardView = BoardView(this, g.size) { cell, _ -> select(cell) }
        boardView.kind = if (binary) BoardView.BINARY else BoardView.SUDOKU
        boardView.values = values
        boardView.given = g.given
        boardView.boxRows = g.boxRows
        boardView.boxCols = g.boxCols
        boardView.contentDescription = rules()
        view = boardView
        stage.addView(boardView, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        stage.addView(Ui.gap(this, 18))

        val palette = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val choices = if (binary) listOf(0, 1) else (1..g.size).toList()
        for ((i, value) in choices.withIndex()) {
            val key = Square(this)
            key.background = Ui.rounded(this, R.color.card, 14)
            if (binary) {
                key.addView(ShapeView(this, 0, binaryColor(value)))
                key.contentDescription = GameArt.colorName(if (value == 0) 1 else 3)
            } else {
                key.addView(Ui.label(this, value.toString(), 26f, heading = true).apply { gravity = Gravity.CENTER },
                    android.widget.FrameLayout.LayoutParams(
                        android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
                        android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
                    ))
            }
            Ui.tap(key, 14) { place(value) }
            palette.addView(key, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                if (i > 0) leftMargin = Ui.dp(this@PuzzleActivity, 8)
            })
        }
        if (binary) {
            // Two keys would be huge: keep them the size of four, in the middle.
            palette.addView(View(this), 0, LinearLayout.LayoutParams(0, 1, 1f))
            palette.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        }
        stage.addView(palette)
        // Yordam: the chosen empty square (or any empty one) gets its answer.
        help.onHint = hint@{
            val v = view ?: return@hint false
            if (done) return@hint false
            val empty = if (binary) -1 else 0
            val cell = v.selected.takeIf { it >= 0 && v.values[it] == empty }
                ?: v.values.indices.filter { v.values[it] == empty }.randomOrNull()
                ?: return@hint false
            place(g.solution[cell], cell)
            true
        }
    }

    private fun select(cell: Int) {
        val g = grid ?: return
        val v = view ?: return
        val empty = if (game == Brain.BINARY) -1 else 0
        if (!done && cell !in g.given && v.values[cell] == empty) {
            v.selected = cell
            v.invalidate()
        }
    }

    private fun binaryColor(value: Int): Int = GameArt.COLORS[if (value == 0) 1 else 3]

    private fun place(value: Int, at: Int = -1) {
        val g = grid ?: return
        val v = view ?: return
        if (done) return
        val cell = if (at >= 0) at else v.selected
        if (cell < 0) {
            hint.text = tr("Avval boʻsh katakni tanla.")
            return
        }
        if (g.solution[cell] == value) {
            v.values[cell] = value
            v.selected = -1
            v.invalidate()
            val empty = if (game == Brain.BINARY) -1 else 0
            if (v.values.none { it == empty }) boardDone() else hint.text = rules()
        } else {
            v.wrong = cell
            v.invalidate()
            mistake(if (game == Brain.BINARY) tr("Bu yerga boshqa rang kerak. Qatorlarni sanab koʻr.") else tr("Bu yerga boshqa raqam kerak. Qator, ustun va qutini tekshir."))
            handler.postDelayed({ v.wrong = -1; v.invalidate() }, WRONG_MS)
        }
    }

    // --- Raqamli yoʻl --------------------------------------------------------------------------

    private fun showPath(t: Trail) {
        trail = t
        lastTouched = -1
        val boardView = BoardView(this, t.size) { cell, down -> step(cell, down) }
        boardView.kind = BoardView.PATH
        boardView.marks = t.marks
        boardView.contentDescription = rules()
        view = boardView
        stage.addView(boardView, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        stage.addView(Ui.gap(this, 18))
        // Yordam: the line goes one square further along an answer (from where it still agrees).
        help.onHint = hint@{
            if (done) return@hint false
            val drawn = boardView.drawn
            var same = 0
            while (same < drawn.size && same < t.line.size && drawn[same] == t.line[same]) same++
            if (same >= t.line.size) return@hint false
            while (drawn.size > same) drawn.removeAt(drawn.size - 1)
            drawn.add(t.line[same])
            boardView.invalidate()
            if (drawn.size == t.size * t.size && Puzzles.pathSolved(t, drawn)) boardDone()
            true
        }
        stage.addView(Ui.button(this, tr("Boshidan boshlash"), primary = false) {
            if (!done) {
                boardView.drawn.clear()
                boardView.invalidate()
                hint.text = rules()
            }
        })
    }

    private fun step(cell: Int, down: Boolean) {
        val t = trail ?: return
        val v = view ?: return
        if (done) return
        if (down) lastTouched = -1
        if (cell == lastTouched) return
        lastTouched = cell
        val drawn = v.drawn
        val at = drawn.indexOf(cell)
        when {
            at >= 0 -> {
                // Back onto the line: it goes back to that cell.
                while (drawn.size > at + 1) drawn.removeAt(drawn.size - 1)
            }
            Puzzles.pathStep(t, drawn, cell) -> drawn.add(cell)
            drawn.isEmpty() -> {
                if (down) hint.text = tr("1 raqamidan boshla.")
                return
            }
            t.marks.containsKey(cell) && cell in Puzzles.neighbours(drawn.last(), t.size) -> {
                v.wrong = cell
                handler.postDelayed({ v.wrong = -1; v.invalidate() }, WRONG_MS)
                mistake(if (t.marks[cell] == t.last) tr("Eng katta raqam oxirida: avval qolgan kataklardan oʻt.") else tr("Raqamlarni tartib bilan ula: avval {0}.", (drawn.mapNotNull { t.marks[it] }.maxOrNull() ?: 0) + 1))
            }
            else -> return
        }
        v.invalidate()
        if (drawn.size == t.size * t.size && Puzzles.pathSolved(t, drawn)) boardDone()
    }

    // --- Juftini top ---------------------------------------------------------------------------

    private fun showPairs(list: List<Int>) {
        cards = list
        misses = 0
        val (pairs, columns) = Puzzles.pairsAt(level)
        val open = ArrayList<Int>()
        val found = HashSet<Int>()
        val tiles = ArrayList<Square>()
        fun face(i: Int, up: Boolean) {
            val tile = tiles[i]
            tile.removeAllViews()
            if (up) {
                tile.background = Ui.rounded(this, R.color.card, 12)
                val picture = cards[i]
                tile.addView(ShapeView(this, picture / 5, GameArt.COLORS[picture % 5]))
                tile.contentDescription = "${GameArt.colorName(picture % 5)} ${GameArt.shapeName(picture / 5)}"
            } else {
                tile.background = Ui.rounded(this, R.color.violet_tint, 12)
                tile.contentDescription = tr("Yopiq karta {0}", i + 1)
            }
        }
        for (i in cards.indices) {
            val tile = Square(this)
            tiles.add(tile)
            Ui.tap(tile, 12) {
                if (done || i in found || i in open || open.size == 2) return@tap
                open.add(i)
                face(i, true)
                if (open.size == 2) {
                    val (a, b) = open
                    if (cards[a] == cards[b]) {
                        found.add(a)
                        found.add(b)
                        open.clear()
                        tiles[a].background = Ui.rounded(this, R.color.teal_tint, 12)
                        tiles[b].background = Ui.rounded(this, R.color.teal_tint, 12)
                        if (found.size == cards.size) {
                            mistakes += Puzzles.pairMistakes(pairs, misses)
                            showHead()
                            boardDone()
                        }
                    } else {
                        misses++
                        val over = Puzzles.pairMistakes(pairs, misses)
                        hint.text = if (over > 0) tr("Ortiqcha urinishlar: {0}", over) else rules()
                        handler.postDelayed({
                            if (isFinishing) return@postDelayed
                            face(a, false)
                            face(b, false)
                            open.clear()
                        }, 800)
                    }
                }
            }
            face(i, false)
        }
        // Yordam: one pair still hidden shows itself for a moment.
        help.onHint = hint@{
            if (done || open.isNotEmpty()) return@hint false
            val left = cards.indices.filter { it !in found }
            val a = left.randomOrNull() ?: return@hint false
            val b = left.firstOrNull { it != a && cards[it] == cards[a] } ?: return@hint false
            face(a, true)
            face(b, true)
            open.add(a)
            open.add(b)
            handler.postDelayed({
                if (isFinishing) return@postDelayed
                face(a, false)
                face(b, false)
                open.clear()
            }, 1_000)
            true
        }
        val gap = Ui.dp(this, 8)
        for (start in tiles.indices step columns) {
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            for (column in 0 until columns) {
                val tile = tiles.getOrNull(start + column) ?: View(this)
                row.addView(tile, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    if (column > 0) leftMargin = gap
                })
            }
            stage.addView(row)
            stage.addView(Ui.gap(this, 8))
        }
    }
}

/**
 * The board of Kichik sudoku, Ikki rang and Raqamli yoʻl, drawn in one view: square, with a
 * cell under the finger reported to [onCell] (down = the finger just touched).
 */
@SuppressLint("ViewConstructor")
class BoardView(context: Context, private val size: Int, private val onCell: (Int, Boolean) -> Unit) : View(context) {
    companion object {
        const val SUDOKU = 0
        const val BINARY = 1
        const val PATH = 2
    }

    var kind = SUDOKU
    var values = IntArray(size * size)
    var given: Set<Int> = emptySet()
    var boxRows = 0
    var boxCols = 0
    var selected = -1
    var wrong = -1
    var marks: Map<Int, Int> = emptyMap()
    val drawn = ArrayList<Int>()

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val card = context.getColor(R.color.card)
    private val tint = context.getColor(R.color.brand_tint)
    private val brand = context.getColor(R.color.brand)
    private val ink = context.getColor(R.color.text)
    private val danger = context.getColor(R.color.danger)
    private val onBrand = context.getColor(R.color.on_brand)
    private val gap = Ui.dp(context, 4).toFloat()

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        setMeasuredDimension(w, w)
    }

    private fun cellSize(): Float = (width - gap * (size + 1)) / size
    private fun left(cell: Int): Float = gap + (cell % size) * (cellSize() + gap)
    private fun top(cell: Int): Float = gap + (cell / size) * (cellSize() + gap)

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                val step = cellSize() + gap
                val col = ((event.x - gap / 2) / step).toInt()
                val row = ((event.y - gap / 2) / step).toInt()
                if (event.x >= 0 && event.y >= 0 && col in 0 until size && row in 0 until size) {
                    onCell(row * size + col, event.actionMasked == MotionEvent.ACTION_DOWN)
                }
                if (event.actionMasked == MotionEvent.ACTION_DOWN) parent?.requestDisallowInterceptTouchEvent(true)
                return true
            }
            MotionEvent.ACTION_UP -> {
                performClick()
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    override fun onDraw(canvas: Canvas) {
        val c = cellSize()
        val radius = c * 0.16f
        paint.typeface = Typeface.DEFAULT_BOLD
        paint.textAlign = Paint.Align.CENTER
        paint.textSize = c * 0.5f
        for (cell in 0 until size * size) {
            val x = left(cell)
            val y = top(cell)
            paint.style = Paint.Style.FILL
            paint.color = when {
                cell == wrong -> danger
                kind == PATH && cell in drawn -> if (cell == drawn.last()) brand else tint
                kind == SUDOKU && cell in given -> tint
                else -> card
            }
            canvas.drawRoundRect(RectF(x, y, x + c, y + c), radius, radius, paint)
            if (cell == selected) {
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = gap
                paint.color = brand
                canvas.drawRoundRect(RectF(x + gap / 2, y + gap / 2, x + c - gap / 2, y + c - gap / 2), radius, radius, paint)
            }
        }
        when (kind) {
            SUDOKU -> drawSudoku(canvas, c)
            BINARY -> for (cell in values.indices) {
                if (values[cell] < 0) continue
                paint.style = Paint.Style.FILL
                paint.color = GameArt.COLORS[if (values[cell] == 0) 1 else 3]
                canvas.drawCircle(left(cell) + c / 2, top(cell) + c / 2, c * 0.32f, paint)
                if (cell in given) {
                    // A given colour has a dot, so the child sees it cannot change.
                    paint.color = card
                    canvas.drawCircle(left(cell) + c / 2, top(cell) + c / 2, c * 0.07f, paint)
                }
            }
            else -> drawPath(canvas, c)
        }
    }

    private fun drawSudoku(canvas: Canvas, c: Float) {
        for (cell in values.indices) {
            if (values[cell] == 0) continue
            paint.style = Paint.Style.FILL
            paint.color = if (cell in given) ink else brand
            val y = top(cell) + c / 2 - (paint.descent() + paint.ascent()) / 2
            canvas.drawText(values[cell].toString(), left(cell) + c / 2, y, paint)
        }
        // The boxes: thicker lines between them.
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = gap * 0.8f
        paint.strokeCap = Paint.Cap.ROUND
        paint.color = ink
        if (boxCols > 0) for (col in boxCols until size step boxCols) {
            val x = col * (c + gap) + gap / 2
            canvas.drawLine(x, gap, x, height - gap, paint)
        }
        if (boxRows > 0) for (row in boxRows until size step boxRows) {
            val y = row * (c + gap) + gap / 2
            canvas.drawLine(gap, y, width - gap, y, paint)
        }
    }

    private fun drawPath(canvas: Canvas, c: Float) {
        if (drawn.size > 1) {
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = c * 0.22f
            paint.strokeCap = Paint.Cap.ROUND
            paint.strokeJoin = Paint.Join.ROUND
            paint.color = brand
            val line = android.graphics.Path()
            drawn.forEachIndexed { i, cell ->
                val x = left(cell) + c / 2
                val y = top(cell) + c / 2
                if (i == 0) line.moveTo(x, y) else line.lineTo(x, y)
            }
            canvas.drawPath(line, paint)
        }
        paint.textSize = c * 0.4f
        for ((cell, number) in marks) {
            val x = left(cell) + c / 2
            val y = top(cell) + c / 2
            paint.style = Paint.Style.FILL
            paint.color = if (cell in drawn) brand else ink
            canvas.drawCircle(x, y, c * 0.3f, paint)
            paint.color = if (cell in drawn) onBrand else card
            canvas.drawText(number.toString(), x, y - (paint.descent() + paint.ascent()) / 2, paint)
        }
    }
}
