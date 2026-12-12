package uz.famillyapp.child

import uz.famillyapp.health.Joint
import uz.famillyapp.health.Joints
import uz.famillyapp.health.PoseFrame

import kotlin.math.abs
import kotlin.random.Random

/**
 * Harakatli oʻyinlar: three games played with the body or the voice, not with taps.
 * - hands (Qoʻl bilan javob): a sum on the screen and two answers, one on each side. The child
 *   raises a hand on the side of the right answer and holds it there for a moment.
 * - simon (Aytganimni qil): the phone says a move ("raise your left hand", "squat") and the child
 *   does it. From level 4 some moves come without "Birga aytadi": then the child stays still.
 * - voice (Ogʻzaki hisob): the phone says a sum and the child says the answer aloud.
 *
 * This file has the questions and the rules that read a [PoseFrame] or a heard sentence; it has
 * no Android in it, so checks/MovesTest.kt runs it on CI. The rounds are 10 questions and go to
 * the server like the brain games (Games.finish), with the same levels and points.
 */
data class SideQuestion(val prompt: String, val left: Int, val right: Int, val answerLeft: Boolean)

/** One move of Aytganimni qil. [trick]: said without "Birga aytadi", so the right answer is not to do it. */
data class Command(val pose: Int, val trick: Boolean, val seconds: Int)

data class SpokenQuestion(val prompt: String, val answer: Int)

/** One call of Toʻxta-yur: [go] = move (run on the spot, dance), else freeze. [graceMs]: time to stop; [holdMs]: time to stay frozen. */
data class FreezeCall(val go: Boolean, val graceMs: Long, val holdMs: Long) {
    /** The whole time the call lasts: moving needs [Moves.MOVE_MS] of movement within it. */
    val seconds: Int get() = if (go) 5 else ((graceMs + holdMs + 999L) / 1000L).toInt() + 1
}

/**
 * Toʻxta-yur judged as it goes: fed the body's speed (shoulder widths a second) and the time since
 * the last picture; says right (1), wrong (-1) or not yet (0).
 */
class FreezeJudge(private val call: FreezeCall) {
    private var elapsed = 0L
    private var moving = 0L

    fun feed(speed: Float, dtMs: Long): Int {
        elapsed += dtMs
        if (call.go) {
            if (speed >= Moves.MOVING) moving += dtMs
            return if (moving >= Moves.MOVE_MS) 1 else 0
        }
        if (elapsed <= call.graceMs) return 0
        if (speed >= Moves.MOVING) return -1
        return if (elapsed >= call.graceMs + call.holdMs) 1 else 0
    }
}

object Moves {
    // The moves of Aytganimni qil.
    const val BOTH_UP = 1
    const val LEFT_UP = 2
    const val RIGHT_UP = 3
    const val ARMS_OUT = 4
    const val SQUAT = 5

    // A side of the screen, as the child sees it.
    const val NONE = 0
    const val LEFT = 1
    const val RIGHT = 2

    /** How long a move or a raised hand must last to count: a wave on the way does not answer. */
    const val HOLD_MS = 600L
    /** Seconds for one question of Qoʻl bilan javob; after that it counts as not answered. */
    const val SIDE_SECONDS = 12

    // --- The questions -----------------------------------------------------------------------

    /** Ten sums of Tez hisob at [level], each with the answer and one wrong number; five answers on each side. */
    fun sideRound(level: Int, random: Random): List<SideQuestion> {
        val sides = List(Brain.QUESTIONS) { it < Brain.QUESTIONS / 2 }.shuffled(random)
        return Brain.round(Brain.COUNT, level, random).mapIndexed { i, q ->
            val right = q.options[q.answer].text.toInt()
            val others = q.options.indices.filter { it != q.answer }
            val wrong = q.options[others[random.nextInt(others.size)]].text.toInt()
            val answerLeft = sides[i]
            SideQuestion(prompt(q.prompt), if (answerLeft) right else wrong, if (answerLeft) wrong else right, answerLeft)
        }
    }

    /** Ten sums of Tez hisob at [level], to be said aloud. */
    fun spokenRound(level: Int, random: Random): List<SpokenQuestion> =
        Brain.round(Brain.COUNT, level, random).map { SpokenQuestion(prompt(it.prompt), it.options[it.answer].text.toInt()) }

    private fun prompt(text: String): String = text.removeSuffix(" = ?").trim()

    /** The moves at [level]: more kinds of move, less time and some tricks as the level grows. */
    fun commands(level: Int, random: Random): List<Command> {
        val l = level.coerceIn(1, Brain.MAX_LEVEL)
        val poses = when {
            l <= 2 -> listOf(BOTH_UP, LEFT_UP, RIGHT_UP)
            l <= 4 -> listOf(BOTH_UP, LEFT_UP, RIGHT_UP, ARMS_OUT)
            else -> listOf(BOTH_UP, LEFT_UP, RIGHT_UP, ARMS_OUT, SQUAT)
        }
        val tricks = when {
            l <= 3 -> 0
            l <= 6 -> 2
            else -> 3
        }
        val seconds = when {
            l <= 3 -> 6
            l <= 6 -> 5
            l <= 8 -> 4
            else -> 3
        }
        // Never a trick first: the child learns the game on a plain move.
        val trickAt = (1 until Brain.QUESTIONS).shuffled(random).take(tricks).toSet()
        val result = ArrayList<Command>()
        var last = -1
        for (i in 0 until Brain.QUESTIONS) {
            var pose = poses[random.nextInt(poses.size)]
            if (pose == last) pose = poses[(poses.indexOf(pose) + 1 + random.nextInt(poses.size - 1)) % poses.size]
            result.add(Command(pose, i in trickAt, seconds))
            last = pose
        }
        return result
    }

    // --- Toʻxta-yur -----------------------------------------------------------------------------

    /** The body moves at least this fast (shoulder widths a second) to count as moving. */
    const val MOVING = 0.6f
    /** Moving this long within a "Yur!" answers it. */
    const val MOVE_MS = 1_500L

    /** Ten calls at [level]: the first is "Yur!"; later, the same call twice in a row now and then, to catch the child out; less time to stop and longer to stay frozen. */
    fun freezeRound(level: Int, random: Random): List<FreezeCall> {
        val l = level.coerceIn(1, Brain.MAX_LEVEL)
        val grace = 1_100L - (l - 1) * 70L
        val hold = 2_000L + (l - 1) * 120L
        val repeats = if (l <= 3) 0 else if (l <= 6) 2 else 3
        val again = (2 until Brain.QUESTIONS).shuffled(random).take(repeats).toSet()
        val result = ArrayList<FreezeCall>()
        var go = true
        for (i in 0 until Brain.QUESTIONS) {
            if (i > 0 && i !in again) go = !go
            result.add(FreezeCall(go, grace, hold))
        }
        return result
    }

    private val MOVING_JOINTS = listOf(
        Joints.NOSE, Joints.LEFT_SHOULDER, Joints.RIGHT_SHOULDER, Joints.LEFT_ELBOW, Joints.RIGHT_ELBOW,
        Joints.LEFT_WRIST, Joints.RIGHT_WRIST, Joints.LEFT_HIP, Joints.RIGHT_HIP,
        Joints.LEFT_KNEE, Joints.RIGHT_KNEE, Joints.LEFT_ANKLE, Joints.RIGHT_ANKLE,
    )

    /**
     * How fast the body moved between two pictures [dtMs] apart: the joints seen in both, how far
     * they went on average, in shoulder widths a second. Null when the shoulders are not seen.
     */
    fun speed(before: PoseFrame, now: PoseFrame, dtMs: Long): Float? {
        if (dtMs <= 0L) return null
        val ls = now.seen(Joints.LEFT_SHOULDER) ?: return null
        val rs = now.seen(Joints.RIGHT_SHOULDER) ?: return null
        val width = abs(ls.x - rs.x)
        if (width < now.width * 0.04f) return null
        val moves = MOVING_JOINTS.mapNotNull { type ->
            val a = before.seen(type) ?: return@mapNotNull null
            val b = now.seen(type) ?: return@mapNotNull null
            kotlin.math.hypot((b.x - a.x).toDouble(), (b.y - a.y).toDouble()).toFloat()
        }
        if (moves.size < 4) return null
        return moves.average().toFloat() / width * 1000f / dtMs
    }

    /** Whether a move needs the legs in the picture (the whole body, phone further away). */
    fun needsLegs(commands: List<Command>): Boolean = commands.any { it.pose == SQUAT }

    // --- Reading the body ----------------------------------------------------------------------

    private class Arms(val ls: Joint, val rs: Joint, val lw: Joint?, val rw: Joint?, val width: Float, val outward: Float)

    /** The shoulders and wrists; null when the shoulders are not seen. Left and right are the child's own. */
    private fun arms(frame: PoseFrame): Arms? {
        val ls = frame.seen(Joints.LEFT_SHOULDER) ?: return null
        val rs = frame.seen(Joints.RIGHT_SHOULDER) ?: return null
        val width = abs(ls.x - rs.x)
        // Seen from the side the shoulders overlap and nothing can be judged.
        if (width < frame.width * 0.04f) return null
        // Facing the camera, the child's left shoulder is on one side of the picture: away from the right one is "out".
        val outward = if (ls.x > rs.x) 1f else -1f
        return Arms(ls, rs, frame.seen(Joints.LEFT_WRIST), frame.seen(Joints.RIGHT_WRIST), width, outward)
    }

    /** A hand above its shoulder by most of an upper arm (y grows downwards). */
    private fun up(wrist: Joint?, shoulder: Joint, width: Float): Boolean = wrist != null && wrist.y < shoulder.y - 0.6f * width

    /** An arm straight out to the side, near the shoulder's height. */
    private fun out(wrist: Joint?, shoulder: Joint, width: Float, outward: Float): Boolean =
        wrist != null && (wrist.x - shoulder.x) * outward > 0.8f * width && abs(wrist.y - shoulder.y) < 0.5f * width

    /** Hips down near the knees: the thighs are about level. Needs one leg seen whole. */
    fun squatting(frame: PoseFrame): Boolean {
        val rises = listOf(
            Triple(Joints.LEFT_HIP, Joints.LEFT_KNEE, Joints.LEFT_ANKLE),
            Triple(Joints.RIGHT_HIP, Joints.RIGHT_KNEE, Joints.RIGHT_ANKLE),
        ).mapNotNull { (h, k, a) ->
            val hip = frame.seen(h) ?: return@mapNotNull null
            val knee = frame.seen(k) ?: return@mapNotNull null
            val ankle = frame.seen(a) ?: return@mapNotNull null
            val shin = ankle.y - knee.y
            if (shin <= 0f) null else (knee.y - hip.y) / shin
        }
        // Standing, the thigh is about as long as the shin (about 1); squatting, it is nearly flat.
        return rises.isNotEmpty() && rises.average() < 0.45
    }

    /** Whether the body shows [pose] now. A raised hand with the other one up too is not "one hand". */
    fun matches(pose: Int, frame: PoseFrame): Boolean {
        if (pose == SQUAT) return squatting(frame)
        val a = arms(frame) ?: return false
        val leftUp = up(a.lw, a.ls, a.width)
        val rightUp = up(a.rw, a.rs, a.width)
        return when (pose) {
            BOTH_UP -> leftUp && rightUp
            LEFT_UP -> leftUp && !rightUp
            RIGHT_UP -> rightUp && !leftUp
            ARMS_OUT -> out(a.lw, a.ls, a.width, a.outward) && out(a.rw, a.rs, a.width, -a.outward)
            else -> false
        }
    }

    /** Standing still between moves: no hand up, no arm out, not squatting. */
    fun still(frame: PoseFrame): Boolean {
        val a = arms(frame) ?: return false
        if (up(a.lw, a.ls, a.width) || up(a.rw, a.rs, a.width)) return false
        if (out(a.lw, a.ls, a.width, a.outward) || out(a.rw, a.rs, a.width, -a.outward)) return false
        return !squatting(frame)
    }

    /**
     * The side of the screen where the one raised hand is, as the child sees the screen: the picture
     * is shown [mirror]ed for the front camera, so a hand on the picture's left shows on the right.
     * Both hands up, or none: [NONE].
     */
    fun raisedSide(frame: PoseFrame, mirror: Boolean): Int {
        val a = arms(frame) ?: return NONE
        val raised = listOfNotNull(a.lw?.takeIf { up(it, a.ls, a.width) }, a.rw?.takeIf { up(it, a.rs, a.width) })
        if (raised.size != 1) return NONE
        val middle = (a.ls.x + a.rs.x) / 2f
        val onPictureLeft = raised[0].x < middle
        return if (onPictureLeft != mirror) LEFT else RIGHT
    }

    /** The shoulders, head and at least one arm: enough for Qoʻl bilan javob. */
    fun upperBodySeen(frame: PoseFrame): Boolean =
        frame.seen(Joints.NOSE) != null && arms(frame) != null &&
            (frame.seen(Joints.LEFT_ELBOW) != null || frame.seen(Joints.RIGHT_ELBOW) != null)

    // --- Hearing a number ----------------------------------------------------------------------

    private val WORDS: Map<String, Int> = buildMap {
        // Uzbek, written without the ʻ that recognisers often drop or change.
        listOf("nol", "bir", "ikki", "uch", "tort", "besh", "olti", "yetti", "sakkiz", "toqqiz").forEachIndexed { i, w -> put(w, i) }
        listOf("on" to 10, "yigirma" to 20, "ottiz" to 30, "qirq" to 40, "ellik" to 50, "oltmish" to 60,
            "yetmish" to 70, "sakson" to 80, "toqson" to 90, "yuz" to 100, "bitta" to 1, "nul" to 0).forEach { (w, n) -> put(w, n) }
        // Russian.
        listOf("ноль", "один", "два", "три", "четыре", "пять", "шесть", "семь", "восемь", "девять", "десять",
            "одиннадцать", "двенадцать", "тринадцать", "четырнадцать", "пятнадцать", "шестнадцать", "семнадцать",
            "восемнадцать", "девятнадцать").forEachIndexed { i, w -> put(w, i) }
        listOf("одна" to 1, "две" to 2, "нуль" to 0, "двадцать" to 20, "тридцать" to 30, "сорок" to 40, "пятьдесят" to 50,
            "шестьдесят" to 60, "семьдесят" to 70, "восемьдесят" to 80, "девяносто" to 90, "сто" to 100).forEach { (w, n) -> put(w, n) }
        // English.
        listOf("zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten", "eleven",
            "twelve", "thirteen", "fourteen", "fifteen", "sixteen", "seventeen", "eighteen", "nineteen").forEachIndexed { i, w -> put(w, i) }
        listOf("twenty" to 20, "thirty" to 30, "forty" to 40, "fifty" to 50, "sixty" to 60, "seventy" to 70,
            "eighty" to 80, "ninety" to 90, "hundred" to 100).forEach { (w, n) -> put(w, n) }
    }

    /** Words said between the parts of one number: "one hundred and five", "сто и пять". */
    private val JOINERS = setOf("and", "va", "и")

    private fun word(token: String): Int? {
        WORDS[token]?.let { return it }
        // Uzbek counting words: "beshta", "onta".
        if (token.length > 3 && token.endsWith("ta")) WORDS[token.dropLast(2)]?.let { return it }
        return null
    }

    /**
     * The first number in what was heard, as digits ("25") or words in Uzbek, Russian or English
     * ("yigirma besh", "двадцать пять", "twenty-five"). Null when there is none.
     */
    fun number(heard: String): Int? {
        val text = heard.lowercase()
            .replace(Regex("[ʻʼ'‘’`´]"), "")
            .replace('ё', 'е')
        val tokens = text.split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }
        var value = 0
        var started = false
        for (token in tokens) {
            if (token.all { it.isDigit() }) {
                if (started) break
                return token.toIntOrNull()
            }
            val n = word(token)
            if (n == null) {
                if (started && token in JOINERS) continue
                if (started) break
                continue
            }
            value = when {
                n == 100 -> if (value == 0) 100 else value * 100
                else -> value + n
            }
            started = true
        }
        return if (started) value else null
    }

    /**
     * What the child said, from the recogniser's guesses (best first): the answer when one of the
     * first three guesses is it (a recogniser often hears "o'n bir" right only in its second
     * guess), else the first number heard. Null when no guess holds a number.
     */
    fun heard(guesses: List<String>, answer: Int): Int? {
        val numbers = guesses.map { number(it) }
        if (numbers.take(3).any { it == answer }) return answer
        return numbers.firstOrNull { it != null }
    }

    /** A sum the way it is said: "7 + 5" becomes "7 plyus 5 necha boʻladi?". */
    fun spoken(prompt: String, lang: String): String {
        val words = when (lang) {
            "ru" -> mapOf("+" to "плюс", "−" to "минус", "×" to "умножить на", ":" to "разделить на")
            "en" -> mapOf("+" to "plus", "−" to "minus", "×" to "times", ":" to "divided by")
            else -> mapOf("+" to "plyus", "−" to "minus", "×" to "karra", ":" to "boʻlinganda")
        }
        val said = prompt.split(" ").joinToString(" ") { words[it] ?: it }
        return when (lang) {
            "ru" -> "Сколько будет $said?"
            "en" -> "What is $said?"
            else -> "$said necha boʻladi?"
        }
    }
}

/** A value that has to stay the same for a while before it counts: a raised hand held, a move done. */
class Hold(private val holdMs: Long = Moves.HOLD_MS) {
    var value: Int = Int.MIN_VALUE
        private set
    private var since = 0L

    /** Feeds what is seen at [timeMs]; true once the same [seen] has lasted [holdMs]. */
    fun feed(seen: Int, timeMs: Long): Boolean {
        if (seen != value) {
            value = seen
            since = timeMs
        }
        return timeMs - since >= holdMs
    }

    fun reset() {
        value = Int.MIN_VALUE
    }
}
