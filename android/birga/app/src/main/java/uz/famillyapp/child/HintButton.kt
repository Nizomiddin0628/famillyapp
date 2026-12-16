package uz.famillyapp.child

import uz.famillyapp.tr
import uz.famillyapp.R
import uz.famillyapp.Ui
import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.drawable.ClipDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.LayerDrawable
import android.view.Gravity
import android.widget.LinearLayout

/**
 * "Yordam" under a game: one hint at a tap, then the button fills up again over [refillMs] before
 * the next one can be asked, so a hint helps over a hard spot without giving every answer away.
 * [onHint] gives the hint and says whether there was one to give (false: nothing is used up).
 */
@SuppressLint("ViewConstructor")
class HintButton(context: Context, private val refillMs: Long = 4_000L) : LinearLayout(context) {
    var onHint: () -> Boolean = { false }

    /** Hints given since [reset]. */
    var used = 0
        private set

    private val fill = ClipDrawable(Ui.rounded(context, R.color.saffron_tint, 16), Gravity.START, ClipDrawable.HORIZONTAL)
    private val label = Ui.label(context, "", 15f, R.color.text, weight = 700)
    private var animator: ValueAnimator? = null

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER
        minimumHeight = Ui.dp(context, 48)
        val frame = Ui.rounded(context, R.color.card, 16).apply { setStroke(Ui.dp(context, 1), context.getColor(R.color.line)) }
        background = LayerDrawable(arrayOf<Drawable>(frame, fill))
        addView(label)
        ready()
        Ui.tap(this, 16) {
            if (fill.level >= FULL && onHint()) {
                used++
                refill()
            }
        }
    }

    /** A new round: the count starts again and the button is ready. */
    fun reset() {
        used = 0
        animator?.cancel()
        ready()
    }

    private fun ready() {
        fill.level = FULL
        label.text = "💡 " + tr("Yordam")
        contentDescription = tr("Yordam: bitta maslahat")
    }

    private fun refill() {
        animator?.cancel()
        fill.level = 0
        label.text = tr("Yordam tayyorlanmoqda…")
        contentDescription = label.text
        animator = ValueAnimator.ofInt(0, FULL).setDuration(refillMs).apply {
            addUpdateListener { fill.level = it.animatedValue as Int }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    if (fill.level >= FULL) ready()
                }
            })
            start()
        }
    }

    override fun onDetachedFromWindow() {
        // Jumps to the end: the button is ready again when it comes back.
        animator?.end()
        super.onDetachedFromWindow()
    }

    private companion object {
        const val FULL = 10_000
    }
}
