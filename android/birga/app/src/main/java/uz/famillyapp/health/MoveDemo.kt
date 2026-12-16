package uz.famillyapp.health

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import uz.famillyapp.R
import uz.famillyapp.Ui

/**
 * The move as a short loop, like a GIF: the exercise's two pictures (Pictures.of) take turns with
 * a soft fade, so the child sees the whole movement at a glance without reading. An exercise with
 * one picture (the plank, the wall sit) gently breathes instead. [caption], when given, names the
 * picture on show ("1. Yuqorida"). The loop runs only while the view is on the screen.
 */
class MoveDemo(context: Context, code: String, private val caption: TextView? = null) : FrameLayout(context) {

    private companion object {
        const val SHOW_MS = 900L
        const val FADE_MS = 280L
    }

    private val frames = Pictures.of(code)
    private val images = frames.map { (picture, words) ->
        ImageView(context).apply {
            setImageResource(picture)
            scaleType = ImageView.ScaleType.FIT_CENTER
            contentDescription = words
        }
    }
    private val handler = Handler(Looper.getMainLooper())
    private var shown = 0
    private var running = false

    private val step = object : Runnable {
        override fun run() {
            if (!running) return
            if (images.size > 1) {
                val next = (shown + 1) % images.size
                images[shown].animate().alpha(0f).setDuration(FADE_MS).start()
                images[next].animate().alpha(1f).setDuration(FADE_MS).start()
                shown = next
                name()
            } else {
                // One picture: a slow breath, so it still reads as "hold this".
                val image = images.first()
                val grow = image.scaleX < 1.02f
                image.animate().scaleX(if (grow) 1.05f else 1f).scaleY(if (grow) 1.05f else 1f).setDuration(SHOW_MS - 100).start()
            }
            handler.postDelayed(this, SHOW_MS)
        }
    }

    init {
        background = Ui.rounded(context, R.color.brand_tint, 14)
        val pad = Ui.dp(context, 6)
        setPadding(pad, pad, pad, pad)
        for ((index, image) in images.withIndex()) {
            image.alpha = if (index == 0) 1f else 0f
            addView(image, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        }
        contentDescription = frames.joinToString(", ") { it.second }
        name()
    }

    private fun name() {
        caption?.text = if (frames.size > 1) "${shown + 1}. ${frames[shown].second}" else frames.first().second
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (running) return
        running = true
        handler.postDelayed(step, SHOW_MS)
    }

    override fun onDetachedFromWindow() {
        running = false
        handler.removeCallbacks(step)
        super.onDetachedFromWindow()
    }
}
