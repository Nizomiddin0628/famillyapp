package uz.famillyapp.probe

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

/**
 * The full-screen window that covers a blocked app. It is drawn over other apps (overlay
 * permission), takes every touch and the Back key, and offers one way out: the home screen.
 * Call it only from the main thread.
 */
class BlockOverlay(private val context: Context) {
    private val windows = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private var view: View? = null
    private var shownFor: String? = null

    val isShowing: Boolean get() = view != null

    /** Cover [packageName]. [onScreenSince] is when that app came to the front, for the delay in the journal. */
    fun show(packageName: String, onScreenSince: Long) {
        if (view != null && shownFor == packageName) return
        hide()
        if (!Permissions.hasOverlay(context)) {
            ProbeLog.add(context, "ERROR", "no overlay permission, could not block $packageName")
            return
        }
        val root = build()
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.OPAQUE,
        )
        try {
            windows.addView(root, params)
        } catch (e: Exception) {
            ProbeLog.add(context, "ERROR", "overlay failed: ${e.javaClass.simpleName} ${e.message}")
            return
        }
        root.requestFocus()
        view = root
        shownFor = packageName
        val delay = System.currentTimeMillis() - onScreenSince
        ProbeLog.add(context, "BLOCK", "pkg=$packageName ms=$delay")
    }

    fun hide() {
        val current = view ?: return
        try {
            windows.removeView(current)
        } catch (e: Exception) {
            // Already gone (for example the service is stopping).
        }
        view = null
        shownFor = null
    }

    private fun goHome() {
        val home = Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_HOME)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            context.startActivity(home)
        } catch (e: Exception) {
            ProbeLog.add(context, "ERROR", "could not open the home screen: ${e.javaClass.simpleName}")
        }
    }

    private fun dp(value: Int): Int = (value * context.resources.displayMetrics.density).toInt()

    private fun build(): View {
        val root = object : FrameLayout(context) {
            override fun dispatchKeyEvent(event: KeyEvent): Boolean {
                if (event.keyCode == KeyEvent.KEYCODE_BACK) {
                    if (event.action == KeyEvent.ACTION_UP) goHome()
                    return true
                }
                return super.dispatchKeyEvent(event)
            }
        }
        root.setBackgroundColor(Color.parseColor("#141A3D"))
        root.isFocusable = true
        root.isFocusableInTouchMode = true
        root.isClickable = true // touches stop here and never reach the app below

        val column = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(32), dp(32), dp(32), dp(32))
        }
        column.addView(TextView(context).apply {
            text = "Bu ilova hozir yopiq"
            textSize = 26f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
        })
        column.addView(TextView(context).apply {
            text = "Sinov ilovasi: bloklash ishlayapti.\nBosh ekranga qayting."
            textSize = 16f
            setTextColor(Color.parseColor("#C5CBEE"))
            gravity = Gravity.CENTER
            setPadding(0, dp(12), 0, dp(28))
        })
        column.addView(Button(context).apply {
            text = "Bosh ekranga qaytish"
            isAllCaps = false
            textSize = 16f
            setOnClickListener { goHome() }
        })
        root.addView(
            column,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER,
            ),
        )
        return root
    }
}
