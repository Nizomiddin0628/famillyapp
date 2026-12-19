package uz.famillyapp.child

import uz.famillyapp.tr

import uz.famillyapp.BaseActivity

import android.annotation.SuppressLint
import android.content.pm.ActivityInfo
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.Toast

/**
 * One video, playlist or channel the parents chose, or one of the day's video lessons
 * ([VideosActivity]), in YouTube's own player. The player shows no
 * other videos at the end, and a tap on the YouTube logo does not leave Birga.
 */
class PlayerActivity : BaseActivity() {
    companion object {
        const val EXTRA_KIND = "kind"
        const val EXTRA_REF = "ref"
    }

    private lateinit var web: WebView
    private var full: View? = null
    private var fullDone: WebChromeClient.CustomViewCallback? = null
    private val kind by lazy { intent.getStringExtra(EXTRA_KIND).orEmpty() }
    private val ref by lazy { intent.getStringExtra(EXTRA_REF).orEmpty() }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val item = item()
        val html = item?.let { Web.playerPage(it) }
        if (item == null || html == null) {
            finish()
            return
        }
        web = WebView(this)
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            onBackInvokedDispatcher.registerOnBackInvokedCallback(android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT) { back() }
        }
        web.setBackgroundColor(0xFF000000.toInt())
        WebActivity.frame(this, item.title.ifBlank { tr("Video") }, web, dark = true)
        web.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            mediaPlaybackRequiresUserGesture = false
            allowFileAccess = false
            allowContentAccess = false
            setSupportMultipleWindows(false)
        }
        web.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                if (!request.isForMainFrame) return false
                // Only the player page itself; "Watch on YouTube" and the logo would leave the list.
                if (request.url.toString().startsWith(Web.PLAYER_ORIGIN)) return false
                Toast.makeText(this@PlayerActivity, tr("YouTube saytiga oʻtish yopiq"), Toast.LENGTH_SHORT).show()
                return true
            }
        }
        web.webChromeClient = object : WebChromeClient() {
            override fun onShowCustomView(view: View, callback: WebChromeClient.CustomViewCallback) {
                full?.let { onHideCustomView() }
                full = view
                fullDone = callback
                (window.decorView as ViewGroup).addView(view, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
                requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                bars(false)
            }

            override fun onHideCustomView() {
                full?.let { (window.decorView as ViewGroup).removeView(it) }
                full = null
                fullDone?.onCustomViewHidden()
                fullDone = null
                requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                bars(true)
            }
        }
        web.loadDataWithBaseURL(Web.PLAYER_ORIGIN + "/", html, "text/html", "utf-8", null)
    }

    override fun onResume() {
        super.onResume()
        if (::web.isInitialized) web.onResume()
        if (item() == null) finish()
    }

    override fun onPause() {
        // The video stops when the screen goes off or another app comes up.
        if (::web.isInitialized) web.onPause()
        super.onPause()
    }

    /** Back leaves full screen first, then the video. */
    private fun back() {
        if (full != null) web.webChromeClient?.onHideCustomView() else finish()
    }

    @Deprecated("Android 12 and older; newer ones use the callback in onCreate")
    override fun onBackPressed() = back()

    override fun onDestroy() {
        if (::web.isInitialized) web.destroy()
        super.onDestroy()
    }

    /** The video, if the parents still allow it now (study time may have begun), or one of the day's video lessons. */
    private fun item(): WebItem? {
        val allowed = Store.allowed(this)
        return allowed.open(allowed.videos, WebActivity.now()).firstOrNull { it.kind == kind && it.ref == ref }
            ?: if (kind == "video") VideosActivity.lesson(this, ref) else null
    }

    private fun bars(show: Boolean) {
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            val controller = window.insetsController ?: return
            if (show) {
                controller.show(WindowInsets.Type.systemBars())
            } else {
                controller.hide(WindowInsets.Type.systemBars())
                controller.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        } else {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = if (show) 0 else
                (View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY)
        }
    }
}
