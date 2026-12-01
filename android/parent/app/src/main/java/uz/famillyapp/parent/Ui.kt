package uz.famillyapp.parent

import android.app.Activity
import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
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

    /** Both fonts are variable: one file holds every weight. */
    @Synchronized
    private fun font(context: Context, file: String, weight: Int): Typeface {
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
        typeface = if (heading) {
            font(context, "unbounded.ttf", if (weight == 0) 700 else weight)
        } else {
            font(context, "onest.ttf", if (weight == 0) 400 else weight)
        }
        setLineSpacing(0f, 1.15f)
    }

    fun rounded(context: Context, color: Int, radiusDp: Int): GradientDrawable = GradientDrawable().apply {
        cornerRadius = dp(context, radiusDp).toFloat()
        setColor(context.getColor(color))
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
            isClickable = true
            isFocusable = true
            setOnClickListener { onClick() }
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
