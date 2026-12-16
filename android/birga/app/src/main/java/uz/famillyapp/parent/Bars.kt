package uz.famillyapp.parent

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import uz.famillyapp.R
import uz.famillyapp.Ui

/**
 * A small bar chart for the parents' Hisobot: one bar a day, the label under it, the value over the
 * tallest bar and today's bar in the strong colour. [parts] (0 to 1) fills a bar partly, for
 * "done of due"; without it every bar is full height for its value.
 */
class Bars(
    context: Context,
    private val values: List<Float>,
    private val labels: List<String>,
    colorRes: Int,
    private val tops: List<String> = emptyList(),
) : View(context) {
    // colorRes has its own name: inside Paint.apply a plain "color" is the Paint's own colour.
    private val bar = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = context.getColor(colorRes) }
    private val soft = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = context.getColor(colorRes)
        alpha = 110
    }
    private val track = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = context.getColor(R.color.line) }
    private val label = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = context.getColor(R.color.text_second)
        textSize = Ui.dp(context, 12).toFloat()
        textAlign = Paint.Align.CENTER
    }
    private val top = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = context.getColor(R.color.text)
        textSize = Ui.dp(context, 11).toFloat()
        textAlign = Paint.Align.CENTER
        isFakeBoldText = true
    }
    private val box = RectF()

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
        contentDescription = labels.zip(tops.ifEmpty { values.map { it.toInt().toString() } }).joinToString(", ") { "${it.first}: ${it.second}" }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), Ui.dp(context, 132))
    }

    override fun onDraw(canvas: Canvas) {
        if (values.isEmpty()) return
        val count = values.size
        val slot = width.toFloat() / count
        val barWidth = minOf(slot * 0.56f, Ui.dp(context, 28).toFloat())
        val bottom = height - Ui.dp(context, 20).toFloat()
        val ceiling = Ui.dp(context, 16).toFloat()
        val most = values.maxOrNull()?.takeIf { it > 0f } ?: 1f
        val radius = Ui.dp(context, 6).toFloat()
        for (i in 0 until count) {
            val center = slot * i + slot / 2
            val left = center - barWidth / 2
            box.set(left, ceiling, left + barWidth, bottom)
            canvas.drawRoundRect(box, radius, radius, track)
            val fill = (values[i] / most).coerceIn(0f, 1f)
            if (fill > 0f) {
                val tall = maxOf((bottom - ceiling) * fill, radius * 2)
                box.set(left, bottom - tall, left + barWidth, bottom)
                canvas.drawRoundRect(box, radius, radius, if (i == count - 1) bar else soft)
                val text = tops.getOrNull(i)
                if (!text.isNullOrEmpty()) canvas.drawText(text, center, bottom - tall - Ui.dp(context, 4), top)
            }
            canvas.drawText(labels.getOrNull(i).orEmpty(), center, height - Ui.dp(context, 4).toFloat(), label)
        }
    }
}
