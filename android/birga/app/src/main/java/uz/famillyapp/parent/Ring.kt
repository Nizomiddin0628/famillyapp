package uz.famillyapp.parent

import uz.famillyapp.Ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.View

/**
 * The round indicator of design v2: a faint full circle and, over it, the part already used
 * (screen time against today's limit), starting at the top and going clockwise.
 */
class Ring(context: Context) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val oval = RectF()

    /** 0 = nothing used, 1 = all of it; more than 1 is drawn as a full circle. */
    var fraction: Float = 0f
        set(value) {
            field = value
            invalidate()
        }
    var trackColor: Int = 0x33FFFFFF
    var arcColor: Int = 0xFFFFFFFF.toInt()
    var strokePx: Float = Ui.dp(context, 8).toFloat()

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val half = strokePx / 2
        oval.set(half, half, width - half, height - half)
        paint.strokeWidth = strokePx
        paint.color = trackColor
        canvas.drawArc(oval, 0f, 360f, false, paint)
        val part = fraction.coerceIn(0f, 1f)
        if (part > 0f) {
            paint.color = arcColor
            canvas.drawArc(oval, -90f, 360f * part, false, paint)
        }
    }
}
