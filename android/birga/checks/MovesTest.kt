// Checks of Harakatli oʻyinlar (Moves.kt has no Android in it):
//   kotlinc app/src/main/java/uz/famillyapp/L.kt app/src/main/java/uz/famillyapp/health/PoseRules.kt \
//     app/src/main/java/uz/famillyapp/child/Brain.kt app/src/main/java/uz/famillyapp/child/Moves.kt app/src/main/java/uz/famillyapp/child/Runner.kt checks/MovesTest.kt -d out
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
    check("every game the server knows", Brain.ALL.size == 21 && Brain.ALL.all { it.length <= 8 } && Brain.ALL.toSet().size == 21)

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

    // --- Yoʻlak poygasi ---
    fun moved(frame: PoseFrame, dx: Float, dy: Float): PoseFrame =
        PoseFrame(frame.width, frame.height, Joints.ALL.toList().mapNotNull { t -> frame.seen(t)?.let { t to Joint(it.x + dx, it.y + dy, 0.95f) } }.toMap())
    val stand = body()
    val start = Runner.stance(stand)!!
    check("runner: stands in the middle", Runner.lane(stand, start, true) == 1)
    check("runner: a step to the child's left is the left lane on the mirrored screen", Runner.lane(moved(stand, 70f, 0f), start, true) == 0)
    check("runner: a step to the right is the right lane", Runner.lane(moved(stand, -70f, 0f), start, true) == 2)
    check("runner: unmirrored, the lanes swap", Runner.lane(moved(stand, 70f, 0f), start, false) == 2)
    check("runner: a small sway stays in the lane", Runner.lane(moved(stand, 30f, 0f), start, true) == 1)
    check("runner: up in the air is a jump", Runner.jumping(moved(stand, 0f, -30f), start) && !Runner.jumping(stand, start))
    check("runner: a crouch", Runner.ducking(moved(stand, 0f, 50f), start) && Runner.ducking(body(hipY = 430f), start) && !Runner.ducking(stand, start))
    check("runner: a crouch is not a jump", !Runner.jumping(moved(stand, 0f, 50f), start))
    check("runner: following a drift", Runner.follow(start, moved(stand, 0f, 6f)).shoulderY > start.shoulderY && Runner.follow(start, moved(stand, 0f, -30f)) == start)
    for (level in 1..10) {
        val course = Runner.course(level, Random(level.toLong()))
        check("runner $level: ${Brain.OBSTACLES} obstacles", course.size == Brain.OBSTACLES)
        check("runner $level: at least 2.2 s apart", course.zipWithNext().all { (a, b) -> b.at - a.at >= 2_200L })
        check("runner $level: a crate leaves a free lane", course.all { it.kind != Runner.CRATE || it.lanes.size in 1..2 })
        check("runner $level: fences from level 3, bars from 5", course.all { (it.kind != Runner.FENCE || level >= 3) && (it.kind != Runner.BAR || level >= 5) })
        check("runner $level: long enough to count", Runner.endMs(course) / 1000 >= Brain.shortest(Brain.RUNNER, Brain.OBSTACLES))
    }
    val crate = Obstacle(10_000L, Runner.CRATE, setOf(1))
    val fence = Obstacle(10_000L, Runner.FENCE, setOf(0, 1, 2))
    val bar = Obstacle(10_000L, Runner.BAR, setOf(0, 1, 2))
    check("runner: a crate is passed in another lane", Runner.cleared(crate, 0, -1, -1) && !Runner.cleared(crate, 1, -1, -1))
    check("runner: a fence needs a jump near it", Runner.cleared(fence, 1, 9_700L, -1) && !Runner.cleared(fence, 1, 8_000L, -1) && !Runner.cleared(fence, 1, -1, 9_900L))
    check("runner: a bar needs a crouch near it", Runner.cleared(bar, 1, -1, 10_200L) && !Runner.cleared(bar, 1, 10_000L, -1))
    check("runner: judged after the chance is over", Runner.judgeAt(fence) > fence.at && Runner.judgeAt(crate) == crate.at)

    // --- Toʻxta-yur ---
    for (level in 1..10) {
        val calls = Moves.freezeRound(level, Random(level.toLong()))
        check("freeze $level: ten calls, the first one to move", calls.size == 10 && calls[0].go)
        check("freeze $level: both kinds", calls.any { it.go } && calls.any { !it.go })
        check("freeze $level: no repeats before level 4", level >= 4 || calls.zipWithNext().all { (a, b) -> a.go != b.go })
        check("freeze $level: time to answer", calls.all { it.seconds * 1000L > (if (it.go) Moves.MOVE_MS else it.graceMs + it.holdMs) })
    }
    val go = FreezeJudge(FreezeCall(true, 1_000L, 2_000L))
    var said = 0
    repeat(10) { said = go.feed(1.2f, 100L) }
    check("freeze: moving for a while answers Yur", said == 0 && go.feed(1.2f, 600L) == 1)
    val stop = FreezeJudge(FreezeCall(false, 1_000L, 2_000L))
    check("freeze: moving while stopping is allowed", stop.feed(1.5f, 900L) == 0)
    check("freeze: still after that", stop.feed(0.1f, 1_000L) == 0 && stop.feed(0.2f, 1_200L) == 1)
    val caught = FreezeJudge(FreezeCall(false, 800L, 2_000L))
    check("freeze: moving after the stop is wrong", caught.feed(0.1f, 900L) == 0 && caught.feed(0.9f, 300L) == -1)
    check("freeze: speed of a still body is 0", Moves.speed(stand, stand, 100L) == 0f)
    check("freeze: speed of a body moving", (Moves.speed(stand, moved(stand, 8f, 0f), 100L) ?: 0f) >= Moves.MOVING)
    check("freeze: no shoulders, no speed", Moves.speed(stand, PoseFrame(480, 640, emptyMap()), 100L) == null)

    // --- Steadier reading: a hand the model loses for a frame, an arm seen only to the elbow ---
    val steady = Hold(600L)
    steady.feed(Moves.LEFT, 0L)
    steady.feed(Moves.LEFT, 300L)
    check("one wrong frame does not start the hold again", !steady.feed(Moves.NONE, 350L) && steady.feed(Moves.LEFT, 400L).not() && steady.feed(Moves.LEFT, 600L))
    val elbowUp = HashMap(body().joints).apply {
        remove(Joints.LEFT_WRIST)
        put(Joints.LEFT_ELBOW, Joint(300f, 160f, 0.95f))
    }.let { PoseFrame(480, 640, it) }
    check("a hand above the picture: the elbow up says the hand is up", Moves.matches(Moves.LEFT_UP, elbowUp) && Moves.raisedSide(elbowUp, true) == Moves.LEFT)
    val elbowDown = HashMap(body().joints).apply { remove(Joints.LEFT_WRIST) }.let { PoseFrame(480, 640, it) }
    check("an elbow down is not a hand up", !Moves.matches(Moves.LEFT_UP, elbowDown) && Moves.raisedSide(elbowDown, true) == Moves.NONE)

    // --- Pufaklarni yor ---
    for (level in 1..10) {
        val bubbles = Moves.bubbleRound(level, Random(level * 7L))
        check("bubbles $level: twenty", bubbles.size == Brain.ITEMS)
        check("bubbles $level: the first two are blue", bubbles[0].good && bubbles[1].good)
        check("bubbles $level: red ones only from level 4", (level >= 4) == bubbles.any { !it.good })
        check("bubbles $level: inside the reach", bubbles.all { it.x in 0f..1f && it.y in 0f..1f })
        check("bubbles $level: each stays up a while", bubbles.all { it.lifeMs in 1_000L..Moves.BUBBLE_GAP_MS * 2 })
        check("bubbles $level: a round lasts at least the server's shortest",
            Brain.ITEMS * Moves.BUBBLE_GAP_MS >= Brain.shortest(Brain.BUBBLES, Brain.ITEMS) * 1000L)
        check("bubbles $level: next one on the other side", bubbles.zipWithNext().all { (a, b) -> kotlin.math.abs(a.x - b.x) >= 0.15f })
    }
    check("bubbles: smaller as the level grows", Moves.bubbleRadius(1) > Moves.bubbleRadius(10) && Moves.bubbleRadius(10) > 0.2f)
    val stand2 = body()
    val spot = Moves.place(Bubble(0f, 0.5f, true, 3_000L), 1, stand2)
    check("bubbles: placed beside the body", spot != null && spot.first < 200f - 80f && spot.third > 30f)
    check("bubbles: nobody, no place", Moves.place(Bubble(0.5f, 0.5f, true, 3_000L), 1, PoseFrame(480, 640, emptyMap())) == null)
    check("bubbles: a hand on the bubble touches it", Moves.touches(295f, 320f, 20f, stand2) && Moves.touches(300f, 335f, 10f, stand2))
    check("bubbles: a bubble far away is not touched", !Moves.touches(60f, 60f, 20f, stand2))
    val finger = HashMap(stand2.joints).apply { put(Joints.LEFT_INDEX, Joint(380f, 100f, 0.9f)) }.let { PoseFrame(480, 640, it) }
    check("bubbles: the finger counts before the wrist", Moves.touches(380f, 100f, 15f, finger) && !Moves.touches(295f, 320f, 5f, finger))

    // --- Ninja chaqqonligi ---
    for (level in 1..10) {
        val flyers = Moves.ninjaRound(level, Random(level * 11L))
        check("ninja $level: twenty", flyers.size == Brain.ITEMS)
        check("ninja $level: the first two are stars", flyers[0].star && flyers[1].star)
        check("ninja $level: never three bombs in a row", flyers.windowed(3).none { w -> w.none { it.star } })
        check("ninja $level: falling bombs only from level 3", (level >= 3) || flyers.none { it.kind == Moves.DROP })
        check("ninja $level: a round lasts at least the server's shortest",
            Brain.ITEMS * Moves.flyerGap(level) >= Brain.shortest(Brain.NINJA, Brain.ITEMS) * 1000L)
    }
    check("ninja: more bombs as the level grows",
        Moves.ninjaRound(10, Random(3)).count { !it.star } > Moves.ninjaRound(1, Random(3)).count { !it.star })
    val ninja = body()
    val zones = Moves.bodyZones(ninja)
    check("ninja: the body has a head and a chest", zones != null && zones.size == 2)
    val swing = Flyer(Moves.SWING, true, 0, 3_000L)
    val headY = Moves.flyerY(swing, ninja)
    check("ninja: a swinging bomb comes at the head", headY != null && zones != null && Moves.bombHits(zones[0].first, headY, 10f, zones))
    check("ninja: a bomb far above misses", zones != null && !Moves.bombHits(zones[0].first, -500f, 10f, zones))
    check("ninja: a star at the top is above the head", (Moves.flyerY(Flyer(Moves.STAR, true, 0, 3_000L), ninja) ?: 9e9f) < (headY ?: 0f))
    check("ninja: nobody, no place", Moves.flyerY(swing, PoseFrame(480, 640, emptyMap())) == null && Moves.dropX(PoseFrame(480, 640, emptyMap())) == null)

    // --- Shakl devori ---
    for (level in 1..10) {
        val walls = Moves.wallRound(level, Random(level * 13L))
        check("wall $level: ten", walls.size == Brain.QUESTIONS)
        check("wall $level: never the same shape twice in a row", walls.zipWithNext().none { (a, b) -> a.pose == b.pose })
        check("wall $level: squat only from level 5", (level >= 5) || !Moves.wallsNeedLegs(walls))
        check("wall $level: time to take the shape", walls.all { it.approachMs >= 2_000L })
        check("wall $level: a round lasts at least the server's shortest",
            walls.sumOf { it.approachMs } >= Brain.shortest(Brain.WALL, Brain.QUESTIONS) * 1000L)
    }
    check("wall: faster as the level grows", Moves.wallRound(10, Random(1))[0].approachMs < Moves.wallRound(1, Random(1))[0].approachMs)

    if (failed > 0) {
        println("$failed check(s) failed")
        kotlin.system.exitProcess(1)
    }
    println("All Moves checks passed")
}
