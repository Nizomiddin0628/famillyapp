package uz.famillyapp.parent

import uz.famillyapp.R
import uz.famillyapp.Ui
import uz.famillyapp.tr

import android.app.Activity
import android.content.res.ColorStateList
import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView

/**
 * A menu that slides in from the left over the page, with a dimmed page behind it (a tap there or
 * Back closes it). Android's own drawer needs a library; this one is a panel on the screen's frame,
 * as the bottom menu is (Ui.menu). The page fills it with [open]'s column.
 */
class SideMenu(private val activity: Activity) {
    private var scrim: View? = null
    private var panel: View? = null

    val isOpen: Boolean get() = panel != null

    /** One line of the menu: an icon on its tint, a name; [current] is marked. */
    fun item(icon: Int, tint: Int, name: String, current: Boolean = false, onTap: () -> Unit): View {
        val row = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = Ui.dp(activity, 52)
            setPadding(Ui.dp(activity, 8), Ui.dp(activity, 4), Ui.dp(activity, 8), Ui.dp(activity, 4))
            if (current) background = Ui.rounded(activity, R.color.brand_tint, 14)
            contentDescription = if (current) tr("{0}, hozir shu", name) else name
        }
        row.addView(ImageView(activity).apply {
            setImageResource(icon)
            imageTintList = ColorStateList.valueOf(activity.getColor(R.color.text))
            val inset = Ui.dp(activity, 8)
            setPadding(inset, inset, inset, inset)
            background = Ui.rounded(activity, tint, 11)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }, LinearLayout.LayoutParams(Ui.dp(activity, 36), Ui.dp(activity, 36)))
        row.addView(Ui.label(activity, name, 15f, if (current) R.color.brand_text else R.color.text, weight = if (current) 700 else 600),
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { leftMargin = Ui.dp(activity, 12) })
        Ui.tap(row, 14) {
            close()
            onTap()
        }
        return row
    }

    /** The small heading over a group of lines. */
    fun caption(name: String): View = Ui.label(activity, name.uppercase(), 12f, R.color.text_second, weight = 700).apply {
        letterSpacing = 0.04f
        setPadding(Ui.dp(activity, 8), Ui.dp(activity, 14), 0, Ui.dp(activity, 4))
    }

    fun open(column: LinearLayout) {
        if (isOpen) return
        val root = activity.findViewById<View>(android.R.id.content) as? FrameLayout ?: return
        val shade = View(activity).apply {
            setBackgroundColor(0x73000000)
            alpha = 0f
            isClickable = true
            contentDescription = tr("Menyuni yopish")
            setOnClickListener { close() }
        }
        root.addView(shade, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        val width = minOf(Ui.dp(activity, 320), (activity.resources.displayMetrics.widthPixels * 0.86f).toInt())
        column.setPadding(Ui.dp(activity, 14), Ui.dp(activity, 16), Ui.dp(activity, 14), Ui.dp(activity, 24))
        val side = ScrollView(activity).apply {
            addView(column)
            setBackgroundColor(activity.getColor(R.color.card))
            elevation = Ui.dp(activity, 16).toFloat()
            isClickable = true
            translationX = -width.toFloat()
        }
        // The panel goes under the status bar and over the navigation bar from Android 15: its lines keep clear.
        side.setOnApplyWindowInsetsListener { view, insets ->
            if (Build.VERSION.SDK_INT >= 30) {
                val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                view.setPadding(bars.left, bars.top, 0, bars.bottom)
            } else {
                @Suppress("DEPRECATION")
                view.setPadding(insets.systemWindowInsetLeft, insets.systemWindowInsetTop, 0, insets.systemWindowInsetBottom)
            }
            insets
        }
        root.addView(side, FrameLayout.LayoutParams(width, FrameLayout.LayoutParams.MATCH_PARENT, Gravity.START))
        side.requestApplyInsets()
        scrim = shade
        panel = side
        shade.animate().alpha(1f).setDuration(200).start()
        side.animate().translationX(0f).setDuration(220).start()
    }

    fun close() {
        val side = panel ?: return
        val shade = scrim
        panel = null
        scrim = null
        val root = side.parent as? FrameLayout
        shade?.animate()?.alpha(0f)?.setDuration(180)?.start()
        side.animate().translationX(-side.width.toFloat()).setDuration(180).withEndAction {
            root?.removeView(side)
            if (shade != null) root?.removeView(shade)
        }.start()
    }
}
