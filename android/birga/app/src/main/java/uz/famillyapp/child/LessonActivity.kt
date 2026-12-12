package uz.famillyapp.child

import uz.famillyapp.tr

import uz.famillyapp.BaseActivity
import uz.famillyapp.Flow
import uz.famillyapp.R
import uz.famillyapp.Ui

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import kotlin.random.Random

/**
 * One language lesson: the rule in Uzbek with examples (the phone's voice says them), then its
 * exercises one by one: fill the gap, pick the right sentence, put the words in order. Only the
 * first answer counts; a wrong one shows the right sentence. At the end the lesson is kept on the
 * phone and sent (LangBook.finish), so lessons work without the internet.
 */
class LessonActivity : BaseActivity() {

    companion object {
        private const val NEXT_AFTER_MS = 1100L
    }

    private val handler = Handler(Looper.getMainLooper())
    private val random = Random(System.nanoTime())
    private lateinit var voice: Voice
    private lateinit var lesson: Lesson

    private var index = -1
    private var right = 0
    private var startedAt = 0L
    private var waiting = false

    private lateinit var head: TextView
    private lateinit var bar: ProgressBar
    private lateinit var stage: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val found = Course.lesson(intent.getStringExtra("lesson").orEmpty())
        if (found == null) {
            finish()
            return
        }
        lesson = found
        // The voice gets ready a moment after the screen: the rule is drawn again then, with its buttons.
        voice = Voice(this) { runOnUiThread { if (!isFinishing && index < 0) showTip() } }
        val page = Ui.page(this)
        page.addView(Ui.label(this, lesson.title, 22f, heading = true))
        head = Ui.label(this, "", 14f, R.color.text_second)
        page.addView(head)
        bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            progressDrawable.setTint(this@LessonActivity.getColor(R.color.brand))
            max = lesson.items.size
        }
        page.addView(bar, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 8)).apply {
            topMargin = Ui.dp(this@LessonActivity, 10)
            bottomMargin = Ui.dp(this@LessonActivity, 20)
        })
        stage = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        page.addView(stage)
        showTip()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        if (::voice.isInitialized) voice.close()
        super.onDestroy()
    }

    private fun centered(view: TextView): TextView = view.apply { gravity = Gravity.CENTER_HORIZONTAL }

    private fun say(text: String) {
        if (voice.canSay(lesson.lang)) voice.say(text, lesson.lang)
    }

    private fun listenButton(text: String, label: String = tr("Eshitish")): View? {
        if (!voice.canSay(lesson.lang)) return null
        return Ui.button(this, label, primary = false) { say(text) }
    }

    // --- The rule ------------------------------------------------------------------------

    private fun showTip() {
        index = -1
        head.text = tr("Qoida")
        bar.progress = 0
        stage.removeAllViews()
        val card = Ui.card(this, R.color.brand_tint, radiusDp = 20)
        card.addView(Ui.label(this, lesson.tip, 16f))
        stage.addView(card)
        stage.addView(Ui.gap(this, 16))
        stage.addView(Ui.label(this, tr("Misollar"), 15f, R.color.text_second, weight = 600))
        stage.addView(Ui.gap(this, 8))
        for ((sentence, meaning) in lesson.examples) {
            val example = Ui.card(this, radiusDp = 16)
            example.addView(Ui.label(this, sentence, 19f, weight = 600))
            example.addView(Ui.label(this, meaning, 14f, R.color.text_second))
            if (voice.canSay(lesson.lang)) Ui.tap(example, 16) { say(sentence) }
            stage.addView(example)
            stage.addView(Ui.gap(this, 8))
        }
        if (voice.canSay(lesson.lang)) {
            stage.addView(Ui.label(this, tr("Misolni bossang, telefon uni oʻqib beradi."), 13f, R.color.text_second))
        }
        stage.addView(Ui.gap(this, 16))
        stage.addView(Ui.button(this, tr("Mashqlarni boshlash")) {
            index = 0
            right = 0
            startedAt = SystemClock.elapsedRealtime()
            showNext()
        })
    }

    // --- The exercises -------------------------------------------------------------------

    private fun showNext() {
        waiting = false
        handler.removeCallbacksAndMessages(null)
        if (index >= lesson.items.size) {
            finishLesson()
            return
        }
        bar.progress = index
        head.text = tr("{0} / {1}", index + 1, lesson.items.size)
        stage.removeAllViews()
        when (val item = lesson.items[index]) {
            is Exercise.Fill -> showFill(item)
            is Exercise.Pick -> showPick(item)
            is Exercise.Order -> showOrder(item)
        }
    }

    private fun tile(text: String, size: Float = 18f, color: Int = R.color.card): TextView =
        Ui.label(this, text, size, weight = 600).apply {
            gravity = Gravity.CENTER
            minHeight = Ui.dp(this@LessonActivity, 52)
            setPadding(Ui.dp(this@LessonActivity, 14), Ui.dp(this@LessonActivity, 8), Ui.dp(this@LessonActivity, 14), Ui.dp(this@LessonActivity, 8))
            background = Ui.rounded(this@LessonActivity, color, 14)
        }

    private fun edged(color: Int) = Ui.rounded(this, R.color.card, 14).apply { setStroke(Ui.dp(this@LessonActivity, 3), color) }

    private val green get() = 0xFF1F9D55.toInt()

    /** The options of a question, one under another; the first of [options] is the right one. */
    private fun options(options: List<String>, rightText: String, then: (Boolean) -> Unit) {
        val shuffled = options.shuffled(random)
        val tiles = ArrayList<TextView>()
        for (choice in shuffled) {
            val tile = tile(choice)
            Ui.tap(tile, 14) {
                if (waiting) return@tap
                waiting = true
                val ok = choice == rightText
                tiles[shuffled.indexOf(rightText)].background = edged(green)
                if (!ok) tile.background = edged(getColor(R.color.danger))
                then(ok)
            }
            tiles.add(tile)
            stage.addView(tile)
            stage.addView(Ui.gap(this, 10))
        }
    }

    private fun showFill(item: Exercise.Fill) {
        stage.addView(centered(Ui.label(this, tr("Boʻsh joyga mosini tanla"), 16f, R.color.text_second)))
        stage.addView(Ui.gap(this, 14))
        stage.addView(centered(Ui.label(this, item.sentence.replace("_", "____"), 26f, heading = true)))
        stage.addView(Ui.gap(this, 6))
        stage.addView(centered(Ui.label(this, item.meaning, 15f, R.color.text_second)))
        stage.addView(Ui.gap(this, 20))
        options(item.options, item.answer) { ok -> answered(ok, item.full) }
    }

    private fun showPick(item: Exercise.Pick) {
        stage.addView(centered(Ui.label(this, tr("Qaysi gap toʻgʻri?"), 16f, R.color.text_second)))
        stage.addView(Ui.gap(this, 14))
        stage.addView(centered(Ui.label(this, item.meaning, 24f, heading = true)))
        stage.addView(Ui.gap(this, 20))
        options(listOf(item.right) + item.wrong, item.right) { ok -> answered(ok, item.right) }
    }

    /** The words are mixed: tap them in order. A placed word goes back with a tap. */
    private fun showOrder(item: Exercise.Order) {
        val listen = voice.canSay(lesson.lang)
        stage.addView(centered(Ui.label(this, if (listen) tr("Eshit va soʻzlarni tartib bilan ter") else tr("Soʻzlarni tartib bilan ter"), 16f, R.color.text_second)))
        stage.addView(Ui.gap(this, 14))
        stage.addView(centered(Ui.label(this, item.meaning, 22f, heading = true)))
        if (listen) {
            stage.addView(Ui.gap(this, 10))
            listenButton(item.sentence, tr("Gapni eshitish"))?.let { stage.addView(it) }
            handler.postDelayed({ if (!isFinishing) say(item.sentence) }, 300)
        }
        stage.addView(Ui.gap(this, 16))

        val placed = ArrayList<String>()
        val answer = Flow(this).apply {
            minimumHeight = Ui.dp(this@LessonActivity, 64)
            val pad = Ui.dp(this@LessonActivity, 8)
            setPadding(pad, pad, pad, pad)
            background = Ui.rounded(this@LessonActivity, R.color.bg, 16)
        }
        val pool = Flow(this)
        val check = Ui.button(this, tr("Tekshirish")) {}
        val ending = Course.ending(item.sentence)

        fun refresh() {
            check.isEnabled = placed.size == Course.tiles(item.sentence).size && !waiting
            check.alpha = if (check.isEnabled) 1f else 0.5f
        }

        for (word in Course.shuffled(item.sentence, random)) {
            val inPool = tile(word, 17f)
            Ui.tap(inPool, 14) {
                if (waiting || inPool.visibility != View.VISIBLE) return@tap
                inPool.visibility = View.INVISIBLE
                placed.add(word)
                val inAnswer = tile(word, 17f, R.color.brand_tint)
                Ui.tap(inAnswer, 14) {
                    if (waiting) return@tap
                    val at = answer.indexOfChild(inAnswer)
                    if (at >= 0) placed.removeAt(at)
                    answer.removeView(inAnswer)
                    inPool.visibility = View.VISIBLE
                    refresh()
                }
                answer.addView(inAnswer)
                refresh()
            }
            pool.addView(inPool)
        }
        stage.addView(answer)
        if (ending.isNotEmpty()) {
            stage.addView(Ui.label(this, tr("Gap oxirida «{0}» boʻladi", ending), 13f, R.color.text_second).apply {
                setPadding(Ui.dp(this@LessonActivity, 4), Ui.dp(this@LessonActivity, 4), 0, 0)
            })
        }
        stage.addView(Ui.gap(this, 16))
        stage.addView(pool)
        stage.addView(Ui.gap(this, 20))
        Ui.tap(check, 12, onDark = true) {
            if (waiting || placed.size != Course.tiles(item.sentence).size) return@tap
            waiting = true
            val ok = Course.isRight(placed, item.sentence)
            answer.background = edged(if (ok) green else getColor(R.color.danger))
            refresh()
            answered(ok, item.sentence)
        }
        stage.addView(check)
        refresh()
    }

    // --- After an answer -----------------------------------------------------------------

    private fun answered(ok: Boolean, sentence: String) {
        if (ok) right++
        stage.addView(Ui.gap(this, 10))
        if (ok) {
            stage.addView(centered(Ui.label(this, tr("Toʻgʻri!"), 18f, R.color.teal, weight = 700)))
        } else {
            stage.addView(centered(Ui.label(this, tr("Toʻgʻrisi:"), 15f, R.color.danger, weight = 700)))
            stage.addView(centered(Ui.label(this, sentence, 20f, weight = 600)))
        }
        say(sentence)
        index++
        if (ok) {
            handler.postDelayed({ if (!isFinishing) showNext() }, NEXT_AFTER_MS)
        } else {
            stage.addView(Ui.gap(this, 12))
            stage.addView(Ui.button(this, tr("Davom etish")) { showNext() })
        }
    }

    private fun finishLesson() {
        val total = lesson.items.size
        val seconds = ((SystemClock.elapsedRealtime() - startedAt) / 1000).toInt()
        val points = LangBook.finish(this, lesson, right, total, seconds)
        Sync.languages(this)
        bar.progress = bar.max
        head.text = ""
        stage.removeAllViews()
        val passed = Course.passed(right, total)
        val fast = Course.tooFast(seconds, total)
        val card = Ui.card(this, radiusDp = 20)
        card.gravity = Gravity.CENTER_HORIZONTAL
        card.addView(centered(Ui.label(this, tr("{0} / {1}", right, total), 44f, heading = true)))
        card.addView(centered(Ui.label(this, tr("toʻgʻri javob"), 14f, R.color.text_second)))
        card.addView(Ui.gap(this, 12))
        val praise = when {
            fast -> tr("Juda tez boʻldi. Shoshilmay, oʻylab javob ber: shunda dars hisoblanadi.")
            passed && right == total -> tr("Barakalla! Hammasi toʻgʻri. Keyingi dars ochildi.")
            passed -> tr("Zoʻr! Dars oʻtildi, keyingi dars ochildi.")
            else -> tr("Darsni oʻtish uchun 10 tadan 8 tasi toʻgʻri boʻlishi kerak. Qoidani yana bir koʻrib, qayta urinib koʻr.")
        }
        card.addView(centered(Ui.label(this, praise, 17f, weight = 600)))
        if (points > 0) {
            card.addView(Ui.gap(this, 10))
            card.addView(centered(Ui.label(this, tr("+{0} ball", points), 22f, R.color.saffron_text, weight = 700)))
        }
        stage.addView(card)
        stage.addView(Ui.gap(this, 16))
        if (!passed || fast) {
            stage.addView(Ui.button(this, tr("Qaytadan")) { showTip() })
            stage.addView(Ui.gap(this, 10))
            stage.addView(Ui.button(this, tr("Tayyor"), primary = false) { finish() })
        } else {
            stage.addView(Ui.button(this, tr("Tayyor")) { finish() })
        }
    }
}
