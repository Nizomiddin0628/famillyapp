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

/**
 * Pufaklarni yor: one bubble. [x] and [y] from 0 to 1: where in the child's reach (Moves.place);
 * [good] false for a red one, not to be touched; [lifeMs]: how long it stays up.
 */
data class Bubble(val x: Float, val y: Float, val good: Boolean, val lifeMs: Long)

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

/**
 * One thing in Ninja chaqqonligi: a [STAR][Moves.STAR] flies across at the height of the head,
 * chest or waist ([height] 0, 1, 2) and is hit with a hand; a [SWING][Moves.SWING] bomb flies across
 * at the height of the head (duck under it); a [DROP][Moves.DROP] bomb falls from above where the
 * child stands (step aside). [crossMs]: the time it takes to cross the screen.
 */
data class Flyer(val kind: Int, val fromLeft: Boolean, val height: Int, val crossMs: Long) {
    val star: Boolean get() = kind == Moves.STAR
}

/** One wall of Shakl devori: a hole in the shape of [pose] (Moves.BOTH_UP...), coming for [approachMs]. */
data class Wall(val pose: Int, val approachMs: Long)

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
    /** One misread picture is shorter than this: it does not break a hold. */
    const val FLICKER_MS = 250L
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

    private class Arms(val ls: Joint, val rs: Joint, val lw: Joint?, val rw: Joint?, val width: Float, val outward: Float, val le: Joint? = null, val re: Joint? = null) {
        val leftUp: Boolean get() = Moves.up(lw, ls, width, le)
        val rightUp: Boolean get() = Moves.up(rw, rs, width, re)
    }

    /** The shoulders and wrists; null when the shoulders are not seen. Left and right are the child's own. */
    private fun arms(frame: PoseFrame): Arms? {
        val ls = frame.seen(Joints.LEFT_SHOULDER) ?: return null
        val rs = frame.seen(Joints.RIGHT_SHOULDER) ?: return null
        val width = abs(ls.x - rs.x)
        // Seen from the side the shoulders overlap and nothing can be judged.
        if (width < frame.width * 0.04f) return null
        // Facing the camera, the child's left shoulder is on one side of the picture: away from the right one is "out".
        val outward = if (ls.x > rs.x) 1f else -1f
        return Arms(ls, rs, frame.seen(Joints.LEFT_WRIST), frame.seen(Joints.RIGHT_WRIST), width, outward,
            frame.seen(Joints.LEFT_ELBOW), frame.seen(Joints.RIGHT_ELBOW))
    }

    /**
     * A hand above its shoulder by most of an upper arm (y grows downwards). When the model loses
     * the wrist (a fast hand blurs, a sleeve hides it) an elbow well above the shoulder says the
     * same: nobody holds an elbow up there with the hand down.
     */
    private fun up(wrist: Joint?, shoulder: Joint, width: Float, elbow: Joint? = null): Boolean = when {
        wrist != null -> wrist.y < shoulder.y - 0.6f * width
        elbow != null -> elbow.y < shoulder.y - 0.3f * width
        else -> false
    }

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
        val leftUp = a.leftUp
        val rightUp = a.rightUp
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
        if (a.leftUp || a.rightUp) return false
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
        if (a.leftUp == a.rightUp) return NONE
        // The child's own left hand is on their left shoulder's side of the picture.
        val onPictureLeft = if (a.leftUp) a.ls.x < a.rs.x else a.rs.x < a.ls.x
        return if (onPictureLeft != mirror) LEFT else RIGHT
    }

    /** The shoulders, head and at least one arm: enough for Qoʻl bilan javob. */
    fun upperBodySeen(frame: PoseFrame): Boolean =
        frame.seen(Joints.NOSE) != null && arms(frame) != null &&
            (frame.seen(Joints.LEFT_ELBOW) != null || frame.seen(Joints.RIGHT_ELBOW) != null)

    // --- Pufaklarni yor ----------------------------------------------------------------------------

    /** A new bubble comes up this often; with 20 a round, a round lasts at least 44 seconds. */
    const val BUBBLE_GAP_MS = 2_200L

    /**
     * Twenty bubbles at [level]: they stay up for less time as the level grows, and from level 4
     * some are red (leave those alone). The first two are never red. One bubble comes up on the
     * other side of the body from the last one, or far from it, so the child moves.
     */
    fun bubbleRound(level: Int, random: Random): List<Bubble> {
        val l = level.coerceIn(1, Brain.MAX_LEVEL)
        val life = 3_600L - (l - 1) * 220L
        val reds = when {
            l <= 3 -> 0
            l <= 6 -> 4
            else -> 6
        }
        val redAt = (2 until Brain.ITEMS).shuffled(random).take(reds).toSet()
        val result = ArrayList<Bubble>()
        var lastX = 0.5f
        for (i in 0 until Brain.ITEMS) {
            var x = if (random.nextBoolean()) random.nextFloat() * 0.4f else 0.6f + random.nextFloat() * 0.4f
            // Too near the last one: this one goes to the other side of the body.
            if (abs(x - lastX) < 0.3f) x = if (lastX < 0.5f) 0.6f + random.nextFloat() * 0.4f else random.nextFloat() * 0.4f
            val y = random.nextFloat()
            result.add(Bubble(x, y, i !in redAt, life))
            lastX = x
        }
        return result
    }

    /** A bubble's radius in shoulder widths: big at first, smaller as the level grows. */
    fun bubbleRadius(level: Int): Float = 0.55f - (level.coerceIn(1, Brain.MAX_LEVEL) - 1) * 0.025f

    /**
     * Where [bubble] goes in the picture for the body in [frame]: within reach of the hands, from
     * above the head down to the waist, as far to the sides as the arms go. (x, y, radius) in the
     * picture's pixels; null when the shoulders are not seen.
     */
    fun place(bubble: Bubble, level: Int, frame: PoseFrame): Triple<Float, Float, Float>? {
        val a = arms(frame) ?: return null
        val cx = (a.ls.x + a.rs.x) / 2f
        val sy = (a.ls.y + a.rs.y) / 2f
        val w = a.width
        val x = cx + (bubble.x * 2f - 1f) * 2.2f * w
        val y = sy - 1.9f * w + bubble.y * 2.9f * w
        return Triple(x, y, bubbleRadius(level) * w)
    }

    /** The hands as the camera sees them: the index fingers where the model found them, else the wrists. */
    fun handPoints(frame: PoseFrame): List<Joint> = listOfNotNull(
        frame.seen(Joints.LEFT_INDEX) ?: frame.seen(Joints.LEFT_WRIST),
        frame.seen(Joints.RIGHT_INDEX) ?: frame.seen(Joints.RIGHT_WRIST),
    )

    /** A hand touches the circle at ([x], [y]) with [radius]: a little leeway, as a hand is not a point. */
    fun touches(x: Float, y: Float, radius: Float, frame: PoseFrame): Boolean {
        val a = arms(frame)
        val leeway = if (a != null) 0.2f * a.width else radius * 0.3f
        return handPoints(frame).any { kotlin.math.hypot((it.x - x).toDouble(), (it.y - y).toDouble()) <= radius + leeway }
    }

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

    // --- Ninja chaqqonligi -----------------------------------------------------------------------

    const val STAR = 0
    const val SWING = 1
    const val DROP = 2

    /**
     * Twenty things at [level]: stars to hit and, never among the first two and never three in a
     * row, bombs to avoid; more bombs, faster flight and less time between them as the level grows.
     * Bombs that fall from above (step aside) come from level 3.
     */
    fun ninjaRound(level: Int, random: Random): List<Flyer> {
        val l = level.coerceIn(1, Brain.MAX_LEVEL)
        val cross = 3_400L - (l - 1) * 190L
        val bombs = when {
            l <= 2 -> 4
            l <= 5 -> 6
            else -> 8
        }
        val bombAt = HashSet<Int>()
        val places = (2 until Brain.ITEMS).shuffled(random)
        for (i in places) {
            if (bombAt.size >= bombs) break
            if ((i - 1) in bombAt && (i - 2) in bombAt) continue
            if ((i + 1) in bombAt && (i + 2) in bombAt) continue
            if ((i - 1) in bombAt && (i + 1) in bombAt) continue
            bombAt.add(i)
        }
        var fromLeft = random.nextBoolean()
        return List(Brain.ITEMS) { i ->
            // From one side, then the other, now and then the same side twice.
            fromLeft = if (random.nextInt(4) == 0) fromLeft else !fromLeft
            when {
                i !in bombAt -> Flyer(STAR, fromLeft, random.nextInt(3), cross)
                l >= 3 && random.nextInt(5) < 2 -> Flyer(DROP, fromLeft, 0, cross)
                else -> Flyer(SWING, fromLeft, 0, cross)
            }
        }
    }

    /** The time between two things at [level]; with twenty a round, a round lasts over 40 seconds (Brain.shortest). */
    fun flyerGap(level: Int): Long = 2_600L - (level.coerceIn(1, Brain.MAX_LEVEL) - 1) * 60L

    /** A star's or a bomb's radius in shoulder widths: smaller as the level grows. */
    fun flyerRadius(level: Int): Float = 0.42f - (level.coerceIn(1, Brain.MAX_LEVEL) - 1) * 0.015f

    /** The middle of the shoulders and the shoulder width, in the picture's pixels; null when not seen. */
    private fun shoulders(frame: PoseFrame): Triple<Float, Float, Float>? {
        val ls = frame.seen(Joints.LEFT_SHOULDER) ?: return null
        val rs = frame.seen(Joints.RIGHT_SHOULDER) ?: return null
        val width = abs(ls.x - rs.x)
        if (width < frame.width * 0.04f) return null
        return Triple((ls.x + rs.x) / 2f, (ls.y + rs.y) / 2f, width)
    }

    /**
     * Where a flyer goes up and down in the picture, for the body in [frame]: a star at [height] 0
     * a little above the head (a hand reaches up), 1 at the chest, 2 at the waist; a swinging bomb
     * at the head itself. Null when the shoulders are not seen.
     */
    fun flyerY(flyer: Flyer, frame: PoseFrame): Float? {
        val (_, y, width) = shoulders(frame) ?: return null
        val head = frame.seen(Joints.NOSE)?.y ?: (y - 0.9f * width)
        if (flyer.kind == SWING) return head
        return when (flyer.height) {
            0 -> head - 0.45f * width
            1 -> y + 0.35f * width
            else -> y + 1.1f * width
        }
    }

    /** Where a falling bomb comes down, left to right in the picture: over the middle of the body. */
    fun dropX(frame: PoseFrame): Float? = shoulders(frame)?.first

    /**
     * The head and the chest as circles (x, y, radius) in the picture's pixels: what a bomb must not
     * touch. Null when the shoulders are not seen.
     */
    fun bodyZones(frame: PoseFrame): List<Triple<Float, Float, Float>>? {
        val (x, y, width) = shoulders(frame) ?: return null
        val nose = frame.seen(Joints.NOSE)
        val head = Triple(nose?.x ?: x, nose?.y ?: (y - 0.9f * width), 0.42f * width)
        val chest = Triple(x, y + 0.35f * width, 0.5f * width)
        return listOf(head, chest)
    }

    /** A bomb at ([x], [y]) with [radius] touches the body. */
    fun bombHits(x: Float, y: Float, radius: Float, zones: List<Triple<Float, Float, Float>>): Boolean =
        zones.any { (zx, zy, zr) -> kotlin.math.hypot((x - zx).toDouble(), (y - zy).toDouble()) < radius + zr }

    // --- Shakl devori ----------------------------------------------------------------------------

    /** The body must show the wall's shape this long while the wall is near, to go through it. */
    const val WALL_HOLD_MS = 350L
    /** The wall is near (the shape counts) from this part of its way on. */
    const val WALL_NEAR = 0.7f

    /**
     * Ten walls at [level]: more shapes (arms out from level 3, squat from level 5) and faster walls
     * as the level grows. Two walls in a row never have the same shape.
     */
    fun wallRound(level: Int, random: Random): List<Wall> {
        val l = level.coerceIn(1, Brain.MAX_LEVEL)
        val poses = when {
            l <= 2 -> listOf(BOTH_UP, LEFT_UP, RIGHT_UP)
            l <= 4 -> listOf(BOTH_UP, LEFT_UP, RIGHT_UP, ARMS_OUT)
            else -> listOf(BOTH_UP, LEFT_UP, RIGHT_UP, ARMS_OUT, SQUAT)
        }
        val approach = 5_200L - (l - 1) * 320L
        var last = -1
        return List(Brain.QUESTIONS) {
            var pose = poses[random.nextInt(poses.size)]
            if (pose == last) pose = poses[(poses.indexOf(pose) + 1 + random.nextInt(poses.size - 1)) % poses.size]
            last = pose
            Wall(pose, approach)
        }
    }

    /** Whether a wall in [walls] needs the legs in the picture. */
    fun wallsNeedLegs(walls: List<Wall>): Boolean = walls.any { it.pose == SQUAT }
}

/**
 * A value that has to stay the same for a while before it counts: a raised hand held, a move done.
 * The model now and then misreads one picture; a different value for less than [flickerMs] does
 * not start the wait again, so a held hand is not lost to one bad picture.
 */
class Hold(private val holdMs: Long = Moves.HOLD_MS, private val flickerMs: Long = Moves.FLICKER_MS) {
    var value: Int = Int.MIN_VALUE
        private set
    private var since = 0L
    private var lastSame = 0L
    /** A different value seen lately, and since when: it takes over once it lasts [flickerMs]. */
    private var other = Int.MIN_VALUE
    private var otherSince = 0L

    /** Feeds what is seen at [timeMs]; true once the same [seen] has lasted [holdMs]. */
    fun feed(seen: Int, timeMs: Long): Boolean {
        if (seen == value) {
            lastSame = timeMs
            other = Int.MIN_VALUE
        } else {
            if (seen != other) {
                other = seen
                otherSince = timeMs
            }
            if (value == Int.MIN_VALUE || timeMs - lastSame >= flickerMs) {
                value = seen
                since = otherSince
                lastSame = timeMs
                other = Int.MIN_VALUE
            }
        }
        return seen == value && timeMs - since >= holdMs
    }

    fun reset() {
        value = Int.MIN_VALUE
        other = Int.MIN_VALUE
    }
}
