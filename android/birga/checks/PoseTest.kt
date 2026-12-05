// Counting with the camera (health/PoseRules.kt), on made-up frames of the body's joints. Not part of the app:
//   kotlinc app/src/main/java/uz/famillyapp/health/PoseRules.kt checks/PoseTest.kt -d out && kotlin -cp out PoseTestKt

import uz.famillyapp.health.Joint
import uz.famillyapp.health.Joints
import uz.famillyapp.health.PoseCounter
import uz.famillyapp.health.PoseFrame
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

private var failures = 0

private fun check(what: String, ok: Boolean) {
    println((if (ok) "ok: " else "FAIL: ") + what)
    if (!ok) failures++
}

private const val FPS = 15
private const val STEP_MS = 1000L / FPS
private const val SURE = 0.95f
private const val HIDDEN = 0.2f

private class Feeder(code: String) {
    val counter = PoseCounter(code)
    var time = 0L

    fun feed(frame: PoseFrame) {
        counter.feed(frame, time)
        time += STEP_MS
    }
}

private fun rad(deg: Float) = Math.toRadians(deg.toDouble())

/**
 * Both sides with the same points; the side away from the camera barely seen. With [farPoints] the
 * far side is where those say (the model's guess at an arm behind the body), and with [depth] the
 * near side is that many pixels nearer the camera than the far one (z), as ML Kit reports it.
 */
private fun frame(
    points: Map<String, Pair<Float, Float>>, far: Float = HIDDEN, nearIsLeft: Boolean = true, noise: Random? = null, jitter: Float = 0f,
    farPoints: Map<String, Pair<Float, Float>>? = null, depth: Float = 0f,
): PoseFrame {
    val joints = HashMap<Int, Joint>()
    fun put(name: String, left: Int, right: Int) {
        val (x0, y0) = points[name] ?: return
        val x = x0 + (noise?.let { (it.nextFloat() - 0.5f) * 2 * jitter } ?: 0f)
        val y = y0 + (noise?.let { (it.nextFloat() - 0.5f) * 2 * jitter } ?: 0f)
        val (fx, fy) = farPoints?.get(name) ?: (x + 4 to y + 2)
        val near = Joint(x, y, SURE, -depth / 2)
        val away = Joint(fx, fy, far, depth / 2)
        joints[left] = if (nearIsLeft) near else away
        joints[right] = if (nearIsLeft) away else near
    }
    put("shoulder", Joints.LEFT_SHOULDER, Joints.RIGHT_SHOULDER)
    put("elbow", Joints.LEFT_ELBOW, Joints.RIGHT_ELBOW)
    put("wrist", Joints.LEFT_WRIST, Joints.RIGHT_WRIST)
    put("hip", Joints.LEFT_HIP, Joints.RIGHT_HIP)
    put("knee", Joints.LEFT_KNEE, Joints.RIGHT_KNEE)
    put("ankle", Joints.LEFT_ANKLE, Joints.RIGHT_ANKLE)
    points["nose"]?.let { joints[Joints.NOSE] = Joint(it.first, it.second, SURE) }
    return PoseFrame(640, 480, joints)
}

/** A push-up from the side, facing right: [elbow] the elbow angle, [sag] how far the hips drop below the line (pixels). */
private fun pushup(elbow: Float, sag: Float = 0f): Map<String, Pair<Float, Float>> {
    val arm = 70f
    val wx = 420f
    val wy = 400f
    val reach = 2 * arm * sin(rad(elbow / 2)).toFloat()
    val sx = wx
    val sy = wy - reach
    val ex = wx - arm * cos(rad(elbow / 2)).toFloat()
    val ey = wy - reach / 2
    val ax = 120f
    val ay = 392f
    val hx = sx + (ax - sx) * 0.45f
    val hy = sy + (ay - sy) * 0.45f + sag
    val kx = sx + (ax - sx) * 0.72f
    val ky = sy + (ay - sy) * 0.72f + sag / 2
    return mapOf("shoulder" to (sx to sy), "elbow" to (ex to ey), "wrist" to (wx to wy), "hip" to (hx to hy),
        "knee" to (kx to ky), "ankle" to (ax to ay), "nose" to (sx + 30 to sy - 10))
}

/** A squat from the side: [knee] the knee angle; [lean] how far the back leans from upright (degrees). */
private fun squat(knee: Float, lean: Float = 20f): Map<String, Pair<Float, Float>> {
    val ax = 320f
    val ay = 440f
    val kx = 340f
    val ky = 340f
    // The thigh leaves the knee turned [knee] degrees from the shin, backwards.
    val shin = Math.atan2((ay - ky).toDouble(), (ax - kx).toDouble())
    val thigh = shin + rad(knee)
    val hx = kx + 95f * cos(thigh).toFloat()
    val hy = ky + 95f * sin(thigh).toFloat()
    val sx = hx + 110f * sin(rad(lean)).toFloat()
    val sy = hy - 110f * cos(rad(lean)).toFloat()
    return mapOf("shoulder" to (sx to sy), "elbow" to (sx + 40 to sy + 5), "wrist" to (sx + 80 to sy + 5), "hip" to (hx to hy),
        "knee" to (kx to ky), "ankle" to (ax to ay), "nose" to (sx + 10 to sy - 40))
}

/**
 * A squat seen from the front (the child faces the phone): [drop] 0 standing to 1 with the hips at
 * knee level; [out] how far the knees move outwards at the bottom (pixels). Both legs clearly seen.
 */
private fun frontSquat(drop: Float, out: Float = 0f): PoseFrame {
    val j = HashMap<Int, Joint>()
    val ankleY = 440f
    val kneeY = ankleY - 110f
    val hipY = kneeY - 110f * (1f - drop)
    val shoulderY = hipY - 120f
    fun both(left: Int, right: Int, half: Float, y: Float) {
        j[left] = Joint(320f + half, y, SURE)
        j[right] = Joint(320f - half, y, SURE)
    }
    both(Joints.LEFT_SHOULDER, Joints.RIGHT_SHOULDER, 44f, shoulderY)
    both(Joints.LEFT_ELBOW, Joints.RIGHT_ELBOW, 54f, shoulderY + 68f)
    both(Joints.LEFT_WRIST, Joints.RIGHT_WRIST, 54f, shoulderY + 126f)
    both(Joints.LEFT_HIP, Joints.RIGHT_HIP, 24f, hipY)
    both(Joints.LEFT_KNEE, Joints.RIGHT_KNEE, 26f + out * drop, kneeY)
    both(Joints.LEFT_ANKLE, Joints.RIGHT_ANKLE, 26f, ankleY)
    j[Joints.NOSE] = Joint(320f, shoulderY - 60f, SURE)
    return PoseFrame(480, 640, j)
}

/** A jumping jack from the front: [arms] 0 down to 1 up, [legs] 0 together to 1 apart. */
private fun jack(arms: Float, legs: Float): PoseFrame {
    fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t
    val j = HashMap<Int, Joint>()
    j[Joints.LEFT_SHOULDER] = Joint(270f, 200f, SURE)
    j[Joints.RIGHT_SHOULDER] = Joint(330f, 200f, SURE)
    j[Joints.LEFT_WRIST] = Joint(lerp(255f, 230f, arms), lerp(300f, 110f, arms), SURE)
    j[Joints.RIGHT_WRIST] = Joint(lerp(345f, 370f, arms), lerp(300f, 110f, arms), SURE)
    j[Joints.LEFT_ANKLE] = Joint(lerp(285f, 220f, legs), 420f, SURE)
    j[Joints.RIGHT_ANKLE] = Joint(lerp(315f, 380f, legs), 420f, SURE)
    j[Joints.NOSE] = Joint(300f, 150f, SURE)
    return PoseFrame(640, 480, j)
}

/** A pull-up from the front: [up] 0 hanging with straight arms to 1 with the chin over the bar. */
private fun pullup(up: Float): Map<String, Pair<Float, Float>> {
    fun lerp(a: Float, b: Float) = a + (b - a) * up
    return mapOf("wrist" to (270f to 100f), "shoulder" to (280f to lerp(240f, 130f)), "elbow" to (lerp(276f, 236f) to lerp(170f, 130f)),
        "hip" to (288f to lerp(370f, 260f)), "knee" to (288f to lerp(440f, 330f)), "ankle" to (288f to lerp(500f, 400f)),
        "nose" to (300f to lerp(230f, 82f)))
}

/** A plank from the side: [sag] hips below the line (positive) or above it (negative). */
private fun plank(sag: Float): Map<String, Pair<Float, Float>> {
    val sx = 420f
    val sy = 330f
    val ax = 120f
    val ay = 392f
    return mapOf("shoulder" to (sx to sy), "elbow" to (420f to 400f), "wrist" to (480f to 400f),
        "hip" to (sx + (ax - sx) * 0.45f to sy + (ay - sy) * 0.45f + sag), "knee" to (sx + (ax - sx) * 0.72f to sy + (ay - sy) * 0.72f + sag / 2),
        "ankle" to (ax to ay), "nose" to (450f to 320f))
}

/** [reps] moves from [top] down to [bottom] and back, 1.2 s each, after a second still at the top. */
private fun bends(feeder: Feeder, reps: Int, top: Float, bottom: Float, make: (Float) -> PoseFrame) {
    repeat(FPS) { feeder.feed(make(top)) }
    val frames = (1.2 * FPS).toInt()
    repeat(reps) {
        for (i in 0..frames) {
            val t = i / frames.toFloat()
            val wave = (1 - cos(2 * Math.PI * t).toFloat()) / 2 // 0 → 1 → 0
            feeder.feed(make(top + (bottom - top) * wave))
        }
    }
    repeat(FPS) { feeder.feed(make(top)) }
}

fun main() {
    // --- Push-ups ---
    val push = Feeder("pushup")
    bends(push, 10, 175f, 70f) { frame(pushup(it)) }
    check("10 push-ups count 10", push.counter.count == 10)
    check("a good set leaves no tip", push.counter.tip.isEmpty())

    val shallow = Feeder("pushup")
    bends(shallow, 5, 175f, 115f) { frame(pushup(it)) }
    check("push-ups only half way down do not count", shallow.counter.count == 0)
    check("... and say go lower", shallow.counter.tip.startsWith("Pastroq"))

    val sag = Feeder("pushup")
    bends(sag, 6, 175f, 70f) { frame(pushup(it, sag = 45f)) }
    check("push-ups with the hips hanging down do not count", sag.counter.count == 0)
    check("... and say keep the back straight", sag.counter.tip.contains("osiltirmang"))

    val standing = Feeder("pushup")
    bends(standing, 5, 175f, 80f) { frame(squat(it)) }
    check("standing up the push-up counts nothing", standing.counter.count == 0)
    check("... and asks for the side view", standing.counter.tip.contains("yon tomondan"))

    val noisy = Feeder("pushup")
    val random = Random(7)
    bends(noisy, 10, 175f, 70f) { frame(pushup(it), noise = random, jitter = 5f) }
    check("10 push-ups with jittery joints still count 10", noisy.counter.count == 10)

    val right = Feeder("pushup")
    bends(right, 8, 175f, 70f) { frame(pushup(it), nearIsLeft = false) }
    check("push-ups seen from the other side count too", right.counter.count == 8)

    // As ML Kit really answers from the side: the arm behind the body is "in the picture" just as
    // surely (its guess stays straight), only its depth tells it is the far one.
    val behind = Feeder("pushup")
    bends(behind, 10, 175f, 70f) { frame(pushup(it), far = SURE, nearIsLeft = false, farPoints = pushup(172f), depth = 60f) }
    check("push-ups count 10 when the hidden arm is reported as surely as the near one", behind.counter.count == 10)

    // The model misplaces the hips in two frames of every push-up: still good push-ups.
    val blips = Feeder("pushup")
    var blip = 0
    bends(blips, 10, 175f, 70f) { frame(pushup(it, sag = if (blip++ % 10 < 2) 45f else 0f)) }
    check("10 push-ups with two bad frames each still count 10", blips.counter.count == 10)

    // --- Squats ---
    val sq = Feeder("squat")
    bends(sq, 15, 178f, 80f) { frame(squat(it)) }
    check("15 squats count 15", sq.counter.count == 15)

    val half = Feeder("squat")
    bends(half, 5, 178f, 125f) { frame(squat(it)) }
    check("half squats do not count", half.counter.count == 0)
    check("... and say go deeper", half.counter.tip.startsWith("Chuqurroq"))

    val lean = Feeder("squat")
    bends(lean, 5, 178f, 80f) { frame(squat(it, lean = if (it < 140f) 75f else 20f)) }
    check("squats bent far forward do not count", lean.counter.count == 0)
    check("... and say keep the chest up", lean.counter.tip.contains("tik tuting"))

    val sideZ = Feeder("squat")
    bends(sideZ, 8, 178f, 80f) { frame(squat(it), far = SURE, depth = 50f) }
    check("squats from the side with both legs reported count 8", sideZ.counter.count == 8)

    // Facing the phone, as children do to see the count.
    val front = Feeder("squat")
    bends(front, 10, 0f, 1f) { frontSquat(it) }
    check("10 squats facing the phone count 10 (knees straight ahead)", front.counter.count == 10)

    val frontOut = Feeder("squat")
    bends(frontOut, 10, 0f, 1f) { frontSquat(it, out = 18f) }
    check("10 squats facing the phone count 10 (knees out)", frontOut.counter.count == 10)

    val frontNear = Feeder("squat")
    bends(frontNear, 10, 0f, 0.8f) { frontSquat(it) }
    check("10 squats facing the phone, hips nearly at knee level, count 10", frontNear.counter.count == 10)

    val frontHalf = Feeder("squat")
    bends(frontHalf, 5, 0f, 0.45f) { frontSquat(it) }
    check("half squats facing the phone do not count", frontHalf.counter.count == 0)
    check("... and say go deeper", frontHalf.counter.tip.startsWith("Chuqurroq"))

    val frontNoisy = Feeder("squat")
    val shake = Random(11)
    bends(frontNoisy, 10, 0f, 1f) { d -> frontSquat(d).let { f -> PoseFrame(f.width, f.height, f.joints.mapValues { (_, p) -> Joint(p.x + (shake.nextFloat() - 0.5f) * 8f, p.y + (shake.nextFloat() - 0.5f) * 8f, p.likely) }) } }
    check("10 squats facing the phone with jittery joints count 10", frontNoisy.counter.count == 10)

    // --- Jumping jacks ---
    val jj = Feeder("jumping_jack")
    repeat(FPS) { jj.feed(jack(0f, 0f)) }
    repeat(20) {
        for (i in 0..9) {
            val t = i / 9f
            val wave = (1 - cos(2 * Math.PI * t).toFloat()) / 2
            jj.feed(jack(wave, wave))
        }
    }
    check("20 jumping jacks count 20", jj.counter.count == 20)

    val arms = Feeder("jumping_jack")
    repeat(5) {
        for (i in 0..9) {
            val wave = (1 - cos(2 * Math.PI * i / 9f).toFloat()) / 2
            arms.feed(jack(wave, 0f))
        }
    }
    check("arms alone are not a jumping jack", arms.counter.count == 0)
    check("... and say open the legs", arms.counter.tip.startsWith("Oyoqlarni"))

    // --- Pull-ups ---
    val pull = Feeder("pullup")
    bends(pull, 5, 0f, 1f) { frame(pullup(it)) }
    check("5 pull-ups count 5", pull.counter.count == 5)

    val jumpIn = Feeder("pullup")
    repeat(FPS) { jumpIn.feed(frame(pullup(1f))) } // starts at the top: jumped up to the bar
    check("starting at the top counts nothing", jumpIn.counter.count == 0)
    bends(jumpIn, 1, 0f, 1f) { frame(pullup(it)) }
    check("... the first real pull-up counts", jumpIn.counter.count == 1)

    val halfPull = Feeder("pullup")
    bends(halfPull, 3, 0f, 0.75f) { frame(pullup(it)) }
    check("pull-ups without the chin over the bar do not count", halfPull.counter.count == 0)
    check("... and say get the chin over", halfPull.counter.tip.startsWith("Iyagingiz"))

    // --- Plank ---
    val hold = Feeder("plank")
    repeat(30 * FPS) { hold.feed(frame(plank(0f))) }
    check("30 seconds of a straight plank are held (${hold.counter.heldMs} ms)", hold.counter.heldMs in 29_500L..30_100L)

    val hanging = Feeder("plank")
    repeat(10 * FPS) { hanging.feed(frame(plank(45f))) }
    check("a plank with the hips down is not held", hanging.counter.heldMs == 0L)
    check("... and says so", hanging.counter.tip.contains("osiltirmang"))

    val high = Feeder("plank")
    repeat(5 * FPS) { high.feed(frame(plank(-45f))) }
    check("a plank with the hips up says lower them", high.counter.tip.startsWith("Dumbani"))

    // --- Nobody in the picture ---
    val empty = Feeder("squat")
    repeat(3 * FPS) { empty.feed(PoseFrame(640, 480, emptyMap())) }
    check("an empty picture counts nothing and asks to step into it", empty.counter.count == 0 && !empty.counter.visible && empty.counter.tip.startsWith("Butun tanangiz"))

    println(if (failures == 0) "ALL OK" else "$failures FAILED")
    if (failures > 0) kotlin.system.exitProcess(1)
}
