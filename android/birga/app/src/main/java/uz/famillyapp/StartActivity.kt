package uz.famillyapp

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.widget.ImageView
import android.widget.LinearLayout

/**
 * Whose phone this is: chosen once, on the first start. A parent's phone gets the parent part
 * (family, tasks, rules), a child's phone the helper that keeps the rules, a kindergarten teacher's
 * or a school teacher's phone their group (0.12, kinder/). The language is chosen at the top.
 *
 * Once a child's phone is connected to a family it always opens as the child's: only a parent
 * can let it go (by disconnecting it), so a child cannot leave the rules by choosing again.
 */
class StartActivity : BaseActivity() {
    @Suppress("DEPRECATION") // overridePendingTransition: its replacement is Android 14 only
    override fun onCreate(savedInstanceState: Bundle?) {
        // A phone that knows its part goes straight on: the brand blue (StartTheme) stays, and the
        // part's home opens over it with the moving logo (Splash). Only the role chooser takes the
        // app's own look.
        val known = Role.screen(this)
        if (known == null) setTheme(R.style.AppTheme)
        super.onCreate(savedInstanceState)
        // The channels before any push can come; the token for whichever part this phone is.
        PushInbox.channels(this)
        uz.famillyapp.lib.Push.refresh(this)
        if (known != null) {
            startActivity(Intent(this, known).putExtra(Splash.EXTRA, true))
            overridePendingTransition(0, 0)
            pushed(known)
            finish()
            return
        }
        draw()
    }

    /** A tapped Bogʻcha va maktab notification opens its screen over the part's home (0.12). */
    private fun pushed(home: Class<*>) {
        fun extra(key: String) = intent.getStringExtra("push_$key") ?: intent.getStringExtra(key)
        val kind = extra("kind") ?: return
        if (!kind.startsWith("kinder")) return
        val enrollment = extra("enrollment").orEmpty()
        val teacher = home == uz.famillyapp.kinder.TeacherActivity::class.java
        val next = when {
            teacher && kind == "kinder_join" -> Intent(this, uz.famillyapp.kinder.GroupActivity::class.java)
            teacher && enrollment.isNotEmpty() -> Intent(this, uz.famillyapp.kinder.ThreadActivity::class.java)
                .putExtra("enrollment", enrollment).putExtra("role", "teacher").putExtra("title", extra("child_name").orEmpty())
            !teacher && kind == "kinder_reply" && enrollment.isNotEmpty() -> Intent(this, uz.famillyapp.kinder.ThreadActivity::class.java)
                .putExtra("enrollment", enrollment).putExtra("role", "parent")
            !teacher && !extra("child").isNullOrEmpty() -> Intent(this, uz.famillyapp.kinder.KinderActivity::class.java)
                .putExtra("child", extra("child")).putExtra("name", extra("child_name").orEmpty())
            else -> null
        }
        next?.let { startActivity(it) }
    }

    private fun draw() {
        val page = Ui.page(this)
        page.gravity = Gravity.CENTER_HORIZONTAL
        // The language first: everything below is drawn in it.
        val languages = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        val now = Lang.chosen(this)
        for ((index, code) in L.ALL.withIndex()) {
            val on = code == now
            languages.addView(Ui.label(this, Lang.name(code), 14f, if (on) R.color.on_brand else R.color.brand_text, weight = 600).apply {
                gravity = Gravity.CENTER
                minHeight = Ui.dp(this@StartActivity, 40)
                setPadding(Ui.dp(this@StartActivity, 14), 0, Ui.dp(this@StartActivity, 14), 0)
                background = Ui.rounded(this@StartActivity, if (on) R.color.brand else R.color.brand_tint, 20)
                Ui.tap(this, 20, onDark = on) {
                    if (!on) {
                        Lang.pick(this@StartActivity, code)
                        recreate()
                    }
                }
            }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { if (index > 0) leftMargin = Ui.dp(this@StartActivity, 8) })
        }
        page.addView(languages)
        page.addView(Ui.gap(this, 16))
        page.addView(ImageView(this).apply {
            setImageResource(R.drawable.ic_logo)
            contentDescription = tr("Birga")
        }, LinearLayout.LayoutParams(Ui.dp(this, 96), Ui.dp(this, 96)))
        page.addView(Ui.gap(this, 14))
        page.addView(Ui.label(this, tr("Birga"), 32f, R.color.brand_text, heading = true, weight = 700).apply { gravity = Gravity.CENTER })
        page.addView(Ui.gap(this, 6))
        page.addView(Ui.label(this, tr("Butun oila uchun: vazifalar, sovgʻalar va meʼyorida ekran vaqti"), 16f, R.color.text_second).apply {
            gravity = Gravity.CENTER
        })
        page.addView(Ui.gap(this, 32))
        page.addView(Ui.label(this, tr("Bu telefon kimniki?"), 20f, heading = true, weight = 600).apply { gravity = Gravity.CENTER })
        page.addView(Ui.gap(this, 16))
        page.addView(choice(
            tr("Ota-onaniki"),
            tr("Vazifa bering, ekran vaqtini belgilang, farzandingiz qayerdaligini biling. Buvi va bobo ham shuni tanlaydi."),
            R.color.brand,
            R.color.on_brand,
        ) { go(Role.PARENT) }, wide())
        page.addView(Ui.gap(this, 12))
        page.addView(choice(
            tr("Bolaniki"),
            tr("Ota-ona bergan QR yoki kod bilan oilaga ulanadi. Vazifa, ball va sovgʻalar shu yerda."),
            R.color.saffron,
            R.color.on_saffron,
        ) { go(Role.CHILD) }, wide())
        page.addView(Ui.gap(this, 12))
        page.addView(choice(
            tr("Tarbiyachi yoki oʻqituvchiniki"),
            tr("Bogʻcha guruhi yoki maktab sinfi: ota-onalarning xabarlari, davomat va bugungi eslatmalar."),
            R.color.teal,
            R.color.on_teal,
        ) { go(Role.TEACHER) }, wide())
        page.addView(Ui.gap(this, 16))
        page.addView(Ui.label(this, tr("Telefon oilaga ulanmaguncha tanlovni oʻzgartirsa boʻladi."), 13f, R.color.text_second).apply {
            gravity = Gravity.CENTER
        })
        if (Dev.on(this)) {
            // The developer's way in: the test family's accounts and the child part on this phone.
            page.addView(Ui.gap(this, 20))
            page.addView(Ui.button(this, tr("Sinov rejimi: sinov oilasi"), primary = false) { Dev.open(this) })
        }
    }

    private fun wide() = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)

    /** A big coloured card: who, and in one line what they get. */
    private fun choice(title: String, line: String, surface: Int, ink: Int, onPick: () -> Unit): LinearLayout {
        val card = Ui.card(this, surface, 20)
        card.setPadding(Ui.dp(this, 22), Ui.dp(this, 20), Ui.dp(this, 22), Ui.dp(this, 20))
        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        head.addView(Ui.label(this, title, 20f, ink, heading = true, weight = 600), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        head.addView(Ui.chevron(this, ink, 24))
        card.addView(head)
        card.addView(Ui.gap(this, 4))
        card.addView(Ui.label(this, line, 15f, ink))
        card.contentDescription = "$title. $line"
        Ui.tap(card, 20, onDark = surface == R.color.brand) { onPick() }
        return card
    }

    private fun go(role: String) {
        Role.set(this, role)
        startActivity(Intent(this, Role.screen(this)))
        finish()
    }
}

/** The choice of the start screen, kept on the phone. */
object Role {
    const val PARENT = "parent"
    const val CHILD = "child"
    const val TEACHER = "teacher"

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences("start", Context.MODE_PRIVATE)

    fun get(context: Context): String = prefs(context).getString("role", "") ?: ""

    fun set(context: Context, role: String) {
        prefs(context).edit().putString("role", role).apply()
    }

    /**
     * Where the app opens. A connected (or connecting) child's phone is always the child's, and
     * a signed-in adult always gets the parent part; otherwise the saved choice; null = ask.
     *
     * Only a developer's phone can be both at once (see Dev): it opens in the part it was left in.
     */
    fun screen(context: Context): Class<*>? {
        val child = uz.famillyapp.child.MainActivity::class.java
        val parent = uz.famillyapp.parent.MainActivity::class.java
        val teacher = uz.famillyapp.kinder.TeacherActivity::class.java
        val connected = uz.famillyapp.child.Store.status(context) != uz.famillyapp.child.Store.NONE
        val signedIn = uz.famillyapp.parent.Session.signedIn(context)
        return when {
            connected && signedIn && Dev.on(context) -> if (get(context) == PARENT) parent else child
            connected -> child
            // A teacher signs in like a parent; the part they chose opens (the sign-in comes first).
            get(context) == TEACHER -> teacher
            signedIn -> parent
            get(context) == CHILD -> child
            get(context) == PARENT -> parent
            else -> null
        }
    }

    /** From the sign-in, the pairing or the developer's screen: the other part, alone in the app's task. */
    fun switchTo(activity: Activity, role: String) {
        set(activity, role)
        val target = when (role) {
            CHILD -> uz.famillyapp.child.MainActivity::class.java
            TEACHER -> uz.famillyapp.kinder.TeacherActivity::class.java
            else -> uz.famillyapp.parent.MainActivity::class.java
        }
        activity.startActivity(Intent(activity, target).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        activity.finish()
    }
}
