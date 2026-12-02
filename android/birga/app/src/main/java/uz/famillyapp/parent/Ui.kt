package uz.famillyapp.parent

import uz.famillyapp.R

import android.app.Activity
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.graphics.drawable.StateListDrawable
import android.os.Build
import android.util.TypedValue
import android.view.View
import android.view.WindowInsets
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/**
 * The look of the app, from design v2: Unbounded for headings and big numbers, Onest for text,
 * the colours in res/values/colors.xml, cards with 22 dp corners and buttons with 16 dp corners.
 * Screens are built in code, without layouts or libraries.
 */
object Ui {
    private val fonts = HashMap<String, Typeface>()

    fun dp(context: Context, value: Int): Int = (value * context.resources.displayMetrics.density).toInt()

    /** Both fonts are variable: one file holds every weight. [heading] = Unbounded, otherwise Onest. */
    @Synchronized
    fun typeface(context: Context, heading: Boolean, weight: Int): Typeface {
        val file = if (heading) "unbounded.ttf" else "onest.ttf"
        val key = "$file:$weight"
        fonts[key]?.let { return it }
        val made = try {
            Typeface.Builder(context.assets, "fonts/$file").setFontVariationSettings("'wght' $weight").build()
        } catch (e: Exception) {
            null
        } ?: if (weight >= 600) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        fonts[key] = made
        return made
    }

    /** A piece of text. [heading] = Unbounded (weight 700 unless given), otherwise Onest. */
    fun label(
        context: Context,
        value: CharSequence,
        size: Float,
        color: Int = R.color.text,
        weight: Int = 0,
        heading: Boolean = false,
    ): TextView = TextView(context).apply {
        text = value
        setTextSize(TypedValue.COMPLEX_UNIT_SP, size)
        setTextColor(context.getColor(color))
        typeface = typeface(context, heading, if (weight != 0) weight else if (heading) 700 else 400)
        setLineSpacing(0f, 1.15f)
    }

    fun rounded(context: Context, color: Int, radiusDp: Int): GradientDrawable = GradientDrawable().apply {
        cornerRadius = dp(context, radiusDp).toFloat()
        setColor(context.getColor(color))
    }

    /** A field's background: filled, and with a brand-coloured edge while it is being typed in. */
    fun fieldBackground(context: Context, color: Int, radiusDp: Int = 14): Drawable = StateListDrawable().apply {
        addState(
            intArrayOf(android.R.attr.state_focused),
            rounded(context, color, radiusDp).apply { setStroke(dp(context, 2), context.getColor(R.color.brand)) },
        )
        addState(intArrayOf(), rounded(context, color, radiusDp))
    }

    /**
     * Makes [view] answer a tap the way Android buttons do: a ripple inside its rounded corners.
     * Without it a tap leaves no trace and the screen feels broken.
     */
    fun tap(view: View, radiusDp: Int, onDark: Boolean = false, onClick: () -> Unit) {
        // White over a brand-coloured button; the text colour, faint, over cards (dark in light mode, light in dark).
        val wave = if (onDark) 0x40FFFFFF else (view.context.getColor(R.color.text) and 0x00FFFFFF) or 0x24000000
        val mask = GradientDrawable().apply {
            cornerRadius = dp(view.context, radiusDp).toFloat()
            setColor(0xFFFFFFFF.toInt())
        }
        view.foreground = RippleDrawable(ColorStateList.valueOf(wave), null, mask)
        view.isClickable = true
        view.isFocusable = true
        view.setOnClickListener { onClick() }
    }

    /** A card: white (or its dark twin), 22 dp corners. [radiusDp] 28 for the main card of a screen. */
    fun card(context: Context, color: Int = R.color.card, radiusDp: Int = 22): LinearLayout =
        LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(context, color, radiusDp)
            setPadding(dp(context, 20), dp(context, 18), dp(context, 20), dp(context, 18))
        }

    /** The main button of a screen. At least 52 dp tall (the design asks for 44 or more). */
    fun button(context: Context, value: CharSequence, primary: Boolean = true, onClick: () -> Unit): TextView =
        label(context, value, 16f, if (primary) R.color.on_brand else R.color.brand, weight = 600).apply {
            gravity = android.view.Gravity.CENTER
            minHeight = dp(context, 52)
            setPadding(dp(context, 20), dp(context, 8), dp(context, 20), dp(context, 8))
            background = rounded(context, if (primary) R.color.brand else R.color.brand_tint, 16)
            tap(this, 16, onDark = primary, onClick = onClick)
        }

    /** A button that is waiting for the server: dimmed and not tappable, with [text] on it. */
    fun busy(button: TextView, busy: Boolean, text: CharSequence) {
        button.text = text
        button.isEnabled = !busy
        button.alpha = if (busy) 0.6f else 1f
    }

    /** Space between two views of a column. */
    fun gap(context: Context, heightDp: Int): View =
        View(context).apply { layoutParams = LinearLayout.LayoutParams(1, dp(context, heightDp)) }

    /**
     * The frame of every screen: a scrolling column that keeps clear of the status bar, the
     * navigation bar and the keyboard. From Android 15 an app draws behind those bars.
     */
    fun page(activity: Activity): LinearLayout {
        val column = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(activity, 20), dp(activity, 20), dp(activity, 20), dp(activity, 28))
        }
        val scroll = ScrollView(activity).apply {
            isFillViewport = true
            addView(column)
        }
        scroll.setOnApplyWindowInsetsListener { view, insets ->
            if (Build.VERSION.SDK_INT >= 30) {
                val bars = insets.getInsets(
                    WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout() or WindowInsets.Type.ime(),
                )
                view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            } else {
                @Suppress("DEPRECATION")
                view.setPadding(
                    insets.systemWindowInsetLeft,
                    insets.systemWindowInsetTop,
                    insets.systemWindowInsetRight,
                    insets.systemWindowInsetBottom,
                )
            }
            insets
        }
        activity.setContentView(scroll)
        return column
    }
}
