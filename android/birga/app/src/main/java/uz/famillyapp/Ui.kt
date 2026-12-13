package uz.famillyapp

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
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/**
 * The look of the app, design v3 (dizayn tozalash): one font, Onest, for headings, numbers and
 * text; the colours in res/values/colors.xml; cards with 16 dp corners (20 for the main card of a
 * screen) and buttons with 12 dp corners. v2 had Unbounded for headings and rounder corners
 * everywhere, which made the app look like every generated template.
 * Screens are built in code, without layouts or libraries.
 */
object Ui {
    private val fonts = HashMap<String, Typeface>()

    fun dp(context: Context, value: Int): Int = (value * context.resources.displayMetrics.density).toInt()

    /**
     * Onest is variable: one file holds every weight. [heading] no longer picks another font
     * (Unbounded until v2); a heading is Onest at a heavier weight, so the screens read as one voice.
     */
    @Synchronized
    fun typeface(context: Context, heading: Boolean, weight: Int): Typeface {
        val file = "onest.ttf"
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

    /** A piece of text. [heading] = weight 700 unless given, with slightly tighter letters. */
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
        if (heading) letterSpacing = -0.01f
        setLineSpacing(0f, 1.15f)
    }

    /** The arrow at the end of a row or card that opens something: the icon, never a "›" in text. */
    fun chevron(context: Context, color: Int = R.color.text_second, sizeDp: Int = 20): ImageView = ImageView(context).apply {
        setImageResource(R.drawable.ic_chevron)
        imageTintList = ColorStateList.valueOf(context.getColor(color))
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        layoutParams = LinearLayout.LayoutParams(dp(context, sizeDp), dp(context, sizeDp))
    }

    /**
     * The top of a screen opened over another one: a back button and the screen's name, the same
     * as on the parents' screens (Screen.title). The child's screens had the name only, and the
     * phone's own Back (a swipe from the edge on new phones) was the one way out of them.
     */
    fun header(activity: Activity, title: CharSequence, size: Float = 24f): LinearLayout {
        val row = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val back = ImageView(activity).apply {
            setImageResource(R.drawable.ic_back)
            scaleType = ImageView.ScaleType.CENTER
            background = rounded(activity, R.color.card, 16)
            contentDescription = tr("Orqaga")
        }
        tap(back, 16) { activity.finish() }
        row.addView(back, LinearLayout.LayoutParams(dp(activity, 44), dp(activity, 44)))
        row.addView(View(activity), LinearLayout.LayoutParams(dp(activity, 12), 1))
        row.addView(label(activity, title, size, heading = true), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        return row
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

    /** A card: white (or its dark twin), 16 dp corners. [radiusDp] 20 for the main card of a screen. */
    fun card(context: Context, color: Int = R.color.card, radiusDp: Int = 16): LinearLayout =
        LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(context, color, radiusDp)
            setPadding(dp(context, 20), dp(context, 18), dp(context, 20), dp(context, 18))
        }

    /** The main button of a screen. At least 52 dp tall (the design asks for 44 or more). */
    fun button(context: Context, value: CharSequence, primary: Boolean = true, onClick: () -> Unit): TextView =
        label(context, value, 16f, if (primary) R.color.on_brand else R.color.brand_text, weight = 600).apply {
            gravity = Gravity.CENTER
            minHeight = dp(context, 52)
            setPadding(dp(context, 20), dp(context, 8), dp(context, 20), dp(context, 8))
            background = rounded(context, if (primary) R.color.brand else R.color.brand_tint, 12)
            tap(this, 12, onDark = primary, onClick = onClick)
        }

    /** A button that is waiting for the server: dimmed and not tappable, with [text] on it. */
    fun busy(button: TextView, busy: Boolean, text: CharSequence) {
        button.text = text
        button.isEnabled = !busy
        button.alpha = if (busy) 0.6f else 1f
    }

    /** One place of a bottom menu: its name and icon, whether it is this screen, and what a tap does. */
    class Place(val name: String, val icon: Int, val current: Boolean, val onTap: () -> Unit)

    /** The height of the bottom menu above the navigation bar, in dp. */
    const val MENU_HEIGHT = 72

    /**
     * The bottom menu of both parts: a solid bar across the bottom edge, a hairline above it, the
     * place of this screen marked by a tinted pill behind its icon. Until 0.7 it floated over the
     * page in the colour of the cards, so a card scrolled under it ran into it; now nothing shows
     * through. The page's last lines keep clear of it.
     */
    fun menu(activity: Activity, page: LinearLayout, places: List<Place>) {
        val root = activity.findViewById<View>(android.R.id.content) as? FrameLayout ?: return
        val bar = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(activity.getColor(R.color.card))
            elevation = dp(activity, 12).toFloat()
            // A tap between two places must not reach the page underneath.
            isClickable = true
        }
        bar.addView(View(activity).apply { setBackgroundColor(activity.getColor(R.color.line)) }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(activity, 1)))
        val row = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(activity, 8), 0, dp(activity, 8), 0)
        }
        for (place in places) {
            val ink = if (place.current) R.color.brand_text else R.color.text_second
            val item = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                contentDescription = place.name
            }
            item.addView(ImageView(activity).apply {
                setImageResource(place.icon)
                imageTintList = ColorStateList.valueOf(activity.getColor(ink))
                scaleType = ImageView.ScaleType.CENTER_INSIDE
                setPadding(0, dp(activity, 4), 0, dp(activity, 4))
                background = if (place.current) rounded(activity, R.color.brand_tint, 16) else null
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }, LinearLayout.LayoutParams(dp(activity, 60), dp(activity, 32)))
            item.addView(label(activity, place.name, 12f, ink, weight = if (place.current) 700 else 500).apply {
                maxLines = 1
                gravity = Gravity.CENTER
                setPadding(0, dp(activity, 4), 0, 0)
            })
            tap(item, 16) { place.onTap() }
            row.addView(item, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f))
        }
        bar.addView(row, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(activity, MENU_HEIGHT - 1)))
        root.addView(bar, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM))
        // From Android 15 the app draws behind the navigation bar: the bar's colour goes down to
        // the edge of the screen and its places stay above the navigation bar.
        bar.setOnApplyWindowInsetsListener { view, insets ->
            val bottom = if (Build.VERSION.SDK_INT >= 30) {
                insets.getInsets(WindowInsets.Type.systemBars()).bottom
            } else {
                @Suppress("DEPRECATION")
                insets.systemWindowInsetBottom
            }
            view.setPadding(0, 0, 0, bottom)
            insets
        }
        // A menu added after the first layout would otherwise wait for the next change of the bars.
        bar.requestApplyInsets()
        // The scrolling frame already keeps clear of the navigation bar; the page adds the menu.
        page.setPadding(page.paddingLeft, page.paddingTop, page.paddingRight, dp(activity, MENU_HEIGHT + 24))
    }

    /**
     * [left] and [right] side by side, each half the width and both as tall as the taller one.
     * Every child of such a row has MATCH_PARENT height. One child of another height (a 1 px
     * spacer, say) and LinearLayout gives the whole row that height: in 0.7 that made the tiles
     * of the home screen 1 px tall. So the space between the two is a margin, not a view.
     */
    fun pair(context: Context, left: View, right: View?, gapDp: Int): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        isBaselineAligned = false
        addView(left, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f))
        addView(right ?: View(context), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).apply { leftMargin = dp(context, gapDp) })
    }

    /** The colour of an adult's letter avatar: the number the server keeps (0 to 4), as a colour. */
    fun avatarColor(index: Int): Int = AVATAR_COLORS[index.coerceIn(0, AVATAR_COLORS.size - 1)]

    val AVATAR_COLORS = intArrayOf(R.color.teal_tint, R.color.brand_tint, R.color.saffron_tint, R.color.rose_tint, R.color.violet_tint)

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

/**
 * Children side by side at their own width; one that does not fit starts a new row. A full row is
 * stretched to the whole width, the last of several rows is not. For rows of choices: with equal
 * shares of the width "Bir marta" broke into two lines and the row cut it off.
 */
class Flow(context: Context, private val gapDp: Int = 8) : ViewGroup(context) {
    private var rows: List<List<View>> = emptyList()

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val gap = Ui.dp(context, gapDp)
        val bounded = MeasureSpec.getMode(widthMeasureSpec) != MeasureSpec.UNSPECIFIED
        val free = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
        val kids = (0 until childCount).map { getChildAt(it) }.filter { it.visibility != View.GONE }
        var inner = MeasureSpec.getSize(widthMeasureSpec) - paddingLeft - paddingRight
        for (kid in kids) kid.measure(if (bounded) MeasureSpec.makeMeasureSpec(inner, MeasureSpec.AT_MOST) else free, free)
        if (!bounded) inner = kids.sumOf { it.measuredWidth } + gap * (kids.size - 1).coerceAtLeast(0)
        rows = Rows.split(kids.map { it.measuredWidth }, inner, gap).map { row -> row.map { kids[it] } }
        var height = paddingTop + paddingBottom
        for ((index, row) in rows.withIndex()) {
            val widths = if (index < rows.size - 1 || rows.size == 1) {
                Rows.fill(row.map { it.measuredWidth }, inner, gap)
            } else {
                row.map { it.measuredWidth }
            }
            for ((kid, width) in row.zip(widths)) kid.measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY), free)
            val tall = row.maxOf { it.measuredHeight }
            for (kid in row) {
                if (kid.measuredHeight != tall) {
                    kid.measure(MeasureSpec.makeMeasureSpec(kid.measuredWidth, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(tall, MeasureSpec.EXACTLY))
                }
            }
            height += tall + if (index > 0) gap else 0
        }
        setMeasuredDimension(inner + paddingLeft + paddingRight, resolveSize(height, heightMeasureSpec))
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        val gap = Ui.dp(context, gapDp)
        var y = paddingTop
        for (row in rows) {
            var x = paddingLeft
            for (kid in row) {
                kid.layout(x, y, x + kid.measuredWidth, y + kid.measuredHeight)
                x += kid.measuredWidth + gap
            }
            y += row.maxOf { it.measuredHeight } + gap
        }
    }
}
