package uz.famillyapp.health

import uz.famillyapp.R
import uz.famillyapp.Ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.media.Image
import android.view.View

/**
 * What the camera sees, as the counting screen shows it: a dim grey picture (as in a mirror for
 * the front camera) with the body's skeleton over it. The picture is made here from the camera's
 * brightness plane at half size; no colour, nothing saved.
 *
 * The camera's pictures lie the way its sensor does; the joints come upright from the model.
 * Both are drawn through the same turn ([rotation]), so the skeleton sits on the body.
 */
class PoseView(context: Context) : View(context) {
    private var bitmap: Bitmap? = null
    private var pixels = IntArray(0)
    private var sensorWidth = 640
    private var sensorHeight = 480
    private var rotation = 0
    private var mirror = true
    private var frame: PoseFrame? = null

    /** The skeleton's colour: good form, or a tip to follow. */
    var good = true
        set(value) {
            field = value
            invalidate()
        }

    private val toView = Matrix()
    private val sensorToUpright = Matrix()
    private val point = FloatArray(2)
    private val picturePaint = Paint(Paint.FILTER_BITMAP_FLAG).apply { alpha = 150 }
    private val bonePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeWidth = Ui.dp(context, 6).toFloat()
    }
    private val jointPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = Ui.dp(context, 2).toFloat()
        color = 0xFFFFFFFF.toInt()
    }

    fun setGeometry(width: Int, height: Int, rotation: Int, mirror: Boolean) {
        sensorWidth = width
        sensorHeight = height
        this.rotation = rotation
        this.mirror = mirror
        invalidate()
    }

    /** The picture from [image]'s brightness plane, every second pixel. Call before the image is closed. */
    fun picture(image: Image) {
        val plane = image.planes.firstOrNull() ?: return
        val buffer = plane.buffer
        val rowStride = plane.rowStride
        val pixelStride = plane.pixelStride
        val width = image.width / 2
        val height = image.height / 2
        if (width <= 0 || height <= 0) return
        var target = bitmap
        if (target == null || target.width != width || target.height != height) {
            target = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            bitmap = target
            pixels = IntArray(width * height)
        }
        val limit = buffer.limit()
        for (y in 0 until height) {
            val row = y * 2 * rowStride
            val out = y * width
            for (x in 0 until width) {
                val index = row + x * 2 * pixelStride
                val v = if (index < limit) buffer.get(index).toInt() and 0xFF else 0
                pixels[out + x] = (0xFF shl 24) or (v shl 16) or (v shl 8) or v
            }
        }
        target.setPixels(pixels, 0, width, 0, 0, width, height)
        invalidate()
    }

    fun show(frame: PoseFrame?) {
        this.frame = frame
        invalidate()
    }

    /** Drawn over the picture and the skeleton, in the view's own pixels (Pufaklarni yor's bubbles). */
    var overlay: ((Canvas) -> Unit)? = null

    /** How many of the view's pixels one pixel of the upright picture takes. */
    var scale = 1f
        private set

    /** Upright picture → screen: fill the view (the edges may be cut), in a mirror for the front camera. False before there is a size. */
    private fun fit(): Boolean {
        val turned = rotation % 180 != 0
        val uprightWidth = (if (turned) sensorHeight else sensorWidth).toFloat()
        val uprightHeight = (if (turned) sensorWidth else sensorHeight).toFloat()
        if (width == 0 || height == 0 || uprightWidth <= 0f || uprightHeight <= 0f) return false
        scale = maxOf(width / uprightWidth, height / uprightHeight)
        toView.reset()
        toView.postTranslate(-uprightWidth / 2, -uprightHeight / 2)
        toView.postScale(scale, scale)
        if (mirror) toView.postScale(-1f, 1f)
        toView.postTranslate(width / 2f, height / 2f)
        return true
    }

    /** Where the point ([x], [y]) of the upright picture is on the view; null before the view has a size. */
    fun toScreen(x: Float, y: Float): Pair<Float, Float>? {
        if (!fit()) return null
        val p = floatArrayOf(x, y)
        toView.mapPoints(p)
        return p[0] to p[1]
    }

    override fun onDraw(canvas: Canvas) {
        canvas.drawColor(context.getColor(R.color.block_bg))
        if (!fit()) return

        bitmap?.let { picture ->
            // The sensor's picture → upright, turned clockwise by [rotation].
            sensorToUpright.reset()
            when (rotation) {
                90 -> {
                    sensorToUpright.postRotate(90f)
                    sensorToUpright.postTranslate(sensorHeight.toFloat(), 0f)
                }
                180 -> {
                    sensorToUpright.postRotate(180f)
                    sensorToUpright.postTranslate(sensorWidth.toFloat(), sensorHeight.toFloat())
                }
                270 -> {
                    sensorToUpright.postRotate(270f)
                    sensorToUpright.postTranslate(0f, sensorWidth.toFloat())
                }
            }
            canvas.save()
            canvas.concat(toView)
            canvas.concat(sensorToUpright)
            canvas.scale(sensorWidth / picture.width.toFloat(), sensorHeight / picture.height.toFloat())
            canvas.drawBitmap(picture, 0f, 0f, picturePaint)
            canvas.restore()
        }

        val seen = frame
        if (seen == null) {
            overlay?.invoke(canvas)
            return
        }
        val color = context.getColor(if (good) R.color.teal else R.color.saffron)
        bonePaint.color = color
        jointPaint.color = color
        for ((a, b) in Joints.BONES) {
            val from = seen.seen(a) ?: continue
            val to = seen.seen(b) ?: continue
            val (x1, y1) = place(from)
            val (x2, y2) = place(to)
            canvas.drawLine(x1, y1, x2, y2, bonePaint)
        }
        val radius = Ui.dp(context, 6).toFloat()
        for (type in Joints.ALL) {
            val joint = seen.seen(type) ?: continue
            val (x, y) = place(joint)
            canvas.drawCircle(x, y, if (type == Joints.NOSE) radius * 1.6f else radius, jointPaint)
            canvas.drawCircle(x, y, if (type == Joints.NOSE) radius * 1.6f else radius, ringPaint)
        }
        overlay?.invoke(canvas)
    }

    private fun place(joint: Joint): Pair<Float, Float> {
        point[0] = joint.x
        point[1] = joint.y
        toView.mapPoints(point)
        return point[0] to point[1]
    }
}
