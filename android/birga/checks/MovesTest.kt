// Checks of Harakatli oʻyinlar (Moves.kt has no Android in it):
//   kotlinc app/src/main/java/uz/famillyapp/L.kt app/src/main/java/uz/famillyapp/health/PoseRules.kt \
//     app/src/main/java/uz/famillyapp/child/Brain.kt app/src/main/java/uz/famillyapp/child/Moves.kt checks/MovesTest.kt -d out
//   kotlin -cp out MovesTestKt
import uz.famillyapp.child.*
import uz.famillyapp.health.Joint
import uz.famillyapp.health.Joints
import uz.famillyapp.health.PoseFrame
import kotlin.random.Random

var failed = 0
fun check(name: String, ok: Boolean) { if (!ok) { failed++; println("FAIL: $name") } else println("ok: $name") }

/**
 * A child facing the front camera in a 480 x 640 picture that is not mirrored: their left shoulder
 * is on the picture's right. Hands hang down unless [lw] or [rw] says where they are.
 */
fun body(lw: Pair<Float, Float> = 295f to 320f, rw: Pair<Float, Float> = 185f to 320f, hipY: Float = 340f, noLegs: Boolean = false): PoseFrame {
    val j = HashMap<Int, Joint>()
    fun put(type: Int, x: Float, y: Float) { j[type] = Joint(x, y, 0.95f) }
    put(Joints.NOSE, 240f, 150f)
    put(Joints.LEFT_SHOULDER, 280f, 200f)
    put(Joints.RIGHT_SHOULDER, 200f, 200f)
    put(Joints.LEFT_ELBOW, 290f, 260f)
    put(Joints.RIGHT_ELBOW, 190f, 260f)
    put(Joints.LEFT_WRIST, lw.first, lw.second)
    put(Joints.RIGHT_WRIST, rw.first, rw.second)
    if (!noLegs) {
        put(Joints.LEFT_HIP, 265f, hipY)
        put(Joints.RIGHT_HIP, 215f, hipY)
        put(Joints.LEFT_KNEE, 270f, 450f)
        put(Joints.RIGHT_KNEE, 210f, 450f)
        put(Joints.LEFT_ANKLE, 270f, 560f)
        put(Joints.RIGHT_ANKLE, 210f, 560f)
    }
    return PoseFrame(480, 640, j)
}

fun main() {
    // --- Reading the body ---
    val standing = body()
    val leftUp = body(lw = 290f to 80f)
    val rightUp = body(rw = 190f to 80f)
    val bothUp = body(lw = 290f to 80f, rw = 190f to 80f)
    val armsOut = body(lw = 380f to 205f, rw = 100f to 205f)
    val squat = body(hipY = 430f)
    val nobody = PoseFrame(480, 640, emptyMap())

    check("standing is still", Moves.still(standing))
    check("standing matches no move", listOf(Moves.BOTH_UP, Moves.LEFT_UP, Moves.RIGHT_UP, Moves.ARMS_OUT, Moves.SQUAT).none { Moves.matches(it, standing) })
    check("the child's own left hand", Moves.matches(Moves.LEFT_UP, leftUp) && !Moves.matches(Moves.RIGHT_UP, leftUp) && !Moves.matches(Moves.BOTH_UP, leftUp))
    check("the child's own right hand", Moves.matches(Moves.RIGHT_UP, rightUp) && !Moves.matches(Moves.LEFT_UP, rightUp))
    check("both hands up is not one hand", Moves.matches(Moves.BOTH_UP, bothUp) && !Moves.matches(Moves.LEFT_UP, bothUp) && !Moves.matches(Moves.RIGHT_UP, bothUp))
    check("arms out to the sides", Moves.matches(Moves.ARMS_OUT, armsOut) && !Moves.matches(Moves.BOTH_UP, armsOut) && !Moves.still(armsOut))
    check("one arm out is not arms out", !Moves.matches(Moves.ARMS_OUT, body(lw = 380f to 205f)))
    check("a hand at the chest is not up", !Moves.matches(Moves.LEFT_UP, body(lw = 285f to 190f)))
    check("squatting", Moves.squatting(squat) && Moves.matches(Moves.SQUAT, squat) && !Moves.squatting(standing) && !Moves.still(squat))
    check("no legs: no squat", !Moves.squatting(body(noLegs = true)))
    check("nobody: nothing", !Moves.still(nobody) && !Moves.matches(Moves.LEFT_UP, nobody) && Moves.raisedSide(nobody, true) == Moves.NONE)
    check("upper body seen", Moves.upperBodySeen(body(noLegs = true)) && !Moves.upperBodySeen(nobody))

    // The left hand is on the picture's right; the front camera shows the picture mirrored, so the
    // child sees it on the screen's left, as in a mirror.
    check("left hand, mirrored: screen left", Moves.raisedSide(leftUp, mirror = true) == Moves.LEFT)
    check("right hand, mirrored: screen right", Moves.raisedSide(rightUp, mirror = true) == Moves.RIGHT)
    check("not mirrored: the other way", Moves.raisedSide(leftUp, mirror = false) == Moves.RIGHT)
    check("both hands or none: no side", Moves.raisedSide(bothUp, true) == Moves.NONE && Moves.raisedSide(standing, true) == Moves.NONE)

    // --- Holding ---
    val hold = Hold(600L)
    check("a flash does not count", !hold.feed(Moves.LEFT, 1_000L) && !hold.feed(Moves.LEFT, 1_400L))
    check("held long enough counts", hold.feed(Moves.LEFT, 1_600L))
    check("a change starts again", !hold.feed(Moves.RIGHT, 1_700L) && !hold.feed(Moves.RIGHT, 2_200L) && hold.feed(Moves.RIGHT, 2_300L))
    hold.reset()
    check("reset forgets", !hold.feed(Moves.RIGHT, 2_400L))

    // --- The questions ---
    for (level in 1..10) {
        val sides = Moves.sideRound(level, Random(level))
        check("level $level: ten sums, five answers each side", sides.size == 10 && sides.count { it.answerLeft } == 5)
        check("level $level: two different answers", sides.all { it.left != it.right && !it.prompt.endsWith("?") })
        val spoken = Moves.spokenRound(level, Random(level + 20))
        check("level $level: ten spoken sums", spoken.size == 10 && spoken.all { it.answer >= 0 && it.prompt.isNotEmpty() })
        val commands = Moves.commands(level, Random(level + 40))
        check("level $level: ten moves, never the same twice in a row", commands.size == 10 && commands.zipWithNext().none { (a, b) -> a.pose == b.pose })
        check("level $level: no trick first", !commands[0].trick)
        val tricks = commands.count { it.trick }
        check("level $level: tricks from level 4", if (level <= 3) tricks == 0 else tricks in 2..3)
        check("level $level: squats from level 5 only", level >= 5 || commands.none { it.pose == Moves.SQUAT })
        check("level $level: time shrinks", commands.all { it.seconds == (if (level <= 3) 6 else if (level <= 6) 5 else if (level <= 8) 4 else 3) })
    }
    check("not too fast: two seconds a move", Brain.shortest(Brain.HANDS, 10) == 20 && Brain.shortest(Brain.VOICE, 10) == 20 && Brain.shortest(Brain.COUNT, 10) == 10)
    check("every game the server knows", Brain.ALL.size == 9 && Brain.ALL.all { it.length <= 8 } && Brain.ALL.toSet().size == 9)

    // --- Hearing a number ---
    val heard = mapOf(
        "12" to 12, "javob 25" to 25, "o'n bir" to 11, "oʻn ikki" to 12, "to‘rt" to 4, "yigirma besh" to 25,
        "toqson toʻqqiz" to 99, "yuz o'n" to 110, "bir yuz besh" to 105, "beshta" to 5, "nol" to 0,
        "двадцать пять" to 25, "сорок два" to 42, "сто двадцать" to 120, "одиннадцать" to 11, "это семь" to 7,
        "twenty-five" to 25, "one hundred and five" to 105, "Seventy Two" to 72, "it is eight" to 8,
    )
    for ((said, value) in heard) check("heard \"$said\"", Moves.number(said) == value)
    check("no number", Moves.number("bilmayman") == null && Moves.number("") == null)
    check("a second guess with the answer", Moves.heard(listOf("o'n bir", "11"), 11) == 11 && Moves.heard(listOf("bilmadim", "oltmish"), 11) == 60)
    check("nothing heard", Moves.heard(listOf("salom"), 5) == null)

    // --- Saying a sum ---
    check("said in Uzbek", Moves.spoken("7 + 5", "uz") == "7 plyus 5 necha boʻladi?")
    check("said in Russian", Moves.spoken("6 × 4 − 3", "ru") == "Сколько будет 6 умножить на 4 минус 3?")
    check("said in English", Moves.spoken("42 : 6", "en") == "What is 42 divided by 6?")

    if (failed > 0) {
        println("$failed check(s) failed")
        kotlin.system.exitProcess(1)
    }
    println("All Moves checks passed")
}
