package uz.famillyapp

import android.app.Activity
import android.content.res.Configuration
import android.graphics.drawable.Animatable
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.WindowInsetsController
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import java.util.WeakHashMap

/**
 * The opening animation over the first screen of a part (parent, child, teacher). Before this cover the
 * phone's own opening screen went away as soon as StartActivity started, and the light, empty
 * screen stood still until the home screen was ready: it looked frozen. Now the home screen's
 * window starts as the same brand blue with the logo (HomeTheme), and this cover keeps the logo
 * moving (the animated logo runs on the phone's render thread, so it keeps moving while the
 * screen is being built) until the screen is ready and at least [SHORTEST_MS] have passed, then
 * fades away.
 */
object Splash {
    /** Put on the intent by StartActivity: this screen opens the app. */
    const val EXTRA = "opening"
    private const val SHORTEST_MS = 1300L
    private const val FADE_MS = 380L
    /** The longest the cover waits for a screen that said it waits (the parents' home and its answers). */
    private const val LONGEST_MS = 4500L
    private const val TAG = "birga_splash"
    private val pending = WeakHashMap<Activity, () -> Unit>()

    /**
     * Call at the start of onCreate (after super.onCreate). The window's own background goes back
     * to the app's; when the screen is new, the cover goes on top until the screen is ready: its
     * first frame, or with [waits] until it calls [ready] (at most [LONGEST_MS]).
     */
    @Suppress("DEPRECATION") // the bars' colours: up to Android 14 they are not drawn over
    fun cover(activity: Activity, savedInstanceState: android.os.Bundle?, waits: Boolean = false) {
        activity.window.setBackgroundDrawable(ColorDrawable(activity.getColor(R.color.bg)))
        if (savedInstanceState != null) return
        // Opening the app shows the whole animation; coming in from another part, a short one.
        val shortest = if (activity.intent.getBooleanExtra(EXTRA, false)) SHORTEST_MS else SHORTEST_MS / 3
        activity.intent.removeExtra(EXTRA)
        val decor = activity.window.decorView as? ViewGroup ?: return
        if (decor.findViewWithTag<View>(TAG) != null) return
        val started = SystemClock.elapsedRealtime()

        val layer = FrameLayout(activity).apply {
            tag = TAG
            setBackgroundColor(activity.getColor(R.color.brand))
            isClickable = true // nothing under it is pressed by mistake
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        }
        // The logo stands where the window's own logo stood, so nothing jumps; the words go under it.
        val logo = ImageView(activity).apply {
            setImageDrawable(activity.getDrawable(R.drawable.splash_pulse))
        }
        layer.addView(logo, FrameLayout.LayoutParams(Ui.dp(activity, 160), Ui.dp(activity, 160), Gravity.CENTER))
        val column = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            translationY = Ui.dp(activity, 150).toFloat()
        }
        val name = Ui.label(activity, "Birga", 30f, R.color.on_brand, heading = true, weight = 700).apply {
            gravity = Gravity.CENTER
            alpha = 0f
            translationY = Ui.dp(activity, 12).toFloat()
        }
        column.addView(name)
        val line = Ui.label(activity, tr("Butun oila uchun"), 15f, R.color.on_brand).apply {
            gravity = Gravity.CENTER
            alpha = 0f
        }
        column.addView(line)
        column.addView(Ui.gap(activity, 22))
        val dots = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        val dotViews = (0 until 3).map {
            View(activity).apply {
                background = Ui.rounded(activity, R.color.on_brand, 4)
                alpha = 0.3f
            }.also { dot ->
                dots.addView(dot, LinearLayout.LayoutParams(Ui.dp(activity, 8), Ui.dp(activity, 8)).apply {
                    if (it > 0) leftMargin = Ui.dp(activity, 8)
                })
            }
        }
        column.addView(dots)
        layer.addView(column, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER,
        ))
        decor.addView(layer, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        val window = activity.window
        val statusColor = window.statusBarColor
        val navColor = window.navigationBarColor
        window.statusBarColor = activity.getColor(R.color.brand)
        window.navigationBarColor = activity.getColor(R.color.brand)
        bars(activity, light = false)
        val restore = {
            window.statusBarColor = statusColor
            window.navigationBarColor = navColor
            bars(activity, light = !night(activity))
        }

        (logo.drawable as? Animatable)?.start()
        name.animate().alpha(1f).translationY(0f).setStartDelay(350).setDuration(450).setInterpolator(DecelerateInterpolator()).start()
        line.animate().alpha(0.85f).setStartDelay(550).setDuration(450).start()
        val handler = Handler(Looper.getMainLooper())
        var step = 0
        val pulse = object : Runnable {
            override fun run() {
                if (layer.parent == null) return
                dotViews.forEachIndexed { i, dot -> dot.animate().alpha(if (i == step % 3) 1f else 0.3f).setDuration(220).start() }
                step++
                handler.postDelayed(this, 260)
            }
        }
        handler.post(pulse)

        var done = false
        val finish = {
            if (!done) {
                done = true
                pending.remove(activity)
                val left = (shortest - (SystemClock.elapsedRealtime() - started)).coerceAtLeast(0L)
                handler.postDelayed({ uncover(layer, logo, restore) }, left)
            }
        }
        if (waits) {
            pending[activity] = finish
            handler.postDelayed({ finish() }, LONGEST_MS)
        } else {
            firstFrame(decor) { finish() }
        }
    }

    /** The screen that [cover]ed with waits is ready: the cover goes once it has drawn. */
    fun ready(activity: Activity) {
        val finish = pending[activity] ?: return
        firstFrame(activity.window.decorView) { finish() }
    }

    /**
     * Runs [work] after the cover has shown its first frame, so the moving logo is on screen while
     * a heavy screen is built; without a cover, at once.
     */
    fun after(activity: Activity, work: () -> Unit) {
        val decor = activity.window.decorView
        if (decor.findViewWithTag<View>(TAG) == null) work() else firstFrame(decor, work)
    }

    /** Once the next frame is drawn (a listener can't be taken off while it is called, hence the post). */
    private fun firstFrame(view: View, work: () -> Unit) {
        val handler = Handler(Looper.getMainLooper())
        val observer = view.viewTreeObserver
        val listener = object : ViewTreeObserver.OnDrawListener {
            var called = false
            override fun onDraw() {
                if (called) return
                called = true
                handler.post {
                    if (observer.isAlive) observer.removeOnDrawListener(this)
                    work()
                }
            }
        }
        observer.addOnDrawListener(listener)
        view.invalidate()
    }

    private fun uncover(layer: View, logo: View, restore: () -> Unit) {
        if (layer.parent == null) return
        restore()
        logo.animate().scaleX(1.15f).scaleY(1.15f).setDuration(FADE_MS).start()
        layer.animate().alpha(0f).setDuration(FADE_MS).withEndAction {
            (layer.parent as? ViewGroup)?.removeView(layer)
        }.start()
    }

    private fun night(activity: Activity): Boolean =
        activity.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES

    /** Light bars: dark icons over the light app; over the blue cover the icons are white. */
    @Suppress("DEPRECATION")
    private fun bars(activity: Activity, light: Boolean) {
        if (Build.VERSION.SDK_INT >= 30) {
            val flags = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
            activity.window.insetsController?.setSystemBarsAppearance(if (light) flags else 0, flags)
        } else {
            val view = activity.window.decorView
            val flags = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
            view.systemUiVisibility = if (light) view.systemUiVisibility or flags else view.systemUiVisibility and flags.inv()
        }
    }
}
