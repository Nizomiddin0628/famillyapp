package uz.famillyapp.child

import uz.famillyapp.tr

import uz.famillyapp.BaseActivity
import uz.famillyapp.L
import uz.famillyapp.R
import uz.famillyapp.Ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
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
 * Ogʻzaki hisob: the phone says a sum (and shows it), the child taps the microphone and says the
 * answer aloud. The phone's own speech recognition hears it, in the app's language; Moves.number
 * reads the number from the words. When the phone cannot hear, the microphone is not allowed, or it
 * did not understand twice, the answer is written instead. A round is 10 sums, sent like a brain game.
 */
class VoiceGameActivity : BaseActivity() {

    private companion object {
        const val ASK_MIC = 62
        const val NEXT_AFTER_MS = 1_400L
        const val MISSES_BEFORE_WRITING = 2
    }

    private val handler = Handler(Looper.getMainLooper())
    private lateinit var voice: Voice
    private var noMic = false
    private var afterMic: (() -> Unit)? = null

    private var level = 1
    private var questions: List<SpokenQuestion> = emptyList()
    private var index = 0
    private var correct = 0
    private var misses = 0
    private var startedAt = 0L
    /** An answer was given and the next sum is on its way: further taps do nothing. */
    private var waiting = false

    private lateinit var head: TextView
    private lateinit var bar: ProgressBar
    private lateinit var stage: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        voice = Voice(this) { runOnUiThread { if (!isFinishing && index == 0 && !waiting && questions.isNotEmpty()) say() } }
        val page = Ui.page(this)
        page.addView(Ui.label(this, GameArt.name(Brain.VOICE), 22f, heading = true))
        head = Ui.label(this, "", 14f, R.color.text_second)
        page.addView(head)
        bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = Brain.QUESTIONS
            progressDrawable.setTint(this@VoiceGameActivity.getColor(R.color.brand))
        }
        page.addView(bar, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 8)).apply {
            topMargin = Ui.dp(this@VoiceGameActivity, 10)
            bottomMargin = Ui.dp(this@VoiceGameActivity, 20)
        })
        stage = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        page.addView(stage)
        start()
    }

    override fun onPause() {
        voice.stopListening()
        super.onPause()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        voice.close()
        super.onDestroy()
    }

    private fun start() {
        handler.removeCallbacksAndMessages(null)
        level = Games.state(this).level(Brain.VOICE)
        questions = Moves.spokenRound(level, Random(System.nanoTime()))
        index = 0
        correct = 0
        startedAt = SystemClock.elapsedRealtime()
        showNext()
    }

    private fun canSpeak(): Boolean = !noMic && voice.canHear()

    private fun showNext() {
        waiting = false
        misses = 0
        if (index >= questions.size) {
            finishRound()
            return
        }
        head.text = tr("{0}-daraja · {1} / {2}", level, index + 1, questions.size)
        bar.progress = index
        showQuestion(write = !canSpeak())
        say()
    }

    /** Says the sum aloud, when the phone has a voice for the app's language. */
    private fun say() {
        if (index < questions.size) voice.say(Moves.spoken(questions[index].prompt, L.lang), L.lang)
    }

    private fun centered(view: TextView): TextView = view.apply { gravity = Gravity.CENTER_HORIZONTAL }

    private fun showQuestion(write: Boolean, line: String = "") {
        val q = questions[index]
        stage.removeAllViews()
        stage.addView(centered(Ui.label(this, if (write) tr("Javobni yoz") else tr("Misolni eshit va javobni ovoz chiqarib ayt"), 16f, R.color.text_second)))
        stage.addView(Ui.gap(this, 14))
        stage.addView(centered(Ui.label(this, q.prompt + " = ?", if (q.prompt.length > 12) 34f else 42f, heading = true)))
        stage.addView(Ui.gap(this, 24))
        if (line.isNotEmpty()) {
            stage.addView(centered(Ui.label(this, line, 15f, R.color.saffron_text, weight = 600)))
            stage.addView(Ui.gap(this, 12))
        }
        if (write) showField() else showMic()
        stage.addView(Ui.gap(this, 10))
        stage.addView(Ui.button(this, tr("Yana eshitish"), primary = false) { say() })
    }

    private fun showMic() {
        stage.addView(Ui.button(this, tr("Gapirish")) { listen() })
        stage.addView(Ui.gap(this, 10))
        stage.addView(Ui.button(this, tr("Yozib javob berish"), primary = false) {
            if (!waiting) {
                voice.stopListening()
                showQuestion(write = true)
            }
        })
    }

    private fun listen() {
        if (waiting) return
        withMic({
            voice.listen(
                L.lang,
                onStart = { runOnUiThread { if (!isFinishing && !waiting) listening() } },
                onHeard = { guesses -> runOnUiThread { if (!isFinishing && !waiting) heard(guesses) } },
                onMissed = { runOnUiThread { if (!isFinishing && !waiting) missed() } },
            )
        }, { showQuestion(write = true) })
    }

    private fun listening() {
        stage.removeAllViews()
        stage.addView(centered(Ui.label(this, questions[index].prompt + " = ?", 42f, heading = true)))
        stage.addView(Ui.gap(this, 24))
        stage.addView(centered(Ui.label(this, tr("Eshityapman… Javobni ayt"), 20f, R.color.brand, weight = 700)))
        stage.addView(Ui.gap(this, 16))
        stage.addView(Ui.button(this, tr("Toʻxtatish"), primary = false) {
            voice.stopListening()
            showQuestion(write = false)
        })
    }

    private fun heard(guesses: List<String>) {
        val q = questions[index]
        val number = Moves.heard(guesses, q.answer)
        if (number == null) {
            missed()
            return
        }
        answered(number, q.answer)
    }

    private fun missed() {
        misses++
        val write = misses >= MISSES_BEFORE_WRITING
        showQuestion(write, if (write) tr("Ovozingni tushunmadim. Javobni yozib qoʻy.") else tr("Tushunmadim. Yana bir bor, aniqroq ayt."))
    }

    private fun showField() {
        val field = EditText(this).apply {
            textSize = 26f
            typeface = Ui.typeface(this@VoiceGameActivity, true, 600)
            gravity = Gravity.CENTER
            setTextColor(getColor(R.color.text))
            setHintTextColor(getColor(R.color.text_second))
            hint = tr("Javob")
            inputType = InputType.TYPE_CLASS_NUMBER
            imeOptions = EditorInfo.IME_ACTION_DONE
            isSingleLine = true
            importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
            background = Ui.fieldBackground(this@VoiceGameActivity, R.color.card)
            setPadding(Ui.dp(this@VoiceGameActivity, 16), Ui.dp(this@VoiceGameActivity, 12), Ui.dp(this@VoiceGameActivity, 16), Ui.dp(this@VoiceGameActivity, 12))
            minHeight = Ui.dp(this@VoiceGameActivity, 60)
        }
        stage.addView(field)
        stage.addView(Ui.gap(this, 14))
        val check = {
            val value = field.text.toString().trim().toIntOrNull()
            if (!waiting && value != null) answered(value, questions[index].answer)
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
        field.requestFocus()
        handler.postDelayed({
            if (!isFinishing) (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager).showSoftInput(field, 0)
        }, 200)
    }

    private fun answered(said: Int, answer: Int) {
        waiting = true
        val right = said == answer
        if (right) correct++
        val q = questions[index]
        stage.removeAllViews()
        stage.addView(centered(Ui.label(this, q.prompt + " = " + answer, 38f, heading = true)))
        stage.addView(Ui.gap(this, 16))
        stage.addView(centered(Ui.label(this, if (right) tr("Toʻgʻri!") else tr("Sen aytding: {0}. Toʻgʻri javob: {1}", said, answer),
            20f, if (right) R.color.brand else R.color.danger, weight = 700)))
        index++
        handler.postDelayed({ if (!isFinishing) showNext() }, NEXT_AFTER_MS)
    }

    // --- The microphone ---------------------------------------------------------------------

    private fun withMic(then: () -> Unit, otherwise: () -> Unit) {
        if (!canSpeak()) return otherwise()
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
            // No microphone: the answers are written for the rest of the round.
            noMic = true
            if (index < questions.size && !waiting) showQuestion(write = true)
        }
    }

    // --- The end ----------------------------------------------------------------------------

    private fun finishRound() {
        val total = questions.size
        val seconds = ((SystemClock.elapsedRealtime() - startedAt) / 1000).toInt()
        val before = level
        val state = Games.state(this)
        val worth = Games.finish(this, Brain.VOICE, level, correct, total, seconds)
        val after = Games.state(this).level(Brain.VOICE)
        bar.progress = total
        head.text = tr("{0}-daraja", before)
        stage.removeAllViews()

        val card = Ui.card(this, radiusDp = 20)
        card.gravity = Gravity.CENTER_HORIZONTAL
        card.addView(centered(Ui.label(this, tr("{0} / {1}", correct, total), 44f, heading = true)))
        card.addView(centered(Ui.label(this, tr("toʻgʻri javob"), 14f, R.color.text_second)))
        card.addView(Ui.gap(this, 12))
        val praise = when {
            correct == total -> tr("Barakalla! Hammasi toʻgʻri.")
            Brain.passed(correct, total) -> tr("Zoʻr natija!")
            else -> tr("Yana urinib koʻr, har safar yaxshiroq chiqadi.")
        }
        card.addView(centered(Ui.label(this, praise, 18f, weight = 600)))
        val levelLine = when {
            seconds < Brain.shortest(Brain.VOICE, total) -> tr("Juda tez boʻldi: bu safar hisobga olinmadi.")
            after > before -> tr("Yangi daraja: {0}", after)
            after < before -> tr("Keyingi safar biroz osonroq boʻladi.")
            else -> tr("Daraja: {0}", after)
        }
        card.addView(centered(Ui.label(this, levelLine, 15f, R.color.text_second)))
        val pointsLine = when {
            worth > 0 -> tr("+{0} ball", worth)
            Brain.passed(correct, total) && state.enabled && state.dailyPoints > 0 && state.pointsLeft == 0 ->
                tr("Bugungi oʻyin ballari allaqachon yigʻilgan.")
            else -> ""
        }
        if (pointsLine.isNotEmpty()) {
            card.addView(Ui.gap(this, 10))
            card.addView(centered(Ui.label(this, pointsLine, if (worth > 0) 22f else 14f, if (worth > 0) R.color.saffron_text else R.color.text_second, weight = 700)))
        }
        stage.addView(card)
        stage.addView(Ui.gap(this, 16))
        stage.addView(Ui.button(this, tr("Yana oʻynash")) { start() })
        stage.addView(Ui.gap(this, 10))
        stage.addView(Ui.button(this, tr("Boshqa oʻyin"), primary = false) { finish() })
    }
}
