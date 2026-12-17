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
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.random.Random

/**
 * Tezkor oʻyinlar (Arcade.kt): Tartib bilan bos and Yulduz ushla. The level picker first, as in
 * every game; then the board, a running clock and the score; at the end the stars ([RoundEnd]),
 * and the round goes to the server like every game (Games.finish). Leaving the screen in the
 * middle of a round ends it uncounted: back here, the level picker.
 */
class ArcadeActivity : BaseActivity() {

    companion object {
        const val GAME = "game"
        private const val NEXT_BOARD_MS = 700L
        private const val READY_MS = 1_200L
    }

    private val handler = Handler(Looper.getMainLooper())
    private lateinit var game: String
    private var level = 1
    private var startedAt = 0L
    private var roundOver = true

    private lateinit var head: TextView
    private lateinit var hint: TextView
    private lateinit var stage: LinearLayout

    // Tartib bilan bos.
    private var boardIndex = 0
    private var mistakes = 0
    private var order: OrderBoard? = null
    private var orderView: OrderView? = null
    private var nextAt = 0

    // Yulduz ushla.
    private var items: List<CatchItem> = emptyList()
    private var itemIndex = -1
    private var right = 0
    private var stars = 0
    private var tapped = false
    private var catchView: CatchView? = null

    private val clock = object : Runnable {
        override fun run() {
            if (roundOver) return
            showHead()
            handler.postDelayed(this, 500L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        game = intent.getStringExtra(GAME)?.takeIf { it in Brain.ARCADE } ?: Brain.ORDER
        val page = Ui.page(this)
        page.addView(GameFrame.header(this, GameArt.name(game)) { playing() })
        GameFrame.catchBack(this) { playing() }
        head = Ui.label(this, "", 15f, R.color.brand_text, weight = 600)
        page.addView(head)
        page.addView(Ui.gap(this, 8))
        hint = Ui.label(this, "", 17f, weight = 600).apply { accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE }
        page.addView(hint)
        page.addView(Ui.gap(this, 14))
        stage = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        page.addView(stage)
        pick()
    }

    override fun onPause() {
        // A round needs the eyes on it: away from the screen, it ends uncounted.
        if (!roundOver) pick()
        super.onPause()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    private fun rules(): String = when (game) {
        Brain.CATCH -> tr("Teshiklardan yulduz va bomba chiqadi. Yulduzni tez bos, bombaga tegma! Har biri bir lahzaga chiqadi.")
        else -> tr("Sonlar aralashib ketgan. Ularni tartib bilan, imkon qadar tez bos. Xato bosish ball kamaytiradi.")
    }

    private fun current(): Int = Games.state(this).level(game)

    private fun pick() {
        handler.removeCallbacksAndMessages(null)
        roundOver = true
        head.text = ""
        hint.text = ""
        stage.removeAllViews()
        stage.addView(GameFrame.picker(this, game, current(), rules()) { start(it) })
    }

    private fun start(chosen: Int) {
        handler.removeCallbacksAndMessages(null)
        level = chosen
        mistakes = 0
        boardIndex = 0
        right = 0
        stars = 0
        itemIndex = -1
        roundOver = false
        startedAt = SystemClock.elapsedRealtime()
        stage.removeAllViews()
        if (game == Brain.CATCH) startCatch() else newBoard()
        handler.post(clock)
    }

    private fun playing(): Boolean = !roundOver

    @Deprecated("Android 12 and older; newer ones use the callback in onCreate")
    override fun onBackPressed() = GameFrame.leave(this) { playing() }

    private fun seconds(): Int = ((SystemClock.elapsedRealtime() - startedAt) / 1000L).toInt()

    private fun showHead() {
        val time = tr("{0} soniya", seconds())
        head.text = if (game == Brain.CATCH) {
            tr("{0}-daraja", level) + " · " + tr("{0} / {1}", (itemIndex + 1).coerceIn(0, Brain.ITEMS), Brain.ITEMS) + " · ★ " + stars
        } else {
            tr("{0}-daraja · {1} / {2}", level, boardIndex + 1, Arcade.ORDER_BOARDS) + " · " + tr("Xatolar: {0}", mistakes) + " · " + time
        }
    }

    private fun buzz(view: View) {
        view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
    }

    // --- Tartib bilan bos ------------------------------------------------------------------------

    private fun newBoard() {
        val board = Arcade.orderBoard(level, Random(System.nanoTime()))
        order = board
        nextAt = 0
        stage.removeAllViews()
        val view = OrderView(this, board) { cell -> tapOrder(cell) }
        orderView = view
        stage.addView(view, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        stage.addView(Ui.gap(this, 12))
        stage.addView(Ui.label(this, tr("Tartib: {0}", Arcade.orderRule(board)), 14f, R.color.text_second))
        showNext()
        showHead()
    }

    private fun showNext() {
        val board = order ?: return
        hint.text = if (nextAt < board.sequence.size) tr("Keyingisi: {0}", board.sequence[nextAt]) else tr("Barakalla!")
    }

    private fun tapOrder(cell: Int) {
        val board = order ?: return
        val view = orderView ?: return
        if (roundOver || nextAt >= board.sequence.size || cell in view.done) return
        if (board.numbers[cell] == board.sequence[nextAt]) {
            view.done.add(cell)
            nextAt++
            view.invalidate()
            showNext()
            if (nextAt >= board.sequence.size) {
                boardIndex++
                handler.postDelayed({
                    if (roundOver) return@postDelayed
                    if (boardIndex >= Arcade.ORDER_BOARDS) finishRound() else newBoard()
                }, NEXT_BOARD_MS)
            }
        } else {
            mistakes++
            buzz(view)
            view.flash(cell)
            showHead()
        }
    }

    // --- Yulduz ushla ----------------------------------------------------------------------------

    private fun startCatch() {
        items = Arcade.catchRound(level, Random(System.nanoTime()))
        val view = CatchView(this, Arcade.catchSize(level)) { cell -> tapCatch(cell) }
        catchView = view
        stage.addView(view, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        hint.text = tr("Tayyorlan…")
        showHead()
        handler.postDelayed({ nextItem() }, READY_MS)
    }

    private fun nextItem() {
        if (roundOver) return
        itemIndex++
        if (itemIndex >= items.size) {
            finishRound()
            return
        }
        val item = items[itemIndex]
        tapped = false
        catchView?.show(item.cell, item.star)
        hint.text = tr("Yulduzni bos, bombaga tegma!")
        showHead()
        val shown = itemIndex
        handler.postDelayed({ hide(shown) }, item.showMs)
        handler.postDelayed({ nextItem() }, item.gapMs)
    }

    /** The thing went down without a tap: a bomb left alone is right, a star missed is not. */
    private fun hide(shown: Int) {
        if (roundOver || shown != itemIndex || tapped) return
        val item = items[shown]
        tapped = true
        catchView?.show(-1, true)
        if (Arcade.catchRight(item, tapped = false)) right++ else hint.text = tr("Yulduz qochib ketdi!")
    }

    private fun tapCatch(cell: Int) {
        val view = catchView ?: return
        if (roundOver || itemIndex !in items.indices || tapped) return
        val item = items[itemIndex]
        if (cell != item.cell) return
        tapped = true
        if (item.star) {
            right++
            stars++
            hint.text = tr("Ushlading!")
            view.pop(cell, good = true)
        } else {
            buzz(view)
            hint.text = tr("Bombaga tegding!")
            view.pop(cell, good = false)
        }
        showHead()
    }

    // --- The end -----------------------------------------------------------------------------------

    private fun finishRound() {
        if (roundOver) return
        roundOver = true
        handler.removeCallbacksAndMessages(null)
        val seconds = seconds()
        hint.text = ""
        head.text = tr("{0}-daraja", level)
        if (game == Brain.CATCH) {
            RoundEnd.show(
                this, stage, game, level, right, Brain.ITEMS, seconds,
                scoreLine = tr("{0} ta yulduz ushlandi", stars),
                choose = { pick() },
            ) { start(it) }
        } else {
            val correct = Arcade.orderScore(mistakes)
            RoundEnd.show(
                this, stage, game, level, correct, Brain.QUESTIONS, seconds,
                scoreLine = (if (mistakes == 0) tr("bitta ham xato yoʻq") else tr("{0} ta xato", mistakes)) + " · " + tr("{0} soniya", seconds),
                choose = { pick() },
            ) { start(it) }
        }
    }
}

/** Tartib bilan bos: the board. A tapped number turns green; a wrong tap flashes red. */
@SuppressLint("ViewConstructor")
class OrderView(context: Context, private val board: OrderBoard, private val onTap: (Int) -> Unit) : View(context) {
    val done = HashSet<Int>()
    private var wrong = -1
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val box = RectF()
    private val card = context.getColor(R.color.card)
    private val brand = context.getColor(R.color.brand)
    private val onBrand = context.getColor(R.color.on_brand)
    private val ink = context.getColor(R.color.text)
    private val danger = context.getColor(R.color.danger)
    private val line = context.getColor(R.color.line)

    init {
        contentDescription = tr("Sonlar taxtasi")
    }

    fun flash(cell: Int) {
        wrong = cell
        invalidate()
        postDelayed({
            wrong = -1
            invalidate()
        }, 300L)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        setMeasuredDimension(w, w)
    }

    private fun cellSize(): Float = width / board.size.toFloat()

    override fun onDraw(canvas: Canvas) {
        val cell = cellSize()
        val gap = cell * 0.07f
        paint.textAlign = Paint.Align.CENTER
        paint.typeface = Typeface.DEFAULT_BOLD
        paint.textSize = cell * (if (board.sequence.last() >= 10 || board.sequence.first() >= 10) 0.36f else 0.44f)
        for (i in board.numbers.indices) {
            val x = (i % board.size) * cell
            val y = (i / board.size) * cell
            box.set(x + gap, y + gap, x + cell - gap, y + cell - gap)
            paint.style = Paint.Style.FILL
            paint.color = when {
                i == wrong -> danger
                i in done -> brand
                else -> card
            }
            canvas.drawRoundRect(box, cell * 0.18f, cell * 0.18f, paint)
            if (i !in done && i != wrong) {
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = cell * 0.025f
                paint.color = line
                canvas.drawRoundRect(box, cell * 0.18f, cell * 0.18f, paint)
                paint.style = Paint.Style.FILL
            }
            paint.color = if (i in done || i == wrong) onBrand else ink
            canvas.drawText(board.numbers[i].toString(), box.centerX(), box.centerY() - (paint.descent() + paint.ascent()) / 2f, paint)
        }
    }

    @SuppressLint("ClickableViewAccessibility") // the board is also read out by its description
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            val cell = cellSize()
            val col = (event.x / cell).toInt()
            val row = (event.y / cell).toInt()
            if (col in 0 until board.size && row in 0 until board.size) onTap(row * board.size + col)
            return true
        }
        return event.actionMasked == MotionEvent.ACTION_UP || super.onTouchEvent(event)
    }
}

/** Yulduz ushla: the holes, the star or bomb up now, and a burst where one was tapped. */
@SuppressLint("ViewConstructor")
class CatchView(context: Context, private val size: Int, private val onTap: (Int) -> Unit) : View(context) {
    private var cell = -1
    private var star = true
    private var burst = -1
    private var burstGood = true
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val hole = context.getColor(R.color.block_bg)
    private val rim = context.getColor(R.color.line)
    private val gold = context.getColor(R.color.saffron)
    private val danger = context.getColor(R.color.danger)
    private val brand = context.getColor(R.color.brand)

    init {
        contentDescription = tr("Yulduz ushla taxtasi")
    }

    /** Shows a star or a bomb in [at]; -1 hides it. */
    fun show(at: Int, isStar: Boolean) {
        cell = at
        star = isStar
        burst = -1
        invalidate()
    }

    fun pop(at: Int, good: Boolean) {
        cell = -1
        burst = at
        burstGood = good
        invalidate()
        postDelayed({
            if (burst == at) {
                burst = -1
                invalidate()
            }
        }, 350L)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        setMeasuredDimension(w, w)
    }

    private fun step(): Float = width / size.toFloat()

    override fun onDraw(canvas: Canvas) {
        val s = step()
        for (i in 0 until size * size) {
            val cx = (i % size) * s + s / 2f
            val cy = (i / size) * s + s / 2f
            val r = s * 0.38f
            paint.style = Paint.Style.FILL
            paint.color = hole
            canvas.drawOval(cx - r, cy - r * 0.55f + s * 0.12f, cx + r, cy + r * 0.55f + s * 0.12f, paint)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = s * 0.025f
            paint.color = rim
            canvas.drawOval(cx - r, cy - r * 0.55f + s * 0.12f, cx + r, cy + r * 0.55f + s * 0.12f, paint)
            if (i == cell) {
                paint.style = Paint.Style.FILL
                if (star) {
                    paint.color = gold
                    canvas.drawPath(GameArt.star(cx, cy - s * 0.04f, s * 0.36f), paint)
                } else {
                    bomb(canvas, cx, cy, s)
                }
            }
            if (i == burst) {
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = s * 0.05f
                paint.color = if (burstGood) brand else danger
                canvas.drawCircle(cx, cy, s * 0.4f, paint)
                for (k in 0 until 8) {
                    val a = Math.toRadians(k * 45.0)
                    val x1 = cx + (s * 0.25f * Math.cos(a)).toFloat()
                    val y1 = cy + (s * 0.25f * Math.sin(a)).toFloat()
                    val x2 = cx + (s * 0.46f * Math.cos(a)).toFloat()
                    val y2 = cy + (s * 0.46f * Math.sin(a)).toFloat()
                    canvas.drawLine(x1, y1, x2, y2, paint)
                }
            }
        }
    }

    /** A round black bomb with a fuse and a spark: not to be touched. */
    private fun bomb(canvas: Canvas, cx: Float, cy: Float, s: Float) {
        paint.style = Paint.Style.FILL
        paint.color = 0xFF2B2B33.toInt()
        canvas.drawCircle(cx, cy + s * 0.02f, s * 0.27f, paint)
        paint.color = 0x55FFFFFF
        canvas.drawCircle(cx - s * 0.09f, cy - s * 0.07f, s * 0.06f, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = s * 0.04f
        paint.color = 0xFF8C7A5B.toInt()
        canvas.drawLine(cx + s * 0.14f, cy - s * 0.18f, cx + s * 0.24f, cy - s * 0.32f, paint)
        paint.style = Paint.Style.FILL
        paint.color = danger
        canvas.drawCircle(cx + s * 0.26f, cy - s * 0.35f, s * 0.06f, paint)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            val s = step()
            val col = (event.x / s).toInt()
            val row = (event.y / s).toInt()
            if (col in 0 until size && row in 0 until size) onTap(row * size + col)
            return true
        }
        return event.actionMasked == MotionEvent.ACTION_UP || super.onTouchEvent(event)
    }
}
