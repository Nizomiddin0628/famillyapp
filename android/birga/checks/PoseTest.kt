// Counting with the camera (health/PoseRules.kt), on made-up frames of the body's joints. Not part of the app:
//   kotlinc app/src/main/java/uz/famillyapp/L.kt app/src/main/java/uz/famillyapp/health/PoseRules.kt checks/PoseTest.kt -d out && kotlin -cp out PoseTestKt

import uz.famillyapp.health.Joint
import uz.famillyapp.health.Joints
import uz.famillyapp.health.PoseCounter
import uz.famillyapp.health.PoseFrame
import uz.famillyapp.health.PoseSmoother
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

// --- 0.11: the new moves ---------------------------------------------------------------------------

/** Joints given by hand, all clearly seen (both sides named). */
private fun joints(vararg points: Pair<Int, Pair<Float, Float>>): PoseFrame =
    PoseFrame(640, 480, points.associate { (type, p) -> type to Joint(p.first, p.second, SURE) })

/**
 * A lunge from the side, facing right: [drop] 0 standing to 1 with the front thigh level. The front
 * leg is the left one, the back knee goes down towards the floor; [lean] the back's lean (degrees).
 */
private fun lunge(drop: Float, lean: Float = 5f): PoseFrame {
    val hx = 300f
    val hy = 220f + 110f * drop
    val front = rad(90f * drop)
    val fk = hx + 110f * sin(front).toFloat() to hy + 110f * cos(front).toFloat()
    val bk = hx - 40f * drop to hy + 110f - 10f * drop
    val sx = hx + 120f * sin(rad(lean)).toFloat()
    val sy = hy - 120f * cos(rad(lean)).toFloat()
    return PoseFrame(640, 480, mapOf(
        Joints.LEFT_SHOULDER to Joint(sx, sy, SURE, -30f), Joints.RIGHT_SHOULDER to Joint(sx - 4, sy + 2, SURE, 30f),
        Joints.LEFT_HIP to Joint(hx, hy, SURE, -30f), Joints.RIGHT_HIP to Joint(hx - 4, hy + 2, SURE, 30f),
        Joints.LEFT_KNEE to Joint(fk.first, fk.second, SURE), Joints.LEFT_ANKLE to Joint(fk.first, fk.second + 110f, SURE),
        Joints.RIGHT_KNEE to Joint(bk.first, bk.second, SURE), Joints.RIGHT_ANKLE to Joint(hx - 110f * drop - 10f, 440f, SURE),
        Joints.NOSE to Joint(sx + 10, sy - 40, SURE),
    ))
}

/** Facing the phone, [left] and [right] how far each knee is lifted: 0 down, 1 the thigh level. */
private fun knees(left: Float, right: Float, lift: Float = 0f, rightFoot: Float = 0f): PoseFrame {
    fun leg(x: Float, up: Float, foot: Float): Pair<Pair<Float, Float>, Pair<Float, Float>> {
        val a = rad(90f * up)
        val knee = x to 220f - lift + 110f * cos(a).toFloat()
        return knee to (x to knee.second + 110f - foot)
    }
    val (lk, la) = leg(340f, left, 0f)
    val (rk, ra) = leg(300f, right, rightFoot)
    return joints(
        Joints.LEFT_SHOULDER to (364f to 100f - lift), Joints.RIGHT_SHOULDER to (276f to 100f - lift),
        Joints.LEFT_WRIST to (370f to 210f - lift), Joints.RIGHT_WRIST to (270f to 210f - lift),
        Joints.LEFT_HIP to (340f to 220f - lift), Joints.RIGHT_HIP to (300f to 220f - lift),
        Joints.LEFT_KNEE to lk, Joints.LEFT_ANKLE to (la.first to if (left == 0f) 440f - lift else la.second),
        Joints.RIGHT_KNEE to rk, Joints.RIGHT_ANKLE to (ra.first to if (right == 0f) 440f - lift - rightFoot else ra.second),
        Joints.NOSE to (320f to 50f - lift),
    )
}

/** A sit-up from the side: [up] degrees the back has risen off the floor. */
private fun situp(up: Float): Map<String, Pair<Float, Float>> {
    val hx = 320f
    val hy = 410f
    val sx = hx - 120f * cos(rad(up)).toFloat()
    val sy = hy - 120f * sin(rad(up)).toFloat()
    return mapOf("shoulder" to (sx to sy), "elbow" to (sx + 20 to sy + 10), "wrist" to (sx + 40 to sy), "hip" to (hx to hy),
        "knee" to (390f to 340f), "ankle" to (450f to 410f), "nose" to (sx - 15 to sy - 10))
}

/** A glute bridge from the side: [up] 0 the hips on the floor, 1 in line with shoulders and knees. */
private fun bridge(up: Float): Map<String, Pair<Float, Float>> =
    mapOf("shoulder" to (180f to 410f), "elbow" to (230f to 412f), "wrist" to (280f to 414f), "hip" to (300f to 410f - 38f * up),
        "knee" to (400f to 340f), "ankle" to (440f to 410f), "nose" to (160f to 405f))

/** Touching the toes from the side: [bend] degrees the body leans forward from upright; knees bent by [knee] degrees. */
private fun toes(bend: Float, knee: Float = 0f): Map<String, Pair<Float, Float>> {
    val hx = 320f
    val hy = 250f
    val sx = hx + 120f * sin(rad(bend)).toFloat()
    val sy = hy - 120f * cos(rad(bend)).toFloat()
    val kx = 325f + 110f * sin(rad(knee)).toFloat()
    return mapOf("shoulder" to (sx to sy), "elbow" to (sx to sy + 75f), "wrist" to (sx to sy + 150f), "hip" to (hx to hy),
        "knee" to (kx to 360f), "ankle" to (330f to 470f), "nose" to (sx + 20 to sy))
}

private fun newMoves() {
    // --- Lunges ---
    val lu = Feeder("lunge")
    bends(lu, 10, 0f, 1f) { lunge(it) }
    check("10 lunges count 10", lu.counter.count == 10)
    check("... and leave no tip", lu.counter.tip.isEmpty())

    val luHalf = Feeder("lunge")
    bends(luHalf, 5, 0f, 0.6f) { lunge(it) }
    check("half lunges do not count", luHalf.counter.count == 0)
    check("... and say go deeper", luHalf.counter.tip.startsWith("Chuqurroq"))

    val luLean = Feeder("lunge")
    bends(luLean, 5, 0f, 1f) { lunge(it, lean = 15f + 50f * it) }
    check("lunges bent far forward do not count", luLean.counter.count == 0)
    check("... and say keep upright", luLean.counter.tip.contains("tik tuting"))

    // --- High knees: left, right, left... 0.5 s each ---
    val hk = Feeder("high_knees")
    repeat(FPS) { hk.feed(knees(0f, 0f)) }
    val each = FPS / 2
    repeat(20) { rep ->
        for (i in 0..each) {
            val wave = (1 - cos(2 * Math.PI * i / each).toFloat()) / 2
            hk.feed(if (rep % 2 == 0) knees(wave, 0f) else knees(0f, wave))
        }
    }
    check("20 knee lifts count 20 (${hk.counter.count})", hk.counter.count == 20)

    val hkLow = Feeder("high_knees")
    repeat(FPS) { hkLow.feed(knees(0f, 0f)) }
    repeat(6) { rep ->
        for (i in 0..each) {
            val wave = (1 - cos(2 * Math.PI * i / each).toFloat()) / 2 * 0.66f
            hkLow.feed(if (rep % 2 == 0) knees(wave, 0f) else knees(0f, wave))
        }
    }
    check("knees lifted only half way do not count", hkLow.counter.count == 0)
    check("... and say lift to the hips", hkLow.counter.tip.startsWith("Tizzani"))

    // --- Sit-ups ---
    val su = Feeder("situp")
    bends(su, 10, 0f, 75f) { frame(situp(it)) }
    check("10 sit-ups count 10", su.counter.count == 10)

    val suHalf = Feeder("situp")
    bends(suHalf, 5, 0f, 50f) { frame(situp(it)) }
    check("half sit-ups do not count", suHalf.counter.count == 0)
    check("... and say come up closer", suHalf.counter.tip.startsWith("Koʻkragingizni"))

    val suStand = Feeder("situp")
    bends(suStand, 5, 178f, 80f) { frame(squat(it)) }
    check("standing up the sit-up counts nothing", suStand.counter.count == 0)

    // --- Glute bridges ---
    val gb = Feeder("glute_bridge")
    bends(gb, 12, 0f, 1f) { frame(bridge(it)) }
    check("12 bridges count 12", gb.counter.count == 12)

    val gbHalf = Feeder("glute_bridge")
    bends(gbHalf, 5, 0f, 0.4f) { frame(bridge(it)) }
    check("hips raised only a little do not count", gbHalf.counter.count == 0)
    check("... and say raise them higher", gbHalf.counter.tip.startsWith("Tosni"))

    val gbStand = Feeder("glute_bridge")
    bends(gbStand, 5, 178f, 80f) { frame(squat(it)) }
    check("standing up the bridge counts nothing", gbStand.counter.count == 0)

    // --- Toe touches ---
    val tt = Feeder("toe_touch")
    bends(tt, 10, 0f, 120f) { frame(toes(it), depth = 50f) }
    check("10 toe touches count 10", tt.counter.count == 10)

    val ttHalf = Feeder("toe_touch")
    bends(ttHalf, 5, 0f, 85f) { frame(toes(it), depth = 50f) }
    check("bending only to the knees does not count", ttHalf.counter.count == 0)
    check("... and says bend lower", ttHalf.counter.tip.startsWith("Pastroq"))

    val ttKnees = Feeder("toe_touch")
    bends(ttKnees, 5, 0f, 120f) { frame(toes(it, knee = if (it > 60f) 45f else 0f), depth = 50f) }
    check("toe touches with the knees bent do not count", ttKnees.counter.count == 0)
    check("... and say keep the knees straight", ttKnees.counter.tip.startsWith("Tizzalarni"))

    // --- Jumping rope: 1.5 jumps a second, the feet 20 px (0.18 shin) off the floor ---
    val jr = Feeder("jump_rope")
    val shaky = Random(5)
    repeat(FPS) { jr.feed(knees(0f, 0f)) }
    repeat(30) {
        for (i in 0 until 10) {
            val wave = (1 - cos(2 * Math.PI * i / 10).toFloat()) / 2
            val f = knees(0f, 0f, lift = 20f * wave)
            jr.feed(PoseFrame(f.width, f.height, f.joints.mapValues { (_, p) -> Joint(p.x + (shaky.nextFloat() - 0.5f) * 3f, p.y + (shaky.nextFloat() - 0.5f) * 3f, p.likely) }))
        }
    }
    repeat(FPS) { jr.feed(knees(0f, 0f)) }
    check("30 rope jumps count 30 (${jr.counter.count})", jr.counter.count == 30)

    val still = Feeder("jump_rope")
    val calm = Random(9)
    repeat(10 * FPS) {
        val f = knees(0f, 0f)
        still.feed(PoseFrame(f.width, f.height, f.joints.mapValues { (_, p) -> Joint(p.x + (calm.nextFloat() - 0.5f) * 3f, p.y + (calm.nextFloat() - 0.5f) * 3f, p.likely) }))
    }
    check("standing still with jittery joints is no jump", still.counter.count == 0)

    // --- Wall sit and one leg: held ---
    val ws = Feeder("wall_sit")
    repeat(20 * FPS) { ws.feed(frontSquat(0.8f)) }
    check("20 seconds of a wall sit are held (${ws.counter.heldMs} ms)", ws.counter.heldMs in 19_000L..20_100L)

    val wsHigh = Feeder("wall_sit")
    repeat(5 * FPS) { wsHigh.feed(frontSquat(0.3f)) }
    check("sitting too high is not held", wsHigh.counter.heldMs == 0L)
    check("... and says go lower", wsHigh.counter.tip.startsWith("Sonlar"))

    val ol = Feeder("one_leg")
    repeat(15 * FPS) { ol.feed(knees(0f, 0.8f)) }
    check("15 seconds on one leg are held (${ol.counter.heldMs} ms)", ol.counter.heldMs in 14_000L..15_100L)

    val both = Feeder("one_leg")
    repeat(5 * FPS) { both.feed(knees(0f, 0f)) }
    check("both feet down is not held", both.counter.heldMs == 0L)
}

/** PoseSmoother: a still joint that jitters comes out steadier; a lost joint is kept a moment, then dropped. */
private fun smoothing() {
    val smoother = PoseSmoother()
    val rnd = kotlin.random.Random(3)
    var rawSpread = 0f
    var outSpread = 0f
    var t = 0L
    repeat(60) { i ->
        val x = 300f + (rnd.nextFloat() - 0.5f) * 12f
        val out = smoother.feed(PoseFrame(640, 480, mapOf(Joints.NOSE to Joint(x, 200f, SURE))), t)
        if (i >= 10) {
            rawSpread = maxOf(rawSpread, kotlin.math.abs(x - 300f))
            outSpread = maxOf(outSpread, kotlin.math.abs(out.seen(Joints.NOSE)!!.x - 300f))
        }
        t += 33L
    }
    check("smoothing: a still joint jitters less", outSpread < rawSpread * 0.7f)
    // A fast move is followed, not left behind.
    var moved = PoseFrame(640, 480, emptyMap())
    repeat(6) {
        moved = smoother.feed(PoseFrame(640, 480, mapOf(Joints.NOSE to Joint(450f, 200f, SURE))), t)
        t += 33L
    }
    check("smoothing: a big move is followed quickly", kotlin.math.abs(moved.seen(Joints.NOSE)!!.x - 450f) < 15f)
    val lost = smoother.feed(PoseFrame(640, 480, emptyMap()), t)
    check("smoothing: a joint lost for one picture is kept", lost.seen(Joints.NOSE) != null)
    val gone = smoother.feed(PoseFrame(640, 480, emptyMap()), t + PoseSmoother.CARRY_MS + 50L)
    check("smoothing: a joint lost for longer is dropped", gone.seen(Joints.NOSE) == null)
    val unsure = PoseSmoother()
    unsure.feed(PoseFrame(640, 480, mapOf(Joints.NOSE to Joint(100f, 100f, SURE))), 0L)
    val held = unsure.feed(PoseFrame(640, 480, mapOf(Joints.NOSE to Joint(400f, 400f, 0.1f))), 33L)
    check("smoothing: an unsure joint keeps its place", held.seen(Joints.NOSE)?.x == 100f || held.seen(Joints.NOSE) == null)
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

    newMoves()
    smoothing()

    println(if (failures == 0) "ALL OK" else "$failures FAILED")
    if (failures > 0) kotlin.system.exitProcess(1)
}
