package uz.famillyapp.child

import uz.famillyapp.tr

import uz.famillyapp.BaseActivity
import uz.famillyapp.R
import uz.famillyapp.Ui

import android.app.Activity
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Birga's safe internet: the sites and the YouTube videos the parents allow. A site opens in
 * [PageActivity], which stays inside that site; a video plays in [PlayerActivity], with no other
 * videos around it. During study time only the lessons of that subject are listed.
 */
class WebActivity : BaseActivity() {

    private lateinit var list: LinearLayout
    private var shown = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val page = Ui.page(this)
        page.addView(Ui.label(this, tr("Saytlar va videolar"), 24f, heading = true))
        page.addView(Ui.gap(this, 6))
        page.addView(Ui.label(this, tr("Ota-onang ruxsat bergan saytlar va videolar shu yerda ochiladi."), 15f, R.color.text_second))
        page.addView(Ui.gap(this, 16))
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        page.addView(list)
    }

    override fun onResume() {
        super.onResume()
        show()
        // The parents may have just added something: ask the server, then draw again.
        Sync.rules(this)
        list.postDelayed({ if (!isFinishing) show() }, 2_500)
    }

    private fun show() {
        val now = now()
        val allowed = Store.allowed(this)
        val sites = allowed.open(allowed.sites, now)
        val videos = allowed.open(allowed.videos, now)
        val fingerprint = "$sites|$videos|${allowed.studying(now)}"
        if (fingerprint == shown) return
        shown = fingerprint
        list.removeAllViews()
        if (allowed.studying(now)) {
            val card = Ui.card(this, R.color.brand_tint)
            val subject = allowed.studySubject.ifBlank { tr("dars") }
            card.addView(Ui.label(this, tr("Hozir dars vaqti: {0}", subject), 16f, weight = 600))
            card.addView(Ui.label(this, tr("{0} gacha faqat shu darsning saytlari va videolari ochiq.", clock(allowed.studyUntil ?: 0L)), 14f, R.color.text_second))
            list.addView(card)
            list.addView(Ui.gap(this, 16))
        }
        if (sites.isEmpty() && videos.isEmpty()) {
            val empty = Ui.card(this)
            empty.addView(Ui.label(this, tr("Ota-onang hali sayt yoki video qoʻshmagan."), 15f, R.color.text_second))
            empty.addView(Ui.label(this, tr("Ota-onangdan Birga ilovasida qoʻshib berishini soʻra."), 14f, R.color.text_second))
            list.addView(empty)
            return
        }
        if (sites.isNotEmpty()) {
            list.addView(Ui.label(this, tr("Saytlar"), 19f, heading = true))
            list.addView(Ui.gap(this, 10))
            for (site in sites) {
                list.addView(row(R.drawable.ic_globe, R.color.teal_tint, site.title.ifBlank { site.ref }, listOf(site.ref, site.subject)) {
                    startActivity(Intent(this, PageActivity::class.java).putExtra(PageActivity.EXTRA_SITE, site.ref))
                })
                list.addView(Ui.gap(this, 8))
            }
            list.addView(Ui.gap(this, 12))
        }
        if (videos.isNotEmpty()) {
            list.addView(Ui.label(this, tr("Videolar"), 19f, heading = true))
            list.addView(Ui.gap(this, 10))
            for (video in videos) {
                val kind = when (video.kind) {
                    "playlist" -> tr("Pleylist")
                    "channel" -> tr("Kanal")
                    else -> tr("Video")
                }
                list.addView(row(R.drawable.ic_play, R.color.saffron_tint, video.title.ifBlank { kind }, listOf(kind, video.subject)) {
                    startActivity(
                        Intent(this, PlayerActivity::class.java)
                            .putExtra(PlayerActivity.EXTRA_KIND, video.kind)
                            .putExtra(PlayerActivity.EXTRA_REF, video.ref),
                    )
                })
                list.addView(Ui.gap(this, 8))
            }
        }
    }

    private fun row(icon: Int, tint: Int, name: String, under: List<String>, onTap: () -> Unit): View {
        val card = Ui.card(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(Ui.dp(this@WebActivity, 16), Ui.dp(this@WebActivity, 14), Ui.dp(this@WebActivity, 16), Ui.dp(this@WebActivity, 14))
        }
        card.addView(ImageView(this).apply {
            setImageResource(icon)
            imageTintList = android.content.res.ColorStateList.valueOf(getColor(R.color.text))
            val inset = Ui.dp(this@WebActivity, 11)
            setPadding(inset, inset, inset, inset)
            background = Ui.rounded(this@WebActivity, tint, 12)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }, LinearLayout.LayoutParams(Ui.dp(this, 44), Ui.dp(this, 44)))
        val words = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        words.addView(Ui.label(this, name, 17f, weight = 600).apply { maxLines = 2 })
        val hint = under.filter { it.isNotBlank() }.joinToString(" · ")
        if (hint.isNotEmpty()) words.addView(Ui.label(this, hint, 13f, R.color.text_second).apply { maxLines = 1 })
        card.addView(words, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
            leftMargin = Ui.dp(this@WebActivity, 12)
        })
        card.addView(Ui.chevron(this))
        card.contentDescription = listOf(name, hint).filter { it.isNotEmpty() }.joinToString(". ")
        Ui.tap(card, 16) { onTap() }
        return card
    }

    private fun clock(time: Long): String {
        val format = SimpleDateFormat("HH:mm", Locale.US)
        return format.format(Date(time - (now() - System.currentTimeMillis())))
    }

    companion object {
        fun now(): Long = TrueTime.now(System.currentTimeMillis(), SystemClock.elapsedRealtime())

        /**
         * The frame of the site and video screens: a bar with Back and a title over [content],
         * clear of the status and navigation bars. Returns the title, to change it later.
         */
        fun frame(activity: Activity, title: String, content: View, dark: Boolean = false): TextView {
            val root = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundColor(activity.getColor(if (dark) R.color.block_bg else R.color.bg))
            }
            val bar = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(Ui.dp(activity, 12), Ui.dp(activity, 8), Ui.dp(activity, 16), Ui.dp(activity, 8))
            }
            val back = ImageView(activity).apply {
                setImageResource(R.drawable.ic_back)
                imageTintList = android.content.res.ColorStateList.valueOf(activity.getColor(if (dark) R.color.block_text else R.color.text))
                scaleType = ImageView.ScaleType.CENTER
                contentDescription = tr("Orqaga")
            }
            Ui.tap(back, 16, onDark = dark) { activity.finish() }
            bar.addView(back, LinearLayout.LayoutParams(Ui.dp(activity, 44), Ui.dp(activity, 44)))
            val titleView = Ui.label(activity, title, 17f, if (dark) R.color.block_text else R.color.text, weight = 600).apply {
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
            }
            bar.addView(titleView, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                leftMargin = Ui.dp(activity, 8)
            })
            root.addView(bar)
            root.addView(content, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
            root.setOnApplyWindowInsetsListener { view, insets ->
                if (Build.VERSION.SDK_INT >= 30) {
                    val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                    view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
                } else {
                    @Suppress("DEPRECATION")
                    view.setPadding(insets.systemWindowInsetLeft, insets.systemWindowInsetTop, insets.systemWindowInsetRight, insets.systemWindowInsetBottom)
                }
                insets
            }
            activity.setContentView(root)
            return titleView
        }
    }
}
