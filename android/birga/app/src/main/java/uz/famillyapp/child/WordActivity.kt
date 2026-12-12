package uz.famillyapp.child

import uz.famillyapp.Lang
import uz.famillyapp.tr

import uz.famillyapp.BaseActivity
import uz.famillyapp.R
import uz.famillyapp.Ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import kotlin.random.Random

/**
 * Today's word practice. A new word is shown first (and said by the phone's voice), then asked;
 * a word the child has seen before is asked the way its box says (Words.way): pick its meaning,
 * hear it, pick it, write it or say it. A word answered wrong comes back at the end of the
 * session; only its first answer today counts. Every answer is kept on the phone and sent
 * (WordBook.answer), so practice works without the internet.
 */
class WordActivity : BaseActivity() {

    companion object {
        private const val ASK_MIC = 61
        private const val NEXT_AFTER_MS = 900L
    }

    private class Step(val word: WordItem, val intro: Boolean, val again: Boolean)

    private val handler = Handler(Looper.getMainLooper())
    private val random = Random(System.nanoTime())
    private lateinit var voice: Voice
    private lateinit var language: String

    private var pool: List<WordItem> = emptyList()
    private val steps = ArrayList<Step>()
    private var index = 0
    private var total = 0
    private var right = 0
    private var points = 0
    private val answered = HashSet<String>()
    private var waiting = false
    /** The child said no to the microphone: saying aloud becomes writing for this session. */
    private var noMic = false
    private var afterMic: (() -> Unit)? = null

    private lateinit var head: TextView
    private lateinit var bar: ProgressBar
    private lateinit var stage: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        language = Lang.chosen(this)
        voice = Voice(this) {}
        val page = Ui.page(this)
        page.addView(Ui.label(this, tr("Soʻz yodlash"), 22f, heading = true))
        head = Ui.label(this, "", 14f, R.color.text_second)
        page.addView(head)
        bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            progressDrawable.setTint(this@WordActivity.getColor(R.color.brand))
        }
        page.addView(bar, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 8)).apply {
            topMargin = Ui.dp(this@WordActivity, 10)
            bottomMargin = Ui.dp(this@WordActivity, 20)
        })
        stage = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        page.addView(stage)
        start()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        voice.close()
        super.onDestroy()
    }

    override fun onPause() {
        voice.stopListening()
        super.onPause()
    }

    private fun start() {
        val state = WordBook.state(this)
        val words = state.words
        pool = (words + state.extra).distinctBy { it.id }
        steps.clear()
        for (word in words) {
            if (word.isNew) steps.add(Step(word, intro = true, again = false))
            steps.add(Step(word, intro = false, again = false))
        }
        total = words.size
        index = 0
        right = 0
        points = 0
        answered.clear()
        bar.max = steps.size.coerceAtLeast(1)
        if (words.isEmpty()) {
            stage.removeAllViews()
            head.text = ""
            bar.visibility = View.GONE
            val card = Ui.card(this, radiusDp = 20)
            card.addView(Ui.label(this, tr("Bugungi soʻzlar tugadi"), 18f, weight = 600))
            card.addView(Ui.label(this, tr("Barakalla! Ertaga yangi soʻzlar va takrorlash boʻladi."), 14f, R.color.text_second))
            stage.addView(card)
            stage.addView(Ui.gap(this, 16))
            stage.addView(Ui.button(this, tr("Orqaga"), primary = false) { finish() })
            return
        }
        showNext()
    }

    private fun showNext() {
        waiting = false
        handler.removeCallbacksAndMessages(null)
        voice.stopListening()
        hideKeyboard()
        if (index >= steps.size) {
            finishSession()
            return
        }
        val step = steps[index]
        bar.max = steps.size
        bar.progress = index
        head.text = tr("{0} / {1}", (index + 1).coerceAtMost(steps.size), steps.size)
        stage.removeAllViews()
        if (step.intro) {
            showIntro(step.word)
            return
        }
        val way = if (step.word.isNew || step.again) {
            Way.CHOOSE
        } else {
            Words.way(step.word.box, voice.canSay(step.word.lang), voice.canHear() && !noMic)
        }
        when (way) {
            Way.CHOOSE -> showChoose(step)
            Way.LISTEN -> showListen(step)
            Way.PICK -> showPick(step)
            Way.WRITE -> showWrite(step)
            Way.SAY -> withMic({ showSay(step) }, { showWrite(step) })
        }
    }

    private fun meaning(word: WordItem) = word.meaningIn(language)

    private fun centered(view: TextView): TextView = view.apply { gravity = Gravity.CENTER_HORIZONTAL }

    private fun speakButton(word: WordItem): View? {
        if (!voice.canSay(word.lang)) return null
        return Ui.button(this, tr("Eshitish"), primary = false) { voice.say(word.text, word.lang) }
    }

    // --- A new word --------------------------------------------------------------------

    private fun showIntro(word: WordItem) {
        stage.addView(centered(Ui.label(this, tr("Yangi soʻz"), 14f, R.color.brand, weight = 600)))
        stage.addView(Ui.gap(this, 10))
        val card = Ui.card(this, R.color.brand_tint, radiusDp = 20)
        card.gravity = Gravity.CENTER_HORIZONTAL
        card.addView(centered(Ui.label(this, word.text, 36f, heading = true)))
        card.addView(Ui.gap(this, 6))
        card.addView(centered(Ui.label(this, meaning(word), 20f, R.color.text_second, weight = 500)))
        stage.addView(card)
        stage.addView(Ui.gap(this, 16))
        speakButton(word)?.let {
            stage.addView(it)
            stage.addView(Ui.gap(this, 10))
            handler.postDelayed({ if (!isFinishing) voice.say(word.text, word.lang) }, 300)
        }
        stage.addView(centered(Ui.label(this, tr("Soʻzni ovoz chiqarib bir-ikki marta aytib koʻr."), 14f, R.color.text_second)))
        stage.addView(Ui.gap(this, 16))
        stage.addView(Ui.button(this, tr("Tushundim")) {
            index++
            showNext()
        })
    }

    // --- Questions with four choices ----------------------------------------------------

    private fun sameLanguage(word: WordItem) = pool.filter { it.lang == word.lang && it.id != word.id }

    /** The word is shown: pick its meaning. */
    private fun showChoose(step: Step) {
        val word = step.word
        stage.addView(centered(Ui.label(this, tr("Bu soʻz nimani anglatadi?"), 16f, R.color.text_second)))
        stage.addView(Ui.gap(this, 14))
        stage.addView(centered(Ui.label(this, word.text, 36f, heading = true)))
        if (voice.canSay(word.lang)) handler.postDelayed({ if (!isFinishing) voice.say(word.text, word.lang) }, 250)
        stage.addView(Ui.gap(this, 20))
        options(step, Way.CHOOSE) { meaning(it) }
    }

    /** The word is only said: pick it. */
    private fun showListen(step: Step) {
        val word = step.word
        stage.addView(centered(Ui.label(this, tr("Eshit va qaysi soʻz ekanini top"), 16f, R.color.text_second)))
        stage.addView(Ui.gap(this, 14))
        stage.addView(Ui.button(this, tr("Yana eshitish")) { voice.say(word.text, word.lang) })
        handler.postDelayed({ if (!isFinishing) voice.say(word.text, word.lang) }, 250)
        stage.addView(Ui.gap(this, 20))
        options(step, Way.LISTEN) { it.text }
    }

    /** The meaning is shown: pick the word. */
    private fun showPick(step: Step) {
        stage.addView(centered(Ui.label(this, tr("Bu soʻz qanday boʻladi?"), 16f, R.color.text_second)))
        stage.addView(Ui.gap(this, 14))
        stage.addView(centered(Ui.label(this, meaning(step.word), 30f, heading = true)))
        stage.addView(Ui.gap(this, 20))
        options(step, Way.PICK) { it.text }
    }

    private fun options(step: Step, way: Way, text: (WordItem) -> String) {
        val (choices, answer) = Words.choices(step.word, sameLanguage(step.word), text, random)
        val tiles = ArrayList<TextView>()
        for ((i, choice) in choices.withIndex()) {
            val tile = Ui.label(this, text(choice), 18f, weight = 600).apply {
                gravity = Gravity.CENTER
                minHeight = Ui.dp(this@WordActivity, 56)
                setPadding(Ui.dp(this@WordActivity, 16), Ui.dp(this@WordActivity, 10), Ui.dp(this@WordActivity, 16), Ui.dp(this@WordActivity, 10))
                background = Ui.rounded(this@WordActivity, R.color.card, 14)
            }
            Ui.tap(tile, 14) {
                if (waiting) return@tap
                waiting = true
                tiles[answer].background = edged(0xFF1F9D55.toInt())
                if (i != answer) tile.background = edged(getColor(R.color.danger))
                answer(step, way, i == answer, if (i == answer) "" else wrongLine(step.word))
            }
            tiles.add(tile)
            stage.addView(tile)
            stage.addView(Ui.gap(this, 10))
        }
    }

    private fun edged(color: Int) = Ui.rounded(this, R.color.card, 14).apply { setStroke(Ui.dp(this@WordActivity, 3), color) }

    private fun wrongLine(word: WordItem) = tr("Toʻgʻri javob: {0} ({1})", word.text, meaning(word))

    // --- Writing -------------------------------------------------------------------------

    private fun showWrite(step: Step) {
        val word = step.word
        stage.addView(centered(Ui.label(this, tr("Soʻzni yoz"), 16f, R.color.text_second)))
        stage.addView(Ui.gap(this, 14))
        stage.addView(centered(Ui.label(this, meaning(word), 30f, heading = true)))
        stage.addView(Ui.gap(this, 20))
        val field = EditText(this).apply {
            textSize = 20f
            typeface = Ui.typeface(this@WordActivity, false, 500)
            setTextColor(getColor(R.color.text))
            setHintTextColor(getColor(R.color.text_second))
            hint = tr("Shu yerga yoz")
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
            imeOptions = EditorInfo.IME_ACTION_DONE
            isSingleLine = true
            importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
            background = Ui.fieldBackground(this@WordActivity, R.color.card)
            setPadding(Ui.dp(this@WordActivity, 16), Ui.dp(this@WordActivity, 12), Ui.dp(this@WordActivity, 16), Ui.dp(this@WordActivity, 12))
            minHeight = Ui.dp(this@WordActivity, 56)
        }
        stage.addView(field)
        stage.addView(Ui.gap(this, 14))
        val check = {
            if (!waiting && field.text.isNotBlank()) {
                waiting = true
                field.isEnabled = false
                val typed = field.text.toString()
                val ok = Words.writtenRight(typed, word)
                val line = when {
                    !ok -> wrongLine(word)
                    Words.misspelled(typed, word) -> tr("Deyarli! Toʻgʻri yozilishi: {0}", word.text)
                    else -> ""
                }
                answer(step, Way.WRITE, ok, line)
            }
        }
        field.setOnEditorActionListener { _, action, event ->
            if (action == EditorInfo.IME_ACTION_DONE || event?.keyCode == KeyEvent.KEYCODE_ENTER) {
                check()
                true
            } else {
                false
            }
        }
        stage.addView(Ui.button(this, tr("Tekshirish")) { check() })
        stage.addView(Ui.gap(this, 10))
        stage.addView(Ui.button(this, tr("Bilmayman"), primary = false) {
            if (!waiting) {
                waiting = true
                field.isEnabled = false
                answer(step, Way.WRITE, false, wrongLine(word))
            }
        })
        field.requestFocus()
        handler.postDelayed({
            if (!isFinishing) (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager).showSoftInput(field, 0)
        }, 200)
    }

    // --- Saying aloud --------------------------------------------------------------------

    private fun withMic(then: () -> Unit, otherwise: () -> Unit) {
        if (noMic || !voice.canHear()) return otherwise()
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) return then()
        afterMic = then
        requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), ASK_MIC)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != ASK_MIC) return
        val then = afterMic
        afterMic = null
        if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED && then != null) {
            then()
        } else {
            // No microphone: the word is written instead, for the rest of the session.
            noMic = true
            if (index < steps.size) showWrite(steps[index].also { stage.removeAllViews() })
        }
    }

    private fun showSay(step: Step) {
        val word = step.word
        stage.addView(centered(Ui.label(this, tr("Soʻzni ovoz chiqarib ayt"), 16f, R.color.text_second)))
        stage.addView(Ui.gap(this, 14))
        stage.addView(centered(Ui.label(this, meaning(word), 30f, heading = true)))
        stage.addView(Ui.gap(this, 20))
        val status = centered(Ui.label(this, "", 15f, R.color.text_second))
        var tries = 0
        val mic = Ui.button(this, tr("Gapirish")) {
            if (waiting) return@button
            voice.listen(word.lang,
                onStart = { status.text = tr("Eshityapman…") },
                onHeard = { heard ->
                    if (!waiting) tries++
                    when {
                        waiting -> {}
                        Words.saidRight(heard, word) -> {
                            waiting = true
                            answer(step, Way.SAY, true, "")
                        }
                        tries >= 2 -> {
                            waiting = true
                            answer(step, Way.SAY, false, wrongLine(word))
                        }
                        else -> status.text = tr("“{0}” deb eshitdim. Yana bir bor urinib koʻr.", heard.first())
                    }
                },
                onMissed = { if (!waiting) status.text = tr("Eshita olmadim. Yana bir bor bos va aniq ayt.") },
            )
        }
        stage.addView(mic)
        stage.addView(Ui.gap(this, 10))
        stage.addView(status)
        stage.addView(Ui.gap(this, 10))
        stage.addView(Ui.button(this, tr("Yozib javob beraman"), primary = false) {
            if (waiting) return@button
            voice.stopListening()
            stage.removeAllViews()
            showWrite(step)
        })
        stage.addView(Ui.gap(this, 10))
        stage.addView(Ui.button(this, tr("Bilmayman"), primary = false) {
            if (waiting) return@button
            waiting = true
            voice.stopListening()
            answer(step, Way.SAY, false, wrongLine(word))
        })
    }

    // --- After an answer -----------------------------------------------------------------

    private fun answer(step: Step, way: Way, ok: Boolean, line: String) {
        hideKeyboard()
        val first = answered.add(step.word.id)
        val worth = WordBook.answer(this, step.word, ok, way, first)
        points += worth
        if (first && ok) right++
        if (!ok) steps.add(Step(step.word, intro = false, again = true))
        val feedback = when {
            ok && line.isEmpty() -> tr("Toʻgʻri!") + if (worth > 0) "  +$worth" else ""
            ok -> line
            else -> line
        }
        stage.addView(Ui.gap(this, 6))
        stage.addView(centered(Ui.label(this, feedback, 17f, if (ok) R.color.teal else R.color.danger, weight = 700)))
        if (ok && voice.canSay(step.word.lang) && way != Way.LISTEN && way != Way.CHOOSE) voice.say(step.word.text, step.word.lang)
        index++
        if (ok && line.isEmpty()) {
            handler.postDelayed({ if (!isFinishing) showNext() }, NEXT_AFTER_MS)
        } else {
            stage.addView(Ui.gap(this, 12))
            stage.addView(Ui.button(this, tr("Davom etish")) { showNext() })
        }
    }

    private fun hideKeyboard() {
        currentFocus?.let { (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager).hideSoftInputFromWindow(it.windowToken, 0) }
    }

    private fun finishSession() {
        bar.progress = bar.max
        head.text = ""
        stage.removeAllViews()
        val card = Ui.card(this, radiusDp = 20)
        card.gravity = Gravity.CENTER_HORIZONTAL
        card.addView(centered(Ui.label(this, tr("{0} / {1}", right, total), 44f, heading = true)))
        card.addView(centered(Ui.label(this, tr("soʻz birinchi urinishda topildi"), 14f, R.color.text_second)))
        card.addView(Ui.gap(this, 12))
        val praise = when {
            right == total -> tr("Barakalla! Hammasi toʻgʻri.")
            right * 2 >= total -> tr("Zoʻr! Xato qilinganlari ertaga yana chiqadi.")
            else -> tr("Hechqisi yoʻq: xato qilingan soʻzlar ertaga yana chiqadi.")
        }
        card.addView(centered(Ui.label(this, praise, 18f, weight = 600)))
        if (points > 0) {
            card.addView(Ui.gap(this, 10))
            card.addView(centered(Ui.label(this, tr("+{0} ball", points), 22f, R.color.saffron_text, weight = 700)))
        }
        stage.addView(card)
        stage.addView(Ui.gap(this, 16))
        stage.addView(Ui.button(this, tr("Tayyor")) { finish() })
    }
}
