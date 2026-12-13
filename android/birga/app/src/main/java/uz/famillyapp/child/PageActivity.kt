package uz.famillyapp.child

import uz.famillyapp.tr

import uz.famillyapp.BaseActivity

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.ProgressBar
import android.widget.FrameLayout
import android.widget.Toast

/**
 * One site the parents allow, inside Birga. A link to that site or its subdomains opens; a link
 * anywhere else does not (a toast says why). Downloads, other apps and new windows are closed.
 */
class PageActivity : BaseActivity() {
    companion object {
        const val EXTRA_SITE = "site"
    }

    private lateinit var web: WebView
    private lateinit var loading: ProgressBar
    private val site by lazy { intent.getStringExtra(EXTRA_SITE).orEmpty() }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!stillAllowed()) {
            finish()
            return
        }
        web = WebView(this)
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            onBackInvokedDispatcher.registerOnBackInvokedCallback(android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT) { back() }
        }
        loading = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply { max = 100 }
        val box = FrameLayout(this)
        box.addView(web, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        box.addView(loading, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, uz.famillyapp.Ui.dp(this, 4)))
        val title = WebActivity.frame(this, site, box)
        web.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            setSupportMultipleWindows(false)
            javaScriptCanOpenWindowsAutomatically = false
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        }
        web.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                if (!request.isForMainFrame) return false
                return !mayOpen(request.url)
            }

            override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                // A page that got here some other way (a script) is stopped too.
                if (url != null && !mayOpen(Uri.parse(url))) view.stopLoading()
                loading.visibility = View.VISIBLE
            }

            override fun onPageFinished(view: WebView, url: String?) {
                loading.visibility = View.GONE
                title.text = view.title?.takeIf { it.isNotBlank() } ?: site
            }
        }
        web.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView, newProgress: Int) {
                loading.progress = newProgress
            }
        }
        web.setDownloadListener { _, _, _, _, _ -> say(tr("Yuklab olish yopiq")) }
        if (savedInstanceState != null) web.restoreState(savedInstanceState) else web.loadUrl("https://$site/")
    }

    override fun onResume() {
        super.onResume()
        // Study time began, or the parents took the site off the list, while it was open.
        if (!stillAllowed()) finish()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        if (::web.isInitialized) web.saveState(outState)
    }

    /** Back goes back inside the site first, then out of it. */
    private fun back() {
        if (::web.isInitialized && web.canGoBack()) web.goBack() else finish()
    }

    @Deprecated("Android 12 and older; newer ones use the callback in onCreate")
    override fun onBackPressed() = back()

    override fun onDestroy() {
        if (::web.isInitialized) web.destroy()
        super.onDestroy()
    }

    private fun stillAllowed(): Boolean {
        val allowed = Store.allowed(this)
        return allowed.open(allowed.sites, WebActivity.now()).any { it.ref == site }
    }

    private fun mayOpen(url: Uri): Boolean {
        if (url.scheme == "about") return true
        if (!Web.isPage(url.scheme)) {
            say(tr("Bu havola boshqa ilovani ochadi, u yopiq"))
            return false
        }
        val allowed = Store.allowed(this)
        if (Web.siteAllowed(url.host, allowed.open(allowed.sites, WebActivity.now()))) return true
        say(tr("{0} ochiq emas. Ota-onangdan qoʻshib berishini soʻra.", url.host ?: ""))
        return false
    }

    private fun say(text: String) {
        Toast.makeText(this, text, Toast.LENGTH_SHORT).show()
    }
}
