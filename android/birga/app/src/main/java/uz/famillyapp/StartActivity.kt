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
 * (family, tasks, rules), a child's phone the helper that keeps the rules.
 *
 * Once a child's phone is connected to a family it always opens as the child's: only a parent
 * can let it go (by disconnecting it), so a child cannot leave the rules by choosing again.
 */
class StartActivity : BaseActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // The channels before any push can come; the token for whichever part this phone is.
        PushInbox.channels(this)
        uz.famillyapp.lib.Push.refresh(this)
        val known = Role.screen(this)
        if (known != null) {
            startActivity(Intent(this, known))
            finish()
            return
        }
        draw()
    }

    private fun draw() {
        val page = Ui.page(this)
        page.gravity = Gravity.CENTER_HORIZONTAL
        page.addView(Ui.gap(this, 24))
        page.addView(ImageView(this).apply {
            setImageResource(R.drawable.ic_logo)
            contentDescription = "Birga"
        }, LinearLayout.LayoutParams(Ui.dp(this, 96), Ui.dp(this, 96)))
        page.addView(Ui.gap(this, 14))
        page.addView(Ui.label(this, "Birga", 32f, R.color.brand, heading = true, weight = 700).apply { gravity = Gravity.CENTER })
        page.addView(Ui.gap(this, 6))
        page.addView(Ui.label(this, "Butun oila uchun: vazifalar, sovgʻalar va meʼyorida ekran vaqti", 16f, R.color.text_second).apply {
            gravity = Gravity.CENTER
        })
        page.addView(Ui.gap(this, 32))
        page.addView(Ui.label(this, "Bu telefon kimniki?", 20f, heading = true, weight = 600).apply { gravity = Gravity.CENTER })
        page.addView(Ui.gap(this, 16))
        page.addView(choice(
            "Ota-onaniki",
            "Vazifa bering, ekran vaqtini belgilang, farzandingiz qayerdaligini biling. Buvi va bobo ham shuni tanlaydi.",
            R.color.brand,
            R.color.on_brand,
        ) { go(Role.PARENT) }, wide())
        page.addView(Ui.gap(this, 12))
        page.addView(choice(
            "Bolaniki",
            "Ota-ona bergan QR yoki kod bilan oilaga ulanadi. Vazifa, ball va sovgʻalar shu yerda.",
            R.color.saffron,
            R.color.on_saffron,
        ) { go(Role.CHILD) }, wide())
        page.addView(Ui.gap(this, 16))
        page.addView(Ui.label(this, "Telefon oilaga ulanmaguncha tanlovni oʻzgartirsa boʻladi.", 13f, R.color.text_second).apply {
            gravity = Gravity.CENTER
        })
        if (Dev.on(this)) {
            // The developer's way in: the test family's accounts and the child part on this phone.
            page.addView(Ui.gap(this, 20))
            page.addView(Ui.button(this, "Sinov rejimi: sinov oilasi", primary = false) { Dev.open(this) })
        }
    }

    private fun wide() = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)

    /** A big coloured card: who, and in one line what they get. */
    private fun choice(title: String, line: String, surface: Int, ink: Int, onPick: () -> Unit): LinearLayout {
        val card = Ui.card(this, surface, 28)
        card.setPadding(Ui.dp(this, 22), Ui.dp(this, 20), Ui.dp(this, 22), Ui.dp(this, 20))
        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        head.addView(Ui.label(this, title, 20f, ink, heading = true, weight = 600), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        head.addView(Ui.label(this, "›", 28f, ink, weight = 600))
        card.addView(head)
        card.addView(Ui.gap(this, 4))
        card.addView(Ui.label(this, line, 15f, ink))
        card.contentDescription = "$title. $line"
        Ui.tap(card, 28, onDark = surface == R.color.brand) { onPick() }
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
        val connected = uz.famillyapp.child.Store.status(context) != uz.famillyapp.child.Store.NONE
        val signedIn = uz.famillyapp.parent.Session.signedIn(context)
        return when {
            connected && signedIn && Dev.on(context) -> if (get(context) == PARENT) parent else child
            connected -> child
            signedIn -> parent
            get(context) == CHILD -> child
            get(context) == PARENT -> parent
            else -> null
        }
    }

    /** From the sign-in, the pairing or the developer's screen: the other part, alone in the app's task. */
    fun switchTo(activity: Activity, role: String) {
        set(activity, role)
        val target = if (role == CHILD) uz.famillyapp.child.MainActivity::class.java else uz.famillyapp.parent.MainActivity::class.java
        activity.startActivity(Intent(activity, target).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        activity.finish()
    }
}
