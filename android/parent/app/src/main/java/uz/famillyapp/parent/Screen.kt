package uz.famillyapp.parent

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * What every screen shares: a scrolling column, a title with a back button, network work on a
 * background thread with the result back on the screen, and the server's refusals in words.
 */
abstract class Screen : Activity() {
    protected lateinit var page: LinearLayout
    private val pool: ExecutorService = Executors.newSingleThreadExecutor()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        page = Ui.page(this)
    }

    override fun onResume() {
        super.onResume()
        if (needsSignIn() && !Session.signedIn(this)) toSignIn()
    }

    override fun onDestroy() {
        pool.shutdown()
        super.onDestroy()
    }

    protected open fun needsSignIn(): Boolean = true

    /** The sign-in screen alone: no screen of the old sign-in stays behind it. */
    protected fun toSignIn() {
        startActivity(Intent(this, LoginActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        finish()
    }

    /** [job] on a background thread, then [done] on the screen if it is still open. */
    protected fun <T> work(job: () -> T, done: (T) -> Unit) {
        if (pool.isShutdown) return
        pool.execute {
            val result = job()
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                if (!Session.signedIn(this) && needsSignIn()) {
                    // The sign-in ended (refused by the server): back to the sign-in screen.
                    toSignIn()
                    return@runOnUiThread
                }
                done(result)
            }
        }
    }

    /** A change (anything but GET) is on its way to the server. */
    private var changing = false

    /**
     * One request, the answer back on the screen. While a change is on its way a second one is
     * dropped: a double tap on "Vazifa berish" must not give the task twice.
     */
    protected fun call(method: String, path: String, body: Any? = null, done: (Reply) -> Unit) {
        val change = method != "GET"
        if (change) {
            if (changing) return
            changing = true
        }
        work({ Api.call(this, method, path, body) }) { reply ->
            if (change) changing = false
            done(reply)
        }
    }

    /** true (and the reason shown) when the answer is a refusal. */
    protected fun failed(reply: Reply): Boolean {
        if (reply.ok) return false
        toast(Texts.problem(reply))
        return true
    }

    protected fun toast(text: String) {
        Toast.makeText(this, text, Toast.LENGTH_LONG).show()
    }

    // --- Building the page -------------------------------------------------------------------------

    /** Empties the page for a redraw; the reader stays where they were scrolled to. */
    protected fun clear() {
        val scroll = page.parent as? ScrollView
        val y = scroll?.scrollY ?: 0
        page.removeAllViews()
        if (y > 0) page.post { scroll?.scrollTo(0, y) }
    }

    /** What a screen shows until its first answer comes. */
    protected fun loading(heading: String, back: Boolean = true) {
        clear()
        title(heading, back)
        page.addView(text("Yuklanmoqda…", 15f, R.color.text_second))
    }

    /** The first answer did not come: the reason and a way to try again. */
    protected fun trouble(heading: String, reply: Reply, back: Boolean = true, retry: () -> Unit) {
        clear()
        title(heading, back)
        page.addView(text(Texts.problem(reply), 16f, R.color.text_second))
        gap(14)
        page.addView(Ui.button(this, "Qayta urinish") { retry() })
    }

    protected fun title(text: String, back: Boolean = true) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        if (back) {
            val button = Ui.label(this, "‹", 26f, R.color.text, heading = true).apply {
                gravity = Gravity.CENTER
                background = Ui.rounded(this@Screen, R.color.card, 22)
                contentDescription = "Orqaga"
                isClickable = true
                setOnClickListener { finish() }
            }
            row.addView(button, LinearLayout.LayoutParams(Ui.dp(this, 44), Ui.dp(this, 44)))
            row.addView(View(this), LinearLayout.LayoutParams(Ui.dp(this, 12), 1))
        }
        row.addView(Ui.label(this, text, 22f, heading = true), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        page.addView(row)
        gap(16)
    }

    protected fun gap(dp: Int) = page.addView(Ui.gap(this, dp))

    protected fun text(value: CharSequence, size: Float = 15f, color: Int = R.color.text, weight: Int = 0): TextView =
        Ui.label(this, value, size, color, weight)

    protected fun section(value: String) {
        page.addView(Ui.label(this, value, 17f, heading = true).apply { setPadding(0, Ui.dp(this@Screen, 8), 0, Ui.dp(this@Screen, 8)) })
    }

    protected fun field(hint: String, value: String = "", number: Boolean = false, phone: Boolean = false): EditText =
        EditText(this).apply {
            setText(value)
            this.hint = hint
            textSize = 17f
            setTextColor(getColor(R.color.text))
            setHintTextColor(getColor(R.color.text_second))
            inputType = when {
                number -> InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_SIGNED
                phone -> InputType.TYPE_CLASS_PHONE
                else -> InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            }
            background = Ui.rounded(this@Screen, R.color.card, 14)
            setPadding(Ui.dp(this@Screen, 14), Ui.dp(this@Screen, 12), Ui.dp(this@Screen, 14), Ui.dp(this@Screen, 12))
            minHeight = Ui.dp(this@Screen, 52)
            // A field that starts with a value ("10" points): typing replaces it. Without this the
            // new digits join the old ones, and 20 typed after 10 becomes 1020.
            if (value.isNotEmpty()) setSelectAllOnFocus(true)
        }

    /** A row of choices; the chosen one is filled. Returns the views so the caller can redraw them. */
    protected fun choices(options: List<Pair<String, String>>, chosen: String, onPick: (String) -> Unit): LinearLayout {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        for ((index, option) in options.withIndex()) {
            val picked = option.first == chosen
            val button = Ui.label(this, option.second, 14f, if (picked) R.color.on_brand else R.color.text, weight = 600).apply {
                gravity = Gravity.CENTER
                minHeight = Ui.dp(this@Screen, 44)
                setPadding(Ui.dp(this@Screen, 6), 0, Ui.dp(this@Screen, 6), 0)
                background = Ui.rounded(this@Screen, if (picked) R.color.brand else R.color.card, 12)
                isClickable = true
                setOnClickListener { onPick(option.first) }
            }
            val params = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            if (index > 0) params.leftMargin = Ui.dp(this, 6)
            row.addView(button, params)
        }
        return row
    }

    protected fun confirm(question: String, yes: String, onYes: () -> Unit) {
        AlertDialog.Builder(this)
            .setMessage(question)
            .setPositiveButton(yes) { _, _ -> onYes() }
            .setNegativeButton("Bekor qilish", null)
            .show()
    }

    protected fun ask(question: String, hint: String, yes: String, number: Boolean = false, onText: (String) -> Unit) {
        val input = field(hint, number = number)
        val box = LinearLayout(this).apply {
            setPadding(Ui.dp(this@Screen, 20), Ui.dp(this@Screen, 8), Ui.dp(this@Screen, 20), 0)
            addView(input, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        }
        val dialog = AlertDialog.Builder(this)
            .setMessage(question)
            .setView(box)
            .setPositiveButton(yes) { _, _ -> onText(input.text.toString().trim()) }
            .setNegativeButton("Bekor qilish", null)
            .create()
        // The question is only its field: the keyboard comes up with it.
        dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE)
        input.requestFocus()
        dialog.show()
    }

    /** A circle with the first letter of a name: the drawn avatar of the design, until pictures exist. */
    protected fun avatar(name: String, color: Int, sizeDp: Int = 44): TextView =
        Ui.label(this, name.take(1).uppercase(), (sizeDp * 0.4f), R.color.text, heading = true).apply {
            gravity = Gravity.CENTER
            background = android.graphics.drawable.GradientDrawable().apply {
                shape = android.graphics.drawable.GradientDrawable.OVAL
                setColor(getColor(color))
            }
            layoutParams = LinearLayout.LayoutParams(Ui.dp(this@Screen, sizeDp), Ui.dp(this@Screen, sizeDp))
        }

    protected fun row(vararg views: View): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        for (view in views) addView(view)
    }

    protected fun open(screen: Class<*>, vararg extras: Pair<String, String>) {
        val intent = Intent(this, screen)
        for ((key, value) in extras) intent.putExtra(key, value)
        startActivity(intent)
    }
}
