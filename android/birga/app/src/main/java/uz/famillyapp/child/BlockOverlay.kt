package uz.famillyapp.child

import uz.famillyapp.tr

import uz.famillyapp.R
import uz.famillyapp.Ui

import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.SystemClock
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher

/**
 * The full-screen window that covers a blocked app. It is drawn over other apps (overlay
 * permission), takes every touch and the Back key, and offers one way out: the home screen.
 *
 * The window is built once, when the service starts, so showing it later costs only the time
 * of putting a ready view on the screen. Call it only from the main thread.
 */
class BlockOverlay(private val context: Context) {
    private val windows = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val titleView: TextView
    private val bodyView: TextView
    private val extraButton: TextView
    private var extraAction: (() -> Unit)? = null
    private val root: FrameLayout
    // An OnBackInvokedCallback; typed loosely because that class does not exist before Android 13.
    private var backCallback: Any? = null

    @Volatile
    var isShowing = false
        private set

    /** When the child last pressed "home" on the window (uptime), so it is not put back at once. */
    @Volatile
    var leftAt = 0L
        private set

    init {
        root = object : FrameLayout(context) {
            // Android 12 and older, and apps that still get key events: Back goes to the home screen.
            override fun dispatchKeyEvent(event: KeyEvent): Boolean {
                if (event.keyCode == KeyEvent.KEYCODE_BACK) {
                    if (event.action == KeyEvent.ACTION_UP) leave()
                    return true
                }
                return super.dispatchKeyEvent(event)
            }

            // Android 13 and newer hand the Back gesture to a callback instead of a key event.
            override fun onAttachedToWindow() {
                super.onAttachedToWindow()
                if (Build.VERSION.SDK_INT >= 33) {
                    val callback = OnBackInvokedCallback { leave() }
                    findOnBackInvokedDispatcher()?.registerOnBackInvokedCallback(
                        OnBackInvokedDispatcher.PRIORITY_DEFAULT, callback,
                    )
                    backCallback = callback
                }
            }

            override fun onDetachedFromWindow() {
                if (Build.VERSION.SDK_INT >= 33) {
                    (backCallback as? OnBackInvokedCallback)?.let {
                        findOnBackInvokedDispatcher()?.unregisterOnBackInvokedCallback(it)
                    }
                    backCallback = null
                }
                super.onDetachedFromWindow()
            }
        }
        root.setBackgroundColor(context.getColor(R.color.block_bg))
        root.isFocusable = true
        root.isFocusableInTouchMode = true
        root.isClickable = true // touches stop here and never reach the app below

        val column = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(Ui.dp(context, 32), Ui.dp(context, 32), Ui.dp(context, 32), Ui.dp(context, 32))
        }
        val star = View(context).apply { setBackgroundResource(R.drawable.ic_launcher_foreground) }
        column.addView(star, LinearLayout.LayoutParams(Ui.dp(context, 132), Ui.dp(context, 132)))
        titleView = Ui.label(context, "", 26f, R.color.block_text, heading = true).apply { gravity = Gravity.CENTER }
        column.addView(titleView)
        bodyView = Ui.label(context, "", 16f, R.color.block_text_second).apply {
            gravity = Gravity.CENTER
            setPadding(0, Ui.dp(context, 12), 0, Ui.dp(context, 28))
        }
        column.addView(bodyView)
        val button = Ui.label(context, tr("Bosh ekranga qaytish"), 16f, R.color.on_brand, weight = 600).apply {
            gravity = Gravity.CENTER
            minHeight = Ui.dp(context, 52)
            setPadding(Ui.dp(context, 28), 0, Ui.dp(context, 28), 0)
            background = GradientDrawable().apply {
                cornerRadius = Ui.dp(context, 16).toFloat()
                setColor(context.getColor(R.color.block_button))
            }
            Ui.tap(this, 16, onDark = true) { leave() }
        }
        column.addView(
            button,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT),
        )
        // A second way out, when there is one: the sites and videos the parent allows, inside Birga.
        extraButton = Ui.label(context, "", 16f, R.color.block_text, weight = 600).apply {
            gravity = Gravity.CENTER
            minHeight = Ui.dp(context, 52)
            setPadding(Ui.dp(context, 28), 0, Ui.dp(context, 28), 0)
            visibility = View.GONE
            Ui.tap(this, 16, onDark = true) {
                val action = extraAction
                leftAt = SystemClock.elapsedRealtime()
                hide()
                action?.invoke()
            }
        }
        column.addView(
            extraButton,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = Ui.dp(context, 8)
            },
        )
        root.addView(
            column,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER,
            ),
        )
    }

    /**
     * Cover the screen. Returns false when the window could not be shown (no overlay permission).
     * [extra] is a second button (its words and what it does), or null.
     */
    fun show(title: String, body: String, extra: Pair<String, () -> Unit>? = null): Boolean {
        titleView.text = title
        bodyView.text = body
        extraButton.text = extra?.first.orEmpty()
        extraAction = extra?.second
        extraButton.visibility = if (extra == null) View.GONE else View.VISIBLE
        if (isShowing) return true
        if (!Permissions.hasOverlay(context)) return false
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.OPAQUE,
        )
        return try {
            windows.addView(root, params)
            root.requestFocus()
            isShowing = true
            true
        } catch (e: Exception) {
            Journal.add(context, "ERROR", "block window failed: ${e.javaClass.simpleName} ${e.message}")
            false
        }
    }

    fun hide() {
        if (!isShowing) return
        try {
            windows.removeView(root)
        } catch (e: Exception) {
            // Already gone (for example the service is stopping).
        }
        isShowing = false
    }

    /**
     * Send the blocked app to the background. A covered app would keep running (a video would go
     * on playing under the window); on the home screen it stops.
     */
    fun goHome() {
        val home = Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_HOME)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            context.startActivity(home)
        } catch (e: Exception) {
            Journal.add(context, "ERROR", "could not open the home screen: ${e.javaClass.simpleName}")
        }
    }

    private fun leave() {
        leftAt = SystemClock.elapsedRealtime()
        goHome()
        hide()
    }
}
