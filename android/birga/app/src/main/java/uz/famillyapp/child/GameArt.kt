package uz.famillyapp.child

import uz.famillyapp.R
import uz.famillyapp.tr

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.view.View
import android.widget.FrameLayout

/** The brain games' colours, shapes and pictures, drawn in code (no pictures to download). */
object GameArt {
    /** Red, blue, green, yellow, purple: the same order as Brain's colour numbers. Clear on light and dark cards. */
    val COLORS = intArrayOf(0xFFD93838.toInt(), 0xFF2F6FD6.toInt(), 0xFF1F9D55.toInt(), 0xFFE0A800.toInt(), 0xFF8A4FD3.toInt())

    fun colorName(index: Int): String = when (index) {
        0 -> tr("Qizil")
        1 -> tr("Koʻk")
        2 -> tr("Yashil")
        3 -> tr("Sariq")
        else -> tr("Binafsha")
    }

    fun shapeName(index: Int): String = when (index) {
        0 -> tr("doira")
        1 -> tr("kvadrat")
        2 -> tr("uchburchak")
        else -> tr("romb")
    }

    fun name(game: String): String = when (game) {
        Brain.COUNT -> tr("Tez hisob")
        Brain.NEXT -> tr("Davomini top")
        Brain.ODD -> tr("Ortiqchasini top")
        Brain.MEMORY -> tr("Yodda tut")
        Brain.COLORS -> tr("Rang va soʻz")
        Brain.HANDS -> tr("Qoʻl bilan javob")
        Brain.SIMON -> tr("Aytganimni qil")
        Brain.VOICE -> tr("Ogʻzaki hisob")
        else -> tr("Qaysi biri katta")
    }

    fun about(game: String): String = when (game) {
        Brain.COUNT -> tr("Qoʻshish, ayirish va karra jadvali")
        Brain.NEXT -> tr("Sonlar qatorida keyingisi qaysi")
        Brain.ODD -> tr("Toʻrttadan qaysi biri boshqacha")
        Brain.MEMORY -> tr("Yongan kataklarni eslab qol")
        Brain.COLORS -> tr("Soʻzga emas, harf rangiga qara")
        Brain.HANDS -> tr("Toʻgʻri javob tomonidagi qoʻlingni koʻtar")
        Brain.SIMON -> tr("Aytilgan harakatni bajar, aldanib qolma")
        Brain.VOICE -> tr("Misolni eshit va javobni ovoz chiqarib ayt")
        else -> tr("Ikki tomonni solishtir")
    }

    fun tint(game: String): Int = when (game) {
        Brain.COUNT -> R.color.brand_tint
        Brain.NEXT -> R.color.teal_tint
        Brain.ODD -> R.color.saffron_tint
        Brain.MEMORY -> R.color.violet_tint
        Brain.COLORS -> R.color.rose_tint
        Brain.HANDS -> R.color.teal_tint
        Brain.SIMON -> R.color.saffron_tint
        Brain.VOICE -> R.color.violet_tint
        else -> R.color.brand_tint
    }

    /** One shape for Ortiqchasini top, filling most of its square. */
    fun drawShape(canvas: Canvas, shape: Int, color: Int, cx: Float, cy: Float, r: Float) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color; style = Paint.Style.FILL }
        when (shape) {
            0 -> canvas.drawCircle(cx, cy, r, paint)
            1 -> canvas.drawRoundRect(RectF(cx - r * 0.88f, cy - r * 0.88f, cx + r * 0.88f, cy + r * 0.88f), r * 0.16f, r * 0.16f, paint)
            2 -> canvas.drawPath(Path().apply {
                moveTo(cx, cy - r)
                lineTo(cx + r * 1.05f, cy + r * 0.8f)
                lineTo(cx - r * 1.05f, cy + r * 0.8f)
                close()
            }, paint)
            else -> canvas.drawPath(Path().apply {
                moveTo(cx, cy - r)
                lineTo(cx + r * 0.8f, cy)
                lineTo(cx, cy + r)
                lineTo(cx - r * 0.8f, cy)
                close()
            }, paint)
        }
    }
}

/** A square: as tall as it is wide. Holds a tile of a game board or a choice. */
class Square(context: Context) : FrameLayout(context) {
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        super.onMeasure(widthMeasureSpec, widthMeasureSpec)
    }
}

/** A shape of Ortiqchasini top. */
class ShapeView(context: Context, private val shape: Int, private val color: Int) : View(context) {
    override fun onDraw(canvas: Canvas) {
        val r = minOf(width, height) * 0.3f
        GameArt.drawShape(canvas, shape, color, width / 2f, height / 2f, r)
    }
}

/** The small picture of each game on the list. */
class GameIcon(context: Context, private val game: String) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ink = context.getColor(R.color.text)

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val unit = minOf(w, h) / 10f
        when (game) {
            Brain.ODD -> {
                val r = unit * 1.5f
                GameArt.drawShape(canvas, 0, GameArt.COLORS[1], w * 0.32f, h * 0.32f, r)
                GameArt.drawShape(canvas, 0, GameArt.COLORS[1], w * 0.68f, h * 0.32f, r)
                GameArt.drawShape(canvas, 0, GameArt.COLORS[1], w * 0.32f, h * 0.68f, r)
                GameArt.drawShape(canvas, 2, GameArt.COLORS[0], w * 0.68f, h * 0.7f, r)
            }
            Brain.MEMORY -> {
                val cell = unit * 2.2f
                val gap = unit * 0.5f
                val start = (w - cell * 3 - gap * 2) / 2f
                val top = (h - cell * 3 - gap * 2) / 2f
                for (i in 0 until 9) {
                    val x = start + (i % 3) * (cell + gap)
                    val y = top + (i / 3) * (cell + gap)
                    paint.style = Paint.Style.FILL
                    paint.color = if (i == 1 || i == 3 || i == 8) GameArt.COLORS[4] else (ink and 0x00FFFFFF) or 0x30000000
                    canvas.drawRoundRect(RectF(x, y, x + cell, y + cell), unit * 0.5f, unit * 0.5f, paint)
                }
            }
            Brain.COLORS -> text(canvas, "Aa", GameArt.COLORS[0], unit * 4.6f, w, h)
            Brain.COUNT -> text(canvas, "+×", ink, unit * 4.4f, w, h)
            Brain.NEXT -> text(canvas, "1 2 ?", ink, unit * 3f, w, h)
            Brain.HANDS, Brain.SIMON -> figure(canvas, game == Brain.SIMON, w, h, unit)
            Brain.VOICE -> text(canvas, "5?", GameArt.COLORS[4], unit * 4.6f, w, h)
            else -> text(canvas, "<>", ink, unit * 4.6f, w, h)
        }
    }

    /** A little person with a hand up (Qoʻl bilan javob), or with both arms out (Aytganimni qil). */
    private fun figure(canvas: Canvas, armsOut: Boolean, w: Float, h: Float, unit: Float) {
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = unit * 0.9f
        paint.strokeCap = Paint.Cap.ROUND
        paint.color = if (armsOut) GameArt.COLORS[3] else GameArt.COLORS[1]
        val cx = w / 2f
        val neck = h * 0.38f
        val hip = h * 0.64f
        canvas.drawLine(cx, neck, cx, hip, paint)
        canvas.drawLine(cx, hip, cx - unit * 1.6f, h * 0.86f, paint)
        canvas.drawLine(cx, hip, cx + unit * 1.6f, h * 0.86f, paint)
        if (armsOut) {
            canvas.drawLine(cx - unit * 3f, neck + unit * 0.6f, cx + unit * 3f, neck + unit * 0.6f, paint)
        } else {
            canvas.drawLine(cx, neck + unit * 0.6f, cx - unit * 2.2f, h * 0.12f, paint)
            canvas.drawLine(cx, neck + unit * 0.6f, cx + unit * 1.8f, h * 0.56f, paint)
        }
        paint.style = Paint.Style.FILL
        canvas.drawCircle(cx, neck - unit * 1.3f, unit * 1.1f, paint)
    }

    private fun text(canvas: Canvas, value: String, color: Int, size: Float, w: Float, h: Float) {
        paint.style = Paint.Style.FILL
        paint.color = color
        paint.textSize = size
        paint.typeface = Typeface.DEFAULT_BOLD
        paint.textAlign = Paint.Align.CENTER
        val y = h / 2f - (paint.descent() + paint.ascent()) / 2f
        canvas.drawText(value, w / 2f, y, paint)
    }
}
