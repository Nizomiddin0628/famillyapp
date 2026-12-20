package uz.famillyapp.parent

import uz.famillyapp.tr

import uz.famillyapp.BaseActivity
import uz.famillyapp.R
import uz.famillyapp.Ui

import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import android.text.InputFilter
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/** What a field holds: it decides the keyboard, what may be typed and what Android may fill in. */
enum class Kind { TEXT, NAME, NUMBER, SIGNED, PHONE, CODE, INVITE }

/** The four places of the bottom menu. */
enum class Tab { HOME, TASKS, FAMILY, PROFILE }

/**
 * What every screen shares: a scrolling column, a title with a back button, network work on a
 * background thread with the result back on the screen, and the server's refusals in words.
 */
abstract class Screen : BaseActivity() {
    protected lateinit var page: LinearLayout
    private val pool: ExecutorService = Executors.newSingleThreadExecutor()

    companion object {
        /** A message for the next screen: set just before this one closes or opens another. */
        private var carried: String? = null
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        page = Ui.page(this)
    }

    override fun onResume() {
        super.onResume()
        if (needsSignIn() && !Session.signedIn(this)) {
            toSignIn()
            return
        }
        carried?.let {
            carried = null
            notice(it)
        }
    }

    override fun onDestroy() {
        banner?.removeCallbacks(hideBanner)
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
                    carried = tr("Bu telefondagi kirish tugagan. Qaytadan kiring.")
                    toSignIn()
                    return@runOnUiThread
                }
                done(result)
            }
        }
    }

    /** The changes (anything but GET) on their way to the server: the method, the address and the body of each. */
    private val changing = HashSet<String>()

    /**
     * One request, the answer back on the screen. While a change is on its way the same change is
     * dropped: a double tap on "Vazifa berish" must not give the task twice. Another change is
     * sent after it (until 0.12.1 it was dropped too, without a word: a teacher marking two
     * children one after the other lost the second mark).
     */
    protected fun call(method: String, path: String, body: Any? = null, done: (Reply) -> Unit) {
        val change = method != "GET"
        val key = "$method $path $body"
        if (change && !changing.add(key)) return
        work({ Api.call(this, method, path, body) }) { reply ->
            if (change) changing.remove(key)
            done(reply)
        }
    }

    /** true (and the reason shown) when the answer is a refusal. */
    protected fun failed(reply: Reply): Boolean {
        if (reply.ok) return false
        val detail = Texts.detail(reply)
        notice(Texts.problem(reply) + if (detail.isNotEmpty()) "\n$detail" else "", error = true)
        return true
    }

    // --- Messages --------------------------------------------------------------------------------

    private var banner: TextView? = null
    private val hideBanner = Runnable { banner?.visibility = View.GONE }

    /**
     * A short message at the bottom of the screen, in the app's own look. Not a system toast:
     * those are cut to two lines from Android 12 and some phones hide them.
     */
    protected fun notice(text: String, error: Boolean = false) {
        val root = findViewById<View>(android.R.id.content) as? FrameLayout ?: return
        val view = banner ?: Ui.label(this, "", 15f, weight = 500).also { made ->
            made.setPadding(Ui.dp(this, 16), Ui.dp(this, 12), Ui.dp(this, 16), Ui.dp(this, 12))
            made.elevation = Ui.dp(this, 6).toFloat()
            made.accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
            made.setOnClickListener { made.visibility = View.GONE }
            root.addView(made, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM))
            banner = made
        }
        // Above the navigation bar and the keyboard (the page already keeps clear of them), and
        // above the bottom menu where there is one.
        val scroll = page.parent as? ScrollView
        val side = Ui.dp(this, 16)
        val params = view.layoutParams as FrameLayout.LayoutParams
        val lift = if (menuShown) Ui.dp(this, Ui.MENU_HEIGHT) else 0
        params.setMargins(side + (scroll?.paddingLeft ?: 0), 0, side + (scroll?.paddingRight ?: 0), side + lift + (scroll?.paddingBottom ?: 0))
        view.layoutParams = params
        view.text = text
        view.setTextColor(getColor(if (error) R.color.on_danger else R.color.bg))
        view.background = Ui.rounded(this, if (error) R.color.danger else R.color.text, 16)
        view.visibility = View.VISIBLE
        view.bringToFront()
        view.removeCallbacks(hideBanner)
        view.postDelayed(hideBanner, 4_000L + text.length * 40L)
    }

    /** The old name: every short message is now [notice]. */
    protected fun toast(text: String) = notice(text)

    /** Closes this screen; [message] is shown on the one below it. */
    protected fun finishWith(message: String) {
        carried = message
        finish()
    }

    /** Opens [screen]; [message] is shown on it. */
    protected fun openWith(message: String, screen: Class<*>, vararg extras: Pair<String, String>) {
        carried = message
        open(screen, *extras)
    }

    // --- The bottom menu ---------------------------------------------------------------------------

    /**
     * The bottom menu: Asosiy, Vazifalar, Oila, Profil (drawn by Ui.menu, the same bar as in the
     * child's part). The home screen stays underneath the other three, so Back from them returns
     * home and the stack never grows. [extras] go to the screen that is opened (the family, the adult's
     * role); asked at the tap, because on the home screen the family can be switched.
     */
    protected fun tabs(current: Tab, extras: () -> List<Pair<String, String>>) {
        val places = listOf(
            Triple(Tab.HOME, tr("Asosiy"), R.drawable.ic_home),
            Triple(Tab.TASKS, tr("Vazifalar"), R.drawable.ic_tasks),
            Triple(Tab.FAMILY, tr("Oila"), R.drawable.ic_family),
            Triple(Tab.PROFILE, tr("Profil"), R.drawable.ic_person),
        )
        Ui.menu(this, page, places.map { (tab, name, icon) -> Ui.Place(name, icon, tab == current) { go(current, tab, extras) } })
        menuShown = true
    }

    private var menuShown = false

    private fun go(current: Tab, target: Tab, extras: () -> List<Pair<String, String>>) {
        if (target == current) {
            (page.parent as? ScrollView)?.smoothScrollTo(0, 0)
            return
        }
        if (target == Tab.HOME) {
            finish()
            return
        }
        val given = extras()
        // The profile is the adult's own: it needs no family. The other two show the family's.
        if (target != Tab.PROFILE && given.none { it.first == "family" && it.second.isNotEmpty() }) {
            notice(tr("Avval oila yarating yoki taklif kodi bilan qoʻshiling."))
            return
        }
        val screen = when (target) {
            Tab.TASKS -> TasksActivity::class.java
            Tab.FAMILY -> FamilyActivity::class.java
            else -> ProfileActivity::class.java
        }
        open(screen, *given.toTypedArray(), "tab" to "1")
        if (current != Tab.HOME) finish()
    }

    /** The extras a tab screen was opened with, to hand on to the next tab. */
    protected fun passOn(vararg keys: String): List<Pair<String, String>> =
        keys.map { it to intent.getStringExtra(it).orEmpty() }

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
        page.addView(text(tr("Yuklanmoqda…"), 15f, R.color.text_second))
    }

    /** The first answer did not come: the reason and a way to try again. */
    protected fun trouble(heading: String, reply: Reply, back: Boolean = true, retry: () -> Unit) {
        clear()
        title(heading, back)
        page.addView(text(Texts.problem(reply), 16f, R.color.text_second))
        val detail = Texts.detail(reply)
        if (detail.isNotEmpty()) page.addView(text(detail, 12f, R.color.text_second).apply { setPadding(0, Ui.dp(this@Screen, 6), 0, 0) })
        gap(14)
        page.addView(Ui.button(this, tr("Qayta urinish")) { retry() })
    }

    /** The title row: the back button, the title, and [end] at the right (the profile button of a home screen). */
    protected fun title(text: String, back: Boolean = true, end: View? = null) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        if (back) {
            val button = ImageView(this).apply {
                setImageResource(R.drawable.ic_back)
                scaleType = ImageView.ScaleType.CENTER
                background = Ui.rounded(this@Screen, R.color.card, 16)
                contentDescription = tr("Orqaga")
            }
            Ui.tap(button, 16) { finish() }
            row.addView(button, LinearLayout.LayoutParams(Ui.dp(this, 44), Ui.dp(this, 44)))
            row.addView(View(this), LinearLayout.LayoutParams(Ui.dp(this, 12), 1))
        }
        row.addView(Ui.label(this, text, 22f, heading = true), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        if (end != null) row.addView(end)
        page.addView(row)
        gap(16)
    }

    protected fun gap(dp: Int) = page.addView(Ui.gap(this, dp))

    protected fun text(value: CharSequence, size: Float = 15f, color: Int = R.color.text, weight: Int = 0): TextView =
        Ui.label(this, value, size, color, weight)

    protected fun section(value: String) {
        page.addView(Ui.label(this, value, 17f, heading = true).apply { setPadding(0, Ui.dp(this@Screen, 8), 0, Ui.dp(this@Screen, 8)) })
    }

    // --- Settings: groups of lines (Profil and the screens behind it) -----------------------------

    /** The small heading over a group of settings lines. */
    protected fun groupTitle(value: String) {
        page.addView(text(value.uppercase(), 13f, R.color.text_second, 700).apply {
            letterSpacing = 0.04f
            setPadding(Ui.dp(this@Screen, 4), Ui.dp(this@Screen, 10), 0, Ui.dp(this@Screen, 8))
        })
    }

    /** A card for settings lines: add [line]s to it, the last one with last = true. */
    protected fun group(): LinearLayout = Ui.card(this).apply {
        setPadding(Ui.dp(this@Screen, 16), Ui.dp(this@Screen, 4), Ui.dp(this@Screen, 16), Ui.dp(this@Screen, 4))
    }

    /** An icon in a tinted, rounded square: the start of a settings line. */
    protected fun iconBox(icon: Int, tint: Int, sizeDp: Int = 40): ImageView = ImageView(this).apply {
        setImageResource(icon)
        imageTintList = android.content.res.ColorStateList.valueOf(getColor(R.color.text))
        val inset = Ui.dp(this@Screen, (sizeDp - 22) / 2)
        setPadding(inset, inset, inset, inset)
        background = Ui.rounded(this@Screen, tint, 12)
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        layoutParams = LinearLayout.LayoutParams(Ui.dp(this@Screen, sizeDp), Ui.dp(this@Screen, sizeDp))
    }

    /**
     * One settings line: an icon, a name with an optional [hint] under it, an optional [value]
     * and what stands at the end: [end] (a switch, a mark), else a chevron when the line can be
     * tapped and [chevron] is not switched off. A hairline separates it from the next line unless
     * it is the [last] of its group.
     */
    protected fun line(
        icon: Int,
        tint: Int,
        name: String,
        hint: String = "",
        value: String = "",
        last: Boolean = false,
        end: View? = null,
        chevron: Boolean = true,
        onTap: (() -> Unit)? = null,
    ): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            isBaselineAligned = false
            minimumHeight = Ui.dp(this@Screen, 60)
            setPadding(0, Ui.dp(this@Screen, 8), 0, Ui.dp(this@Screen, 8))
            contentDescription = listOf(name, hint, value).filter { it.isNotEmpty() }.joinToString(". ")
        }
        row.addView(iconBox(icon, tint))
        val words = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        words.addView(text(name, 16f, weight = 600))
        if (hint.isNotEmpty()) words.addView(text(hint, 13f, R.color.text_second))
        row.addView(words, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { leftMargin = Ui.dp(this@Screen, 12) })
        if (value.isNotEmpty()) {
            row.addView(text(value, 14f, R.color.text_second).apply { maxLines = 1 }, wrap().apply { leftMargin = Ui.dp(this@Screen, 8) })
        }
        val tail = end ?: if (onTap != null && chevron) {
            ImageView(this).apply {
                setImageResource(R.drawable.ic_chevron)
                imageTintList = android.content.res.ColorStateList.valueOf(getColor(R.color.text_second))
                layoutParams = LinearLayout.LayoutParams(Ui.dp(this@Screen, 20), Ui.dp(this@Screen, 20))
            }
        } else {
            null
        }
        if (tail != null) {
            val params = (tail.layoutParams as? LinearLayout.LayoutParams) ?: wrap()
            params.leftMargin = Ui.dp(this, 8)
            row.addView(tail, params)
        }
        if (onTap != null) Ui.tap(row, 12) { onTap() }
        val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        holder.addView(row)
        if (!last) {
            holder.addView(View(this).apply { setBackgroundColor(getColor(R.color.line)) }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 1)))
        }
        return holder
    }

    private fun wrap() = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)

    /**
     * A switch in the app's colours for the end of a settings line. The line itself is tapped,
     * not the switch, so the whole line is the target. [locked] = shown on, cannot be changed.
     */
    protected fun switch(on: Boolean, locked: Boolean = false): android.widget.Switch = android.widget.Switch(this).apply {
        isChecked = on
        isClickable = false
        isFocusable = false
        val states = arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf())
        // The thumb is always darker than its track: on = brand on its tint, off = grey on a hairline grey.
        trackTintList = android.content.res.ColorStateList(states, intArrayOf(getColor(R.color.brand_tint), getColor(R.color.line)))
        thumbTintList = android.content.res.ColorStateList(states, intArrayOf(getColor(R.color.brand), getColor(R.color.text_second)))
        if (locked) alpha = 0.55f
    }

    /** "+998901234567" as "+998 90 123 45 67"; any other number as it is. */
    protected fun phone(value: String): String =
        if (value.length == 13 && value.startsWith("+998")) {
            "+998 ${value.substring(4, 6)} ${value.substring(6, 9)} ${value.substring(9, 11)} ${value.substring(11, 13)}"
        } else {
            value
        }

    /** Opens a page of the server in the phone's browser (the privacy policy, the terms). */
    protected fun browse(address: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(address)))
        } catch (e: Exception) {
            notice(tr("Brauzer topilmadi. Manzil: {0}", address), error = true)
        }
    }

    /**
     * A text field in the app's font. [fill] is its colour: a shade other than the surface it
     * stands on, or it cannot be seen (a white field on a white card).
     */
    protected fun field(hint: String, value: String = "", kind: Kind = Kind.TEXT, fill: Int = R.color.bg, max: Int = 0): EditText =
        EditText(this).apply {
            setText(value)
            this.hint = hint
            textSize = 17f
            typeface = Ui.typeface(this@Screen, false, 500)
            setTextColor(getColor(R.color.text))
            setHintTextColor(getColor(R.color.text_second))
            inputType = when (kind) {
                Kind.TEXT -> InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
                Kind.NAME -> InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PERSON_NAME or InputType.TYPE_TEXT_FLAG_CAP_WORDS
                Kind.NUMBER, Kind.CODE -> InputType.TYPE_CLASS_NUMBER
                Kind.SIGNED -> InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_SIGNED
                Kind.PHONE -> InputType.TYPE_CLASS_PHONE
                // Codes like K7MX2QPA: capitals, and no keyboard guesses turning them into words.
                Kind.INVITE -> InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS or
                    InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
            }
            filters = when (kind) {
                Kind.CODE -> arrayOf(InputFilter.LengthFilter(6))
                Kind.NUMBER, Kind.SIGNED -> arrayOf(InputFilter.LengthFilter(6))
                Kind.INVITE -> arrayOf(InputFilter.LengthFilter(8), InputFilter.AllCaps())
                // [max]: the most the server takes for this field, so the field stops there and
                // the server never refuses a name or a note for being too long.
                else -> arrayOf(InputFilter.LengthFilter(if (max > 0) max else 120))
            }
            when (kind) {
                Kind.PHONE -> setAutofillHints(View.AUTOFILL_HINT_PHONE)
                Kind.CODE -> setAutofillHints("smsOTPCode")
                Kind.NAME -> setAutofillHints(View.AUTOFILL_HINT_NAME)
                // A task name or a number is nothing Android should offer to fill in.
                else -> importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
            }
            background = Ui.fieldBackground(this@Screen, fill)
            setPadding(Ui.dp(this@Screen, 14), Ui.dp(this@Screen, 12), Ui.dp(this@Screen, 14), Ui.dp(this@Screen, 12))
            minHeight = Ui.dp(this@Screen, 52)
            // A field that starts with a value ("10" points): typing replaces it. Without this the
            // new digits join the old ones, and 20 typed after 10 becomes 1020.
            if (value.isNotEmpty()) setSelectAllOnFocus(true)
        }

    /** A field for a few lines of text (a message to the team). */
    protected fun longField(hint: String, value: String = ""): EditText = field(hint, value).apply {
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or InputType.TYPE_TEXT_FLAG_MULTI_LINE
        filters = arrayOf(InputFilter.LengthFilter(2000))
        minLines = 4
        gravity = Gravity.TOP or Gravity.START
    }

    /**
     * A row of choices; the chosen one is filled with the brand colour, the others are light
     * brand buttons, so they read as buttons on a white card and on the page alike. Each choice
     * is one line; the ones that do not fit go to a second row (see Flow).
     */
    protected fun choices(options: List<Pair<String, String>>, chosen: String, onPick: (String) -> Unit): View {
        val row = uz.famillyapp.Flow(this, 6)
        for (option in options) {
            val picked = option.first == chosen
            val button = Ui.label(this, option.second, 14f, if (picked) R.color.on_brand else R.color.brand_text, weight = 600).apply {
                gravity = Gravity.CENTER
                maxLines = 1
                minHeight = Ui.dp(this@Screen, 44)
                minWidth = Ui.dp(this@Screen, 56)
                setPadding(Ui.dp(this@Screen, 14), 0, Ui.dp(this@Screen, 14), 0)
                background = Ui.rounded(this@Screen, if (picked) R.color.brand else R.color.brand_tint, 12)
            }
            Ui.tap(button, 12, onDark = picked) { onPick(option.first) }
            row.addView(button)
        }
        return row
    }

    protected fun confirm(question: String, yes: String, onYes: () -> Unit) {
        AlertDialog.Builder(this)
            .setMessage(question)
            .setPositiveButton(yes) { _, _ -> onYes() }
            .setNegativeButton(tr("Bekor qilish"), null)
            .show()
    }

    /** A question with one field. [value] is already in the field (the current name, say), selected. */
    protected fun ask(question: String, hint: String, yes: String, kind: Kind = Kind.TEXT, value: String = "", max: Int = 0, onText: (String) -> Unit) {
        val input = field(hint, value, kind, max = max)
        val box = LinearLayout(this).apply {
            setPadding(Ui.dp(this@Screen, 20), Ui.dp(this@Screen, 8), Ui.dp(this@Screen, 20), 0)
            addView(input, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        }
        val dialog = AlertDialog.Builder(this)
            .setMessage(question)
            .setView(box)
            .setPositiveButton(yes) { _, _ -> onText(input.text.toString().trim()) }
            .setNegativeButton(tr("Bekor qilish"), null)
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
