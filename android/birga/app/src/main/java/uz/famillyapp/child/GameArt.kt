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
        Brain.CLOCK -> tr("Soatni oʻqi")
        Brain.MONEY -> tr("Pul sanash")
        Brain.ARROWS -> tr("Strelkalar")
        Brain.SUDOKU -> tr("Kichik sudoku")
        Brain.BINARY -> tr("Ikki rang")
        Brain.PATH -> tr("Raqamli yoʻl")
        Brain.PAIRS -> tr("Juftini top")
        Brain.RUNNER -> tr("Yoʻlak poygasi")
        Brain.FREEZE -> tr("Toʻxta-yur")
        Brain.ORDER -> tr("Tartib bilan bos")
        Brain.CATCH -> tr("Yulduz ushla")
        Brain.BUBBLES -> tr("Pufaklarni yor")
        Brain.NINJA -> tr("Ninja chaqqonligi")
        Brain.WALL -> tr("Shakl devori")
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
        Brain.CLOCK -> tr("Strelkali soatdan vaqtni ayt")
        Brain.MONEY -> tr("Pullarni qoʻsh va qaytimni hisobla")
        Brain.ARROWS -> tr("Faqat oʻrtadagi strelkaga qara")
        Brain.SUDOKU -> tr("Har qator, ustun va qutida raqamlar takrorlanmasin")
        Brain.BINARY -> tr("Ikki rang teng boʻlsin, bir xil uchtasi yonma-yon tushmasin")
        Brain.PATH -> tr("Raqamlarni tartib bilan ulab, hamma katakdan oʻt")
        Brain.PAIRS -> tr("Kartalarni ochib, bir xil juftlarni top")
        Brain.RUNNER -> tr("Chapga, oʻngga qadam qoʻy, sakra va engash")
        Brain.FREEZE -> tr("«Yur» deganda harakat qil, «Toʻxta» deganda qotib qol")
        Brain.ORDER -> tr("Sonlarni tartib bilan tez-tez bos")
        Brain.CATCH -> tr("Yulduzni bos, bombaga tegma")
        Brain.BUBBLES -> tr("Atrofingdagi pufaklarni qoʻling bilan yor")
        Brain.NINJA -> tr("Yulduzlarni ur, bombalardan engashib va chetga qochib qutul")
        Brain.WALL -> tr("Devordagi shaklga kir, devor yetib kelguncha ulgur")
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
        Brain.CLOCK -> R.color.teal_tint
        Brain.MONEY -> R.color.saffron_tint
        Brain.ARROWS -> R.color.rose_tint
        Brain.SUDOKU -> R.color.brand_tint
        Brain.BINARY -> R.color.violet_tint
        Brain.PATH -> R.color.teal_tint
        Brain.PAIRS -> R.color.rose_tint
        Brain.RUNNER -> R.color.saffron_tint
        Brain.FREEZE -> R.color.brand_tint
        Brain.ORDER -> R.color.teal_tint
        Brain.CATCH -> R.color.saffron_tint
        Brain.BUBBLES -> R.color.violet_tint
        Brain.NINJA -> R.color.rose_tint
        Brain.WALL -> R.color.teal_tint
        else -> R.color.brand_tint
    }

    /** Pul sanash: one colour for each note and coin, so the eye can group them. Birga's own palette. */
    fun noteColor(value: Int): Int = when {
        value < 1_000 -> 0xFF8C7A5B.toInt()
        value < 2_000 -> 0xFF3E8E7E.toInt()
        value < 5_000 -> 0xFF5B7BC4.toInt()
        value < 10_000 -> 0xFFB5651D.toInt()
        value < 20_000 -> 0xFF7A4FB0.toInt()
        value < 50_000 -> 0xFF2E7D4F.toInt()
        value < 100_000 -> 0xFFC0473F.toInt()
        value < 200_000 -> 0xFF2F5FA8.toInt()
        else -> 0xFF6B4A2B.toInt()
    }

    /** A five-pointed star around ([cx], [cy]) reaching [r] (Yulduz ushla). */
    fun star(cx: Float, cy: Float, r: Float): Path {
        val path = Path()
        for (i in 0 until 10) {
            val radius = if (i % 2 == 0) r else r * 0.45f
            val angle = Math.toRadians(-90.0 + i * 36.0)
            val x = cx + (radius * Math.cos(angle)).toFloat()
            val y = cy + (radius * Math.sin(angle)).toFloat()
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        return path
    }

    /** A wall clock showing [minutes] after 12:00, drawn to fill the square [size] at ([left], [top]). */
    fun drawClock(canvas: Canvas, minutes: Int, left: Float, top: Float, size: Float, face: Int, ink: Int, accent: Int) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val cx = left + size / 2f
        val cy = top + size / 2f
        val r = size * 0.46f
        paint.style = Paint.Style.FILL
        paint.color = face
        canvas.drawCircle(cx, cy, r, paint)
        paint.style = Paint.Style.STROKE
        paint.color = ink
        paint.strokeWidth = r * 0.06f
        canvas.drawCircle(cx, cy, r, paint)
        paint.strokeCap = Paint.Cap.ROUND
        for (i in 0 until 60) {
            val big = i % 5 == 0
            if (!big && size < 120f) continue
            val a = Math.toRadians(i * 6.0 - 90.0)
            val outer = r * 0.9f
            val inner = if (big) r * 0.78f else r * 0.85f
            paint.strokeWidth = if (big) r * 0.04f else r * 0.015f
            canvas.drawLine(cx + (inner * Math.cos(a)).toFloat(), cy + (inner * Math.sin(a)).toFloat(),
                cx + (outer * Math.cos(a)).toFloat(), cy + (outer * Math.sin(a)).toFloat(), paint)
        }
        if (size >= 120f) {
            paint.style = Paint.Style.FILL
            paint.textSize = r * 0.18f
            paint.typeface = Typeface.DEFAULT_BOLD
            paint.textAlign = Paint.Align.CENTER
            for (h in 1..12) {
                val a = Math.toRadians(h * 30.0 - 90.0)
                val x = cx + (r * 0.64f * Math.cos(a)).toFloat()
                val y = cy + (r * 0.64f * Math.sin(a)).toFloat() - (paint.descent() + paint.ascent()) / 2f
                canvas.drawText(h.toString(), x, y, paint)
            }
        }
        val m = ((minutes % 720) + 720) % 720
        val hourAngle = Math.toRadians(m * 0.5 - 90.0)
        val minuteAngle = Math.toRadians((m % 60) * 6.0 - 90.0)
        paint.style = Paint.Style.STROKE
        paint.color = ink
        paint.strokeWidth = r * 0.09f
        canvas.drawLine(cx, cy, cx + (r * 0.45f * Math.cos(hourAngle)).toFloat(), cy + (r * 0.45f * Math.sin(hourAngle)).toFloat(), paint)
        paint.color = accent
        paint.strokeWidth = r * 0.055f
        canvas.drawLine(cx, cy, cx + (r * 0.72f * Math.cos(minuteAngle)).toFloat(), cy + (r * 0.72f * Math.sin(minuteAngle)).toFloat(), paint)
        paint.style = Paint.Style.FILL
        paint.color = ink
        canvas.drawCircle(cx, cy, r * 0.07f, paint)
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

/** Soatni oʻqi: the clock of one question. */
class ClockView(context: Context, private val minutes: Int) : View(context) {
    private val face = context.getColor(R.color.card)
    private val ink = context.getColor(R.color.text)
    private val accent = context.getColor(R.color.brand)

    override fun onDraw(canvas: Canvas) {
        val size = minOf(width, height).toFloat()
        GameArt.drawClock(canvas, minutes, (width - size) / 2f, (height - size) / 2f, size, face, ink, accent)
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
            Brain.CLOCK -> GameArt.drawClock(canvas, 130, (w - unit * 8f) / 2f, (h - unit * 8f) / 2f, unit * 8f, 0x00000000, ink, GameArt.COLORS[1])
            Brain.MONEY -> {
                paint.style = Paint.Style.FILL
                paint.color = GameArt.noteColor(5_000)
                canvas.drawRoundRect(RectF(w * 0.16f, h * 0.24f, w * 0.74f, h * 0.6f), unit * 0.6f, unit * 0.6f, paint)
                paint.color = GameArt.noteColor(10_000)
                canvas.drawRoundRect(RectF(w * 0.28f, h * 0.42f, w * 0.86f, h * 0.78f), unit * 0.6f, unit * 0.6f, paint)
            }
            Brain.ARROWS -> text(canvas, "←→←", GameArt.COLORS[0], unit * 3.2f, w, h)
            Brain.SUDOKU -> grid(canvas, 2, listOf("1", "2", "", "1"), w, h, unit)
            Brain.BINARY -> {
                val colors = listOf(GameArt.COLORS[1], GameArt.COLORS[3], GameArt.COLORS[3], GameArt.COLORS[1])
                grid(canvas, 2, listOf("", "", "", ""), w, h, unit, colors)
            }
            Brain.PATH -> {
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = unit * 0.9f
                paint.strokeCap = Paint.Cap.ROUND
                paint.strokeJoin = Paint.Join.ROUND
                paint.color = GameArt.COLORS[2]
                canvas.drawPath(Path().apply {
                    moveTo(w * 0.26f, h * 0.26f)
                    lineTo(w * 0.74f, h * 0.26f)
                    lineTo(w * 0.74f, h * 0.5f)
                    lineTo(w * 0.26f, h * 0.5f)
                    lineTo(w * 0.26f, h * 0.74f)
                    lineTo(w * 0.74f, h * 0.74f)
                }, paint)
                paint.style = Paint.Style.FILL
                canvas.drawCircle(w * 0.26f, h * 0.26f, unit * 1.1f, paint)
                canvas.drawCircle(w * 0.74f, h * 0.74f, unit * 1.1f, paint)
            }
            Brain.PAIRS -> {
                paint.style = Paint.Style.FILL
                paint.color = GameArt.COLORS[4]
                canvas.drawRoundRect(RectF(w * 0.14f, h * 0.22f, w * 0.46f, h * 0.78f), unit * 0.7f, unit * 0.7f, paint)
                paint.color = GameArt.COLORS[0]
                canvas.drawRoundRect(RectF(w * 0.54f, h * 0.22f, w * 0.86f, h * 0.78f), unit * 0.7f, unit * 0.7f, paint)
                GameArt.drawShape(canvas, 0, 0xFFFFFFFF.toInt(), w * 0.3f, h * 0.5f, unit * 1f)
                GameArt.drawShape(canvas, 0, 0xFFFFFFFF.toInt(), w * 0.7f, h * 0.5f, unit * 1f)
            }
            Brain.RUNNER -> runner(canvas, w, h, unit)
            Brain.FREEZE -> {
                paint.style = Paint.Style.FILL
                paint.color = GameArt.COLORS[2]
                canvas.drawCircle(w * 0.34f, h * 0.5f, unit * 2f, paint)
                paint.color = GameArt.COLORS[0]
                canvas.drawCircle(w * 0.66f, h * 0.5f, unit * 2f, paint)
            }
            Brain.ORDER -> grid(canvas, 2, listOf("3", "1", "4", "2"), w, h, unit)
            Brain.CATCH -> {
                paint.style = Paint.Style.FILL
                paint.color = GameArt.COLORS[3]
                canvas.drawPath(GameArt.star(w / 2f, h / 2f, unit * 3.6f), paint)
            }
            Brain.BUBBLES -> {
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = unit * 0.6f
                for ((x, y, r) in listOf(Triple(0.36f, 0.4f, 2.2f), Triple(0.68f, 0.32f, 1.4f), Triple(0.62f, 0.7f, 1.8f))) {
                    paint.color = GameArt.COLORS[1]
                    canvas.drawCircle(w * x, h * y, unit * r, paint)
                }
                paint.style = Paint.Style.FILL
                paint.color = 0xCCFFFFFF.toInt()
                canvas.drawCircle(w * 0.31f, h * 0.34f, unit * 0.5f, paint)
            }
            Brain.NINJA -> {
                // A star flying past with its trail, and a bomb below it.
                paint.style = Paint.Style.FILL
                for (i in 1..3) {
                    paint.color = (GameArt.COLORS[3] and 0x00FFFFFF) or ((0x30 * i) shl 24)
                    canvas.drawCircle(w * (0.12f + 0.08f * i), h * 0.34f, unit * (0.5f + 0.25f * i), paint)
                }
                paint.color = GameArt.COLORS[3]
                canvas.drawPath(GameArt.star(w * 0.62f, h * 0.34f, unit * 2.4f), paint)
                paint.color = 0xFF2B2B33.toInt()
                canvas.drawCircle(w * 0.42f, h * 0.7f, unit * 1.9f, paint)
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = unit * 0.45f
                paint.strokeCap = Paint.Cap.ROUND
                canvas.drawLine(w * 0.5f, h * 0.55f, w * 0.58f, h * 0.47f, paint)
                paint.style = Paint.Style.FILL
                paint.color = GameArt.COLORS[0]
                canvas.drawCircle(w * 0.6f, h * 0.45f, unit * 0.5f, paint)
            }
            Brain.WALL -> {
                // A wall with a hole in the shape of a body with its arms up.
                paint.style = Paint.Style.FILL
                paint.color = GameArt.COLORS[2]
                canvas.drawRoundRect(RectF(w * 0.14f, h * 0.12f, w * 0.86f, h * 0.88f), unit, unit, paint)
                paint.color = (GameArt.COLORS[2] and 0x00FFFFFF) or 0x66000000
                paint.strokeWidth = unit * 0.25f
                for (row in 1..3) canvas.drawLine(w * 0.14f, h * (0.12f + 0.19f * row), w * 0.86f, h * (0.12f + 0.19f * row), paint)
                paint.color = 0xFFFFFFFF.toInt()
                paint.style = Paint.Style.STROKE
                paint.strokeCap = Paint.Cap.ROUND
                paint.strokeWidth = unit * 0.9f
                canvas.drawCircle(w * 0.5f, h * 0.3f, unit * 0.9f, paint)
                canvas.drawLine(w * 0.5f, h * 0.42f, w * 0.5f, h * 0.62f, paint)
                canvas.drawLine(w * 0.5f, h * 0.46f, w * 0.34f, h * 0.22f, paint)
                canvas.drawLine(w * 0.5f, h * 0.46f, w * 0.66f, h * 0.22f, paint)
                canvas.drawLine(w * 0.5f, h * 0.62f, w * 0.4f, h * 0.8f, paint)
                canvas.drawLine(w * 0.5f, h * 0.62f, w * 0.6f, h * 0.8f, paint)
            }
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

    /** A small board: [size] × [size] cells, with a digit or a colour in each. */
    private fun grid(canvas: Canvas, size: Int, digits: List<String>, w: Float, h: Float, unit: Float, colors: List<Int>? = null) {
        val cell = unit * 3.4f
        val gap = unit * 0.5f
        val start = (w - cell * size - gap * (size - 1)) / 2f
        val top = (h - cell * size - gap * (size - 1)) / 2f
        for (i in 0 until size * size) {
            val x = start + (i % size) * (cell + gap)
            val y = top + (i / size) * (cell + gap)
            paint.style = Paint.Style.FILL
            paint.color = colors?.get(i) ?: ((ink and 0x00FFFFFF) or 0x26000000)
            canvas.drawRoundRect(RectF(x, y, x + cell, y + cell), unit * 0.5f, unit * 0.5f, paint)
            if (digits[i].isNotEmpty()) {
                paint.color = ink
                paint.textSize = cell * 0.62f
                paint.typeface = Typeface.DEFAULT_BOLD
                paint.textAlign = Paint.Align.CENTER
                canvas.drawText(digits[i], x + cell / 2f, y + cell / 2f - (paint.descent() + paint.ascent()) / 2f, paint)
            }
        }
    }

    /** Three lanes going away, and a little runner in the middle one. */
    private fun runner(canvas: Canvas, w: Float, h: Float, unit: Float) {
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = unit * 0.35f
        paint.color = (ink and 0x00FFFFFF) or 0x66000000
        for (x in listOf(0.2f, 0.4f, 0.6f, 0.8f)) canvas.drawLine(w * (0.5f + (x - 0.5f) * 0.4f), h * 0.12f, w * x, h * 0.92f, paint)
        paint.style = Paint.Style.FILL
        paint.color = GameArt.COLORS[3]
        canvas.drawRoundRect(RectF(w * 0.2f, h * 0.3f, w * 0.38f, h * 0.42f), unit * 0.3f, unit * 0.3f, paint)
        paint.color = GameArt.COLORS[1]
        canvas.drawCircle(w * 0.5f, h * 0.5f, unit * 0.9f, paint)
        canvas.drawRoundRect(RectF(w * 0.45f, h * 0.58f, w * 0.55f, h * 0.84f), unit * 0.4f, unit * 0.4f, paint)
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
