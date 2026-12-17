package uz.famillyapp.health

import uz.famillyapp.tr

import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.hypot

/**
 * Counting with the camera: the body's joints in one picture, and the rules that turn a stream
 * of them into repetitions, seconds held and advice on the form. No Android and no ML Kit here:
 * lib/PoseKit.kt turns ML Kit's answer into a [PoseFrame], and checks/PoseTest.kt runs the rules
 * on made-up frames on the computer.
 */
object Joints {
    // The numbers of ML Kit's PoseLandmark, so a frame reads the same way in the logs.
    const val NOSE = 0
    const val LEFT_SHOULDER = 11
    const val RIGHT_SHOULDER = 12
    const val LEFT_ELBOW = 13
    const val RIGHT_ELBOW = 14
    const val LEFT_WRIST = 15
    const val RIGHT_WRIST = 16
    const val LEFT_HIP = 23
    const val RIGHT_HIP = 24
    const val LEFT_KNEE = 25
    const val RIGHT_KNEE = 26
    const val LEFT_ANKLE = 27
    const val RIGHT_ANKLE = 28
    /** The index fingers: where a hand reaches (Pufaklarni yor). Not drawn, not counted in [ALL]. */
    const val LEFT_INDEX = 19
    const val RIGHT_INDEX = 20

    val ALL = intArrayOf(
        NOSE, LEFT_SHOULDER, RIGHT_SHOULDER, LEFT_ELBOW, RIGHT_ELBOW, LEFT_WRIST, RIGHT_WRIST,
        LEFT_HIP, RIGHT_HIP, LEFT_KNEE, RIGHT_KNEE, LEFT_ANKLE, RIGHT_ANKLE,
    )

    /** The lines of the skeleton drawn over the picture. */
    val BONES = listOf(
        LEFT_SHOULDER to RIGHT_SHOULDER, LEFT_HIP to RIGHT_HIP,
        LEFT_SHOULDER to LEFT_HIP, RIGHT_SHOULDER to RIGHT_HIP,
        LEFT_SHOULDER to LEFT_ELBOW, LEFT_ELBOW to LEFT_WRIST,
        RIGHT_SHOULDER to RIGHT_ELBOW, RIGHT_ELBOW to RIGHT_WRIST,
        LEFT_HIP to LEFT_KNEE, LEFT_KNEE to LEFT_ANKLE,
        RIGHT_HIP to RIGHT_KNEE, RIGHT_KNEE to RIGHT_ANKLE,
    )
}

/**
 * One joint: where it is in the upright picture (y grows downwards) and how sure the model is that
 * it is inside the picture. [z] is the model's rough depth in the same pixels, from the middle of the
 * hips: negative is nearer the camera. [likely] does not say whether the body hides the joint (a far
 * arm seen from the side is "in the picture" too); [z] does.
 */
class Joint(val x: Float, val y: Float, val likely: Float, val z: Float = 0f)

/** The joints found in one picture, [width] x [height] after it was turned upright. */
class PoseFrame(val width: Int, val height: Int, val joints: Map<Int, Joint>) {
    /** A joint the model is fairly sure of, inside the picture; else null. */
    fun seen(type: Int): Joint? {
        val joint = joints[type] ?: return null
        if (joint.likely < MIN_LIKELY) return null
        if (joint.x < -0.05f * width || joint.x > 1.05f * width || joint.y < -0.05f * height || joint.y > 1.05f * height) return null
        return joint
    }

    companion object {
        const val MIN_LIKELY = 0.5f
    }
}

/**
 * Steadies the joints from picture to picture. The model finds each joint again in every picture,
 * and a joint that stands still jumps a few pixels each time; now and then one is lost for a
 * picture or two. Both make a raised hand look lowered for a moment, or a squat count twice.
 *
 * Each joint goes through a One Euro filter: smoothed hard while it barely moves (no jitter),
 * hardly at all while it moves fast (no lag in a quick move). A joint lost for less than
 * [CARRY_MS] stays where it was; a gap longer than [GAP_MS] between pictures starts afresh.
 */
class PoseSmoother(
    private val minCutoff: Float = 1.7f,
    private val beta: Float = 3f,
    private val dCutoff: Float = 1f,
) {
    private class Track(var x: Float, var y: Float, var z: Float, var dx: Float, var dy: Float, var likely: Float, var at: Long)

    private val tracks = HashMap<Int, Track>()
    private var lastAt = -1L

    fun reset() {
        tracks.clear()
        lastAt = -1L
    }

    /** The steadied joints of [frame], taken at [timeMs] (any clock that only goes forward). */
    fun feed(frame: PoseFrame, timeMs: Long): PoseFrame {
        if (lastAt >= 0L && timeMs - lastAt > GAP_MS) tracks.clear()
        val dt = if (lastAt < 0L) 0f else (timeMs - lastAt).coerceAtLeast(1L) / 1000f
        lastAt = timeMs
        val size = maxOf(frame.width, frame.height, 1).toFloat()
        val out = HashMap<Int, Joint>()
        for ((type, joint) in frame.joints) {
            val track = tracks[type]
            if (track == null || dt <= 0f) {
                tracks[type] = Track(joint.x, joint.y, joint.z, 0f, 0f, joint.likely, timeMs)
                out[type] = joint
                continue
            }
            // A joint the model is unsure of keeps its place; only its sureness moves.
            if (joint.likely >= MOVE_LIKELY) {
                val ad = alpha(dCutoff, dt)
                track.dx += ad * ((joint.x - track.x) / dt - track.dx)
                track.dy += ad * ((joint.y - track.y) / dt - track.dy)
                val speed = hypot(track.dx, track.dy) / size
                val a = alpha(minCutoff + beta * speed, dt)
                track.x += a * (joint.x - track.x)
                track.y += a * (joint.y - track.y)
                track.z += a * (joint.z - track.z)
                track.at = timeMs
            }
            track.likely += 0.5f * (joint.likely - track.likely)
            out[type] = Joint(track.x, track.y, track.likely, track.z)
        }
        for ((type, track) in tracks) {
            if (type !in out && timeMs - track.at <= CARRY_MS) out[type] = Joint(track.x, track.y, track.likely, track.z)
        }
        tracks.entries.removeAll { it.key !in out }
        return PoseFrame(frame.width, frame.height, out)
    }

    private fun alpha(cutoff: Float, dt: Float): Float {
        val tau = 1f / (2f * Math.PI.toFloat() * cutoff)
        return 1f / (1f + tau / dt)
    }

    companion object {
        const val CARRY_MS = 250L
        const val GAP_MS = 700L
        const val MOVE_LIKELY = 0.3f
    }
}

object Geometry {
    /** The angle at [b] between b→a and b→c, in degrees (180 = a straight line). */
    fun angle(a: Joint, b: Joint, c: Joint): Float {
        val ax = a.x - b.x
        val ay = a.y - b.y
        val cx = c.x - b.x
        val cy = c.y - b.y
        val lengths = hypot(ax, ay) * hypot(cx, cy)
        if (lengths < 1e-3f) return 180f
        val cos = ((ax * cx + ay * cy) / lengths).coerceIn(-1f, 1f)
        return Math.toDegrees(acos(cos).toDouble()).toFloat()
    }

    fun distance(a: Joint, b: Joint): Float = hypot(a.x - b.x, a.y - b.y)

    /** How far [p] is below (positive) or above (negative) the line through [a] and [b], at p's x. */
    fun belowLine(p: Joint, a: Joint, b: Joint): Float {
        val dx = b.x - a.x
        if (abs(dx) < 1e-3f) return 0f
        val lineY = a.y + (p.x - a.x) * (b.y - a.y) / dx
        return p.y - lineY
    }

    /** True when the line a→b is closer to lying flat than to standing up. */
    fun lying(a: Joint, b: Joint): Boolean = abs(a.x - b.x) > abs(a.y - b.y)
}

/**
 * One side of the body (the one the camera sees best), or null when neither is seen. [profile] is
 * true when the body is seen from the side: this side is clearly nearer the camera than the other.
 */
class Side(val shoulder: Joint, val elbow: Joint?, val wrist: Joint?, val hip: Joint?, val knee: Joint?, val ankle: Joint?, val profile: Boolean = false)

/**
 * The rules of one exercise. [feed] takes a frame and its time; it returns true when one more
 * repetition is counted. [count] is the repetitions so far, [heldMs] the time in a good plank,
 * [cue] what to do now and [tip] what to fix (empty when the form is good). [visible] is false
 * when too little of the body is in the picture to count.
 */
class PoseCounter(val code: String) {
    var count = 0
        private set
    var heldMs = 0L
        private set
    var visible = false
        private set
    var cue = tr("Kameraga koʻrining")
        private set
    var tip = ""
        private set

    /** The phase of the move: false = the start (up, open, hanging), true = the far end (down, closed, at the top). */
    private var deep = false
    private var started = false
    private var lastCountAt = -1_000_000L
    private var lastTime = -1L
    private var smooth = Float.NaN

    /** The best of the move since it last started: how deep it went (a squat's smallest knee angle, say). */
    private var best = Float.NaN
    private var badFrames = 0
    /** Frames since the current repetition began (at the top); bad form counts against this share. */
    private var repFrames = 0

    fun feed(frame: PoseFrame, timeMs: Long): Boolean {
        val gap = if (lastTime < 0) 0L else (timeMs - lastTime).coerceIn(0L, 500L)
        lastTime = timeMs
        repFrames++
        val counted = when (code) {
            "pushup" -> pushup(frame, timeMs)
            "squat" -> squat(frame, timeMs)
            "jumping_jack" -> jumpingJack(frame, timeMs)
            "pullup" -> pullup(frame, timeMs)
            "plank" -> {
                plank(frame, gap)
                false
            }
            "lunge" -> lunge(frame, timeMs)
            "high_knees" -> highKnees(frame, timeMs)
            "situp" -> situp(frame, timeMs)
            "glute_bridge" -> bridge(frame, timeMs)
            "toe_touch" -> toeTouch(frame, timeMs)
            "jump_rope" -> jumpRope(frame, timeMs)
            "wall_sit" -> {
                wallSit(frame, gap)
                false
            }
            "one_leg" -> {
                oneLeg(frame, gap)
                false
            }
            else -> false
        }
        return counted
    }

    // --- The exercises -------------------------------------------------------------------------

    private fun pushup(frame: PoseFrame, timeMs: Long): Boolean {
        val side = side(frame) ?: return unseen()
        val elbow = side.elbow ?: return unseen()
        val wrist = side.wrist ?: return unseen()
        val hip = side.hip ?: return unseen()
        val foot = side.ankle ?: side.knee ?: return unseen()
        visible = true
        if (!Geometry.lying(side.shoulder, foot)) {
            cue = tr("Yotib boshlang")
            tip = tr("Kamerani yoningizga qoʻying: tanangiz yon tomondan koʻrinsin.")
            return false
        }
        val angle = smoothed(Geometry.angle(side.shoulder, elbow, wrist))
        val body = Geometry.angle(side.shoulder, hip, foot)
        if (body < STRAIGHT_BODY) {
            badFrames++
            if (formBroken()) tip = if (Geometry.belowLine(hip, side.shoulder, foot) > 0) tr("Belingizni osiltirmang: tana toʻgʻri chiziq boʻlsin.") else tr("Dumbani koʻtarmang: tana toʻgʻri chiziq boʻlsin.")
        }
        return bend(angle, low = PUSHUP_DOWN, high = PUSHUP_UP, shallow = PUSHUP_SHALLOW, timeMs = timeMs, minGapMs = 500L,
            goDeep = tr("Pastga tushing"), goBack = tr("Yuqoriga chiqing"), tooShallow = tr("Pastroq tushing: tirsak toʻgʻri burchak boʻlsin."))
    }

    /**
     * A squat, seen from the front or from the side. The depth is how high the hips are above the
     * knees, in shin lengths: about 1 standing, 0 with the thighs level with the floor. Unlike the
     * knee's angle in the picture, this reads the same whichever way the person faces the phone
     * (children face it to see the count). Facing the phone both legs are measured, from the side
     * only the near one.
     */
    private fun squat(frame: PoseFrame, timeMs: Long): Boolean {
        val side = side(frame) ?: return unseen()
        val hip = side.hip ?: return unseen()
        side.knee ?: return unseen()
        side.ankle ?: return unseen()
        visible = true
        val rise = smoothed(rise(frame, side) ?: return unseen())
        // The back: how far the line hip→shoulder leans from standing up, in degrees. Only the side
        // view shows it; from the front a lean looks like a shorter body and is not judged.
        val lean = Math.toDegrees(kotlin.math.atan2(abs(side.shoulder.x - hip.x).toDouble(), abs(hip.y - side.shoulder.y).toDouble())).toFloat()
        if (rise < SQUAT_LEAN_FROM && lean > SQUAT_LEAN) {
            badFrames++
            if (formBroken()) tip = tr("Koʻkragingizni tik tuting: oldinga juda egilmang.")
        }
        return bend(rise, low = SQUAT_DOWN, high = SQUAT_UP, shallow = SQUAT_SHALLOW, timeMs = timeMs, minGapMs = 700L,
            goDeep = tr("Pastga oʻtiring"), goBack = tr("Turing"), tooShallow = tr("Chuqurroq oʻtiring: sonlaringiz yerga parallel boʻlsin."))
    }

    /** How high the hips are above the knees, in shin lengths; both legs averaged when facing the camera. */
    private fun rise(frame: PoseFrame, side: Side): Float? {
        fun leg(h: Int, k: Int, a: Int): Float? {
            val hip = frame.seen(h) ?: return null
            val knee = frame.seen(k) ?: return null
            val ankle = frame.seen(a) ?: return null
            val shin = Geometry.distance(knee, ankle)
            if (shin < 1f) return null
            return (knee.y - hip.y) / shin
        }
        if (side.profile) {
            val hip = side.hip ?: return null
            val knee = side.knee ?: return null
            val ankle = side.ankle ?: return null
            val shin = Geometry.distance(knee, ankle)
            return if (shin < 1f) null else (knee.y - hip.y) / shin
        }
        val legs = listOfNotNull(
            leg(Joints.LEFT_HIP, Joints.LEFT_KNEE, Joints.LEFT_ANKLE),
            leg(Joints.RIGHT_HIP, Joints.RIGHT_KNEE, Joints.RIGHT_ANKLE),
        )
        return if (legs.isEmpty()) null else legs.average().toFloat()
    }

    private fun jumpingJack(frame: PoseFrame, timeMs: Long): Boolean {
        val ls = frame.seen(Joints.LEFT_SHOULDER) ?: return unseen()
        val rs = frame.seen(Joints.RIGHT_SHOULDER) ?: return unseen()
        val lw = frame.seen(Joints.LEFT_WRIST) ?: return unseen()
        val rw = frame.seen(Joints.RIGHT_WRIST) ?: return unseen()
        val la = frame.seen(Joints.LEFT_ANKLE) ?: return unseen()
        val ra = frame.seen(Joints.RIGHT_ANKLE) ?: return unseen()
        visible = true
        val shoulders = Geometry.distance(ls, rs).coerceAtLeast(1f)
        val feet = Geometry.distance(la, ra) / shoulders
        val armsUp = lw.y < ls.y && rw.y < rs.y
        val armsDown = lw.y > ls.y + 0.3f * shoulders && rw.y > rs.y + 0.3f * shoulders
        val open = armsUp && feet > JACK_OPEN
        val closed = armsDown && feet < JACK_CLOSED
        if (!deep) {
            cue = tr("Sakrab oching")
            when {
                open -> {
                    deep = true
                    tip = ""
                }
                armsUp && feet <= JACK_OPEN -> tip = tr("Oyoqlarni ham keng oching.")
                feet > JACK_OPEN && !armsUp -> tip = tr("Qoʻllarni boshdan yuqoriga koʻtaring.")
            }
            return false
        }
        cue = tr("Yoping")
        if (closed && timeMs - lastCountAt >= 300L) {
            deep = false
            return counted(timeMs)
        }
        return false
    }

    private fun pullup(frame: PoseFrame, timeMs: Long): Boolean {
        val nose = frame.seen(Joints.NOSE) ?: return unseen()
        val side = side(frame) ?: return unseen()
        val elbow = side.elbow ?: return unseen()
        val wrist = side.wrist ?: return unseen()
        visible = true
        val angle = smoothed(Geometry.angle(side.shoulder, elbow, wrist))
        val chinOver = nose.y < wrist.y
        if (!started) {
            // The first count needs arms straight first: hanging, not jumping up to the bar.
            cue = tr("Qoʻllarni toʻgʻrilab osiling")
            if (angle > PULLUP_STRAIGHT) {
                started = true
                tip = ""
            }
            return false
        }
        if (!deep) {
            cue = tr("Tortiling")
            if (chinOver) {
                deep = true
                tip = ""
                return counted(timeMs)
            }
            if (!best.isNaN() && best < PULLUP_BENT && angle > PULLUP_STRAIGHT) {
                tip = tr("Iyagingiz turnikdan oshsin.")
                best = Float.NaN
            }
            best = if (best.isNaN()) angle else minOf(best, angle)
            return false
        }
        cue = tr("Sekin tushing")
        if (angle > PULLUP_STRAIGHT) {
            deep = false
            best = Float.NaN
        }
        return false
    }

    private fun plank(frame: PoseFrame, gapMs: Long) {
        val side = side(frame) ?: run {
            unseen()
            return
        }
        val hip = side.hip ?: run {
            unseen()
            return
        }
        val foot = side.ankle ?: side.knee ?: run {
            unseen()
            return
        }
        visible = true
        if (!Geometry.lying(side.shoulder, foot)) {
            cue = tr("Plankaga tushing")
            tip = tr("Kamerani yoningizga qoʻying: tanangiz yon tomondan koʻrinsin.")
            return
        }
        val body = Geometry.angle(side.shoulder, hip, foot)
        if (body >= STRAIGHT_BODY) {
            cue = tr("Ushlab turing")
            tip = ""
            heldMs += gapMs
        } else {
            cue = tr("Tanani toʻgʻrilang")
            tip = if (Geometry.belowLine(hip, side.shoulder, foot) > 0) tr("Belingizni osiltirmang.") else tr("Dumbani tushiring.")
        }
    }

    // --- 0.11: more moves ----------------------------------------------------------------------

    /**
     * A lunge, from the side or the front: the lower of the two legs' rise (hips over the knee, in
     * shin lengths, as for the squat) goes down when the front thigh is level with the floor. One
     * leg is enough, so a lunge to either side counts.
     */
    private fun lunge(frame: PoseFrame, timeMs: Long): Boolean {
        val legs = listOfNotNull(
            legRise(frame, Joints.LEFT_HIP, Joints.LEFT_KNEE, Joints.LEFT_ANKLE),
            legRise(frame, Joints.RIGHT_HIP, Joints.RIGHT_KNEE, Joints.RIGHT_ANKLE),
        )
        if (legs.isEmpty()) return unseen()
        visible = true
        val low = smoothed(legs.min())
        val side = side(frame)
        val hip = side?.hip
        if (side != null && hip != null && low < LUNGE_SHALLOW && lean(side.shoulder, hip) > LUNGE_LEAN) {
            badFrames++
            if (formBroken()) tip = tr("Gavdani tik tuting: oldinga egilmang.")
        }
        return bend(low, low = LUNGE_DOWN, high = LUNGE_UP, shallow = LUNGE_SHALLOW, timeMs = timeMs, minGapMs = 700L,
            goDeep = tr("Qadam tashlab pastga tushing"), goBack = tr("Turing"), tooShallow = tr("Chuqurroq tushing: oldingi son yerga parallel boʻlsin."))
    }

    private val kneeUp = BooleanArray(2)
    private val kneeBest = FloatArray(2) { Float.NaN }

    /** High knees: each knee that comes up to the hips counts once; the legs are followed one by one. */
    private fun highKnees(frame: PoseFrame, timeMs: Long): Boolean {
        val legs = listOf(
            legRise(frame, Joints.LEFT_HIP, Joints.LEFT_KNEE, Joints.LEFT_ANKLE),
            legRise(frame, Joints.RIGHT_HIP, Joints.RIGHT_KNEE, Joints.RIGHT_ANKLE),
        )
        if (legs.all { it == null }) return unseen()
        visible = true
        if (!started) {
            cue = tr("Toʻgʻri turing")
            if (legs.all { it == null || it > KNEE_DOWN }) started = true
            return false
        }
        cue = tr("Tizzalarni navbat bilan koʻtaring")
        var any = false
        for ((i, rise) in legs.withIndex()) {
            if (rise == null) continue
            if (kneeUp[i]) {
                if (rise > KNEE_DOWN) kneeUp[i] = false
                continue
            }
            when {
                rise < KNEE_UP -> {
                    kneeUp[i] = true
                    kneeBest[i] = Float.NaN
                    if (timeMs - lastCountAt >= 120L) {
                        tip = ""
                        any = counted(timeMs) || any
                    }
                }
                rise < KNEE_HALF -> kneeBest[i] = if (kneeBest[i].isNaN()) rise else minOf(kneeBest[i], rise)
                rise > KNEE_DOWN && !kneeBest[i].isNaN() -> {
                    tip = tr("Tizzani bel balandligigacha koʻtaring.")
                    kneeBest[i] = Float.NaN
                }
            }
        }
        return any
    }

    /** A sit-up from the side: the angle at the hips (shoulder, hip, knee) closes as the body comes up. */
    private fun situp(frame: PoseFrame, timeMs: Long): Boolean {
        val side = side(frame) ?: return unseen()
        val hip = side.hip ?: return unseen()
        val knee = side.knee ?: return unseen()
        visible = true
        if (!started && !Geometry.lying(side.shoulder, hip)) {
            cue = tr("Chalqancha yoting")
            tip = tr("Kamerani yoningizga qoʻying: tanangiz yon tomondan koʻrinsin.")
            return false
        }
        val angle = smoothed(Geometry.angle(side.shoulder, hip, knee))
        return bend(angle, low = SITUP_UP, high = SITUP_DOWN, shallow = SITUP_SHALLOW, timeMs = timeMs, minGapMs = 700L,
            goDeep = tr("Koʻtariling"), goBack = tr("Sekin yoting"), tooShallow = tr("Koʻkragingizni tizzangizga yaqinroq koʻtaring."))
    }

    /** A glute bridge from the side: up when shoulder, hip and knee make one line. */
    private fun bridge(frame: PoseFrame, timeMs: Long): Boolean {
        val side = side(frame) ?: return unseen()
        val hip = side.hip ?: return unseen()
        val knee = side.knee ?: return unseen()
        visible = true
        if (!Geometry.lying(side.shoulder, knee)) {
            cue = tr("Chalqancha yoting")
            tip = tr("Kamerani yoningizga qoʻying: tanangiz yon tomondan koʻrinsin.")
            return false
        }
        // How far the line shoulder–hip–knee is from straight: about 40 with the hips down, near 0 up.
        val off = smoothed(180f - Geometry.angle(side.shoulder, hip, knee))
        return bend(off, low = BRIDGE_UP, high = BRIDGE_DOWN, shallow = BRIDGE_SHALLOW, timeMs = timeMs, minGapMs = 700L,
            goDeep = tr("Tosni koʻtaring"), goBack = tr("Sekin tushiring"), tooShallow = tr("Tosni balandroq koʻtaring: yelka, tos va tizza bir chiziq boʻlsin."))
    }

    /**
     * Touching the toes: how far the hands are above the hips, in thigh lengths (about 0.5 with the
     * arms down, below -0.6 with the hands at the shins). Bent knees do not count (from the front they look
     * straighter than they are, so only a clear bend is seen there).
     */
    private fun toeTouch(frame: PoseFrame, timeMs: Long): Boolean {
        val hips = listOfNotNull(frame.seen(Joints.LEFT_HIP), frame.seen(Joints.RIGHT_HIP))
        val knees = listOfNotNull(frame.seen(Joints.LEFT_KNEE), frame.seen(Joints.RIGHT_KNEE))
        val wrists = listOfNotNull(frame.seen(Joints.LEFT_WRIST), frame.seen(Joints.RIGHT_WRIST))
        if (hips.isEmpty() || knees.isEmpty() || wrists.isEmpty()) return unseen()
        val hipY = hips.map { it.y }.average().toFloat()
        val thigh = knees.map { it.y }.average().toFloat() - hipY
        if (thigh < 1f) return unseen()
        visible = true
        val reach = smoothed(1f - (wrists.map { it.y }.average().toFloat() - hipY) / thigh)
        val side = side(frame)
        val legHip = side?.hip
        val legKnee = side?.knee
        val legAnkle = side?.ankle
        if (side != null && legHip != null && legKnee != null && legAnkle != null && reach < TOE_SHALLOW &&
            Geometry.angle(legHip, legKnee, legAnkle) < TOE_KNEE
        ) {
            badFrames++
            if (formBroken()) tip = tr("Tizzalarni bukmang: oyoqlar toʻgʻri tursin.")
        }
        return bend(reach, low = TOE_DOWN, high = TOE_UP, shallow = TOE_SHALLOW, timeMs = timeMs, minGapMs = 800L,
            goDeep = tr("Engashib oyoq uchiga tegining"), goBack = tr("Rostlaning"), tooShallow = tr("Pastroq engashing: qoʻllar oyoq uchiga yetsin."))
    }

    /** Where the feet stand on the floor (picture y), learnt from the frames: the lowest the ankles get. */
    private var floorY = Float.NaN

    /** Jumping rope from the front: one count each time both feet leave the floor and land again. */
    private fun jumpRope(frame: PoseFrame, timeMs: Long): Boolean {
        val pairs = listOf(Joints.LEFT_KNEE to Joints.LEFT_ANKLE, Joints.RIGHT_KNEE to Joints.RIGHT_ANKLE).mapNotNull { (k, a) ->
            val knee = frame.seen(k)
            val ankle = frame.seen(a)
            if (knee != null && ankle != null) knee to ankle else null
        }
        if (pairs.isEmpty()) return unseen()
        val shin = pairs.map { (knee, ankle) -> Geometry.distance(knee, ankle) }.average().toFloat()
        if (shin < 1f) return unseen()
        visible = true
        val y = pairs.map { it.second.y }.average().toFloat()
        // Down in the picture is a bigger y. The floor follows the person slowly if they step closer or away.
        floorY = if (floorY.isNaN() || y > floorY) y else floorY + (y - floorY) * FLOOR_DRIFT
        val lift = (floorY - y) / shin
        cue = tr("Sakrang")
        if (!deep) {
            if (lift > JUMP_UP) deep = true
            return false
        }
        if (lift < JUMP_DOWN) {
            deep = false
            if (timeMs - lastCountAt >= 200L) {
                tip = ""
                return counted(timeMs)
            }
        }
        return false
    }

    /** Sitting against a wall: held while the thighs are about level with the floor. */
    private fun wallSit(frame: PoseFrame, gapMs: Long) {
        val side = side(frame) ?: run {
            unseen()
            return
        }
        val rise = rise(frame, side) ?: run {
            unseen()
            return
        }
        visible = true
        if (smoothed(rise) < WALL_SIT) {
            cue = tr("Ushlab turing")
            tip = ""
            heldMs += gapMs
        } else {
            cue = tr("Pastroq oʻtiring")
            tip = tr("Sonlar yerga parallel boʻlsin: tizzalar toʻgʻri burchak.")
        }
    }

    /** Standing on one leg: held while one foot is well off the floor. */
    private fun oneLeg(frame: PoseFrame, gapMs: Long) {
        val lk = frame.seen(Joints.LEFT_KNEE)
        val la = frame.seen(Joints.LEFT_ANKLE)
        val rk = frame.seen(Joints.RIGHT_KNEE)
        val ra = frame.seen(Joints.RIGHT_ANKLE)
        if (lk == null || la == null || rk == null || ra == null) {
            unseen()
            return
        }
        val shin = (Geometry.distance(lk, la) + Geometry.distance(rk, ra)) / 2
        if (shin < 1f) {
            unseen()
            return
        }
        visible = true
        if (abs(la.y - ra.y) / shin > ONE_LEG_UP) {
            cue = tr("Ushlab turing")
            tip = ""
            heldMs += gapMs
        } else {
            cue = tr("Bir oyoqni koʻtaring")
            tip = tr("Tizzani bel balandligiga koʻtaring.")
        }
    }

    // --- Shared parts --------------------------------------------------------------------------

    /** How high one hip is above its knee, in shin lengths: about 1 standing, 0 with the thigh level. */
    private fun legRise(frame: PoseFrame, h: Int, k: Int, a: Int): Float? {
        val hip = frame.seen(h) ?: return null
        val knee = frame.seen(k) ?: return null
        val ankle = frame.seen(a) ?: return null
        val shin = Geometry.distance(knee, ankle)
        if (shin < 1f) return null
        return (knee.y - hip.y) / shin
    }

    /** How far the line hip→shoulder leans from upright, in degrees. */
    private fun lean(shoulder: Joint, hip: Joint): Float =
        Math.toDegrees(kotlin.math.atan2(abs(shoulder.x - hip.x).toDouble(), abs(hip.y - shoulder.y).toDouble())).toFloat()

    /**
     * A bending move (push-up, squat): [angle] (the elbow's angle; for the squat the hips' height
     * over the knees, any measure that gets smaller deeper) goes down below [low] and back up over
     * [high] for one count. A move that turns back between [shallow] and [low] is too shallow: no
     * count, a tip.
     */
    private fun bend(
        angle: Float, low: Float, high: Float, shallow: Float, timeMs: Long, minGapMs: Long,
        goDeep: String, goBack: String, tooShallow: String,
    ): Boolean {
        if (!started) {
            cue = goDeep
            if (angle > high) started = true
            return false
        }
        if (!deep) {
            cue = goDeep
            if (angle < low) {
                deep = true
                return false
            }
            if (angle < shallow) best = if (best.isNaN()) angle else minOf(best, angle)
            if (angle > high) {
                // At the top a new repetition begins: bad form before it does not count against it.
                if (!best.isNaN()) tip = tooShallow // went part of the way and came back up
                best = Float.NaN
                badFrames = 0
                repFrames = 0
            }
            return false
        }
        cue = goBack
        if (angle > high) {
            deep = false
            best = Float.NaN
            val clean = !formBroken()
            badFrames = 0
            repFrames = 0
            // A repetition with the form broken does not count: the tip says what to fix.
            if (!clean || timeMs - lastCountAt < minGapMs) return false
            tip = ""
            return counted(timeMs)
        }
        return false
    }

    /**
     * The form was broken in this repetition: bad in at least [BAD_FRAMES] frames and in at least
     * [BAD_SHARE] of them. A real mistake (hips hanging, bending forward) lasts; the model's noise
     * on a joint is a frame or two, and must not take away a good repetition.
     */
    private fun formBroken(): Boolean = badFrames >= BAD_FRAMES && badFrames >= BAD_SHARE * repFrames

    private fun counted(timeMs: Long): Boolean {
        lastCountAt = timeMs
        count++
        return true
    }

    private fun unseen(): Boolean {
        visible = false
        cue = tr("Kameraga koʻrining")
        tip = WHOLE_BODY
        smooth = Float.NaN
        return false
    }

    private fun smoothed(value: Float): Float {
        smooth = if (smooth.isNaN()) value else smooth + SMOOTH * (value - smooth)
        return smooth
    }

    /** The side of the body the camera sees better (from the side only one is clear). */
    private fun side(frame: PoseFrame): Side? {
        fun make(s: Int, e: Int, w: Int, h: Int, k: Int, a: Int): Pair<Side, Float>? {
            val shoulder = frame.seen(s) ?: return null
            val parts = listOf(frame.seen(e), frame.seen(w), frame.seen(h), frame.seen(k), frame.seen(a))
            val score = shoulder.likely + parts.sumOf { (it?.likely ?: 0f).toDouble() }.toFloat()
            return Side(shoulder, parts[0], parts[1], parts[2], parts[3], parts[4]) to score
        }
        val left = make(Joints.LEFT_SHOULDER, Joints.LEFT_ELBOW, Joints.LEFT_WRIST, Joints.LEFT_HIP, Joints.LEFT_KNEE, Joints.LEFT_ANKLE)
        val right = make(Joints.RIGHT_SHOULDER, Joints.RIGHT_ELBOW, Joints.RIGHT_WRIST, Joints.RIGHT_HIP, Joints.RIGHT_KNEE, Joints.RIGHT_ANKLE)
        if (left != null && right != null) {
            // Seen from the side, both arms are "in the picture" for the model, but one is behind
            // the body. The depth tells them apart: the near side is the one closer to the camera.
            fun depth(side: Side) = side.shoulder.z + (side.hip?.z ?: side.shoulder.z)
            val gap = depth(right.first) - depth(left.first)
            val torso = left.first.hip?.let { Geometry.distance(left.first.shoulder, it) } ?: 0f
            if (abs(gap) > NEAR_GAP * 2 * torso.coerceAtLeast(MIN_TORSO_PX)) {
                val near = if (gap > 0) left.first else right.first
                return Side(near.shoulder, near.elbow, near.wrist, near.hip, near.knee, near.ankle, profile = true)
            }
        }
        return listOfNotNull(left, right).maxByOrNull { it.second }?.first
    }

    companion object {
        val WHOLE_BODY: String get() = tr("Butun tanangiz kadrda koʻrinsin: telefondan 2–3 metr uzoqlashing.")
        const val SMOOTH = 0.5f

        // Push-up: the elbow angle.
        const val PUSHUP_DOWN = 95f
        const val PUSHUP_UP = 150f
        const val PUSHUP_SHALLOW = 130f

        // Squat: how high the hips are above the knees, in shin lengths (1 standing, 0 thighs level);
        // the back's lean from upright, judged once the hips are below [SQUAT_LEAN_FROM].
        const val SQUAT_DOWN = 0.35f
        const val SQUAT_UP = 0.85f
        const val SQUAT_SHALLOW = 0.70f
        const val SQUAT_LEAN_FROM = 0.80f
        const val SQUAT_LEAN = 55f

        // Jumping jack: the distance between the feet, in shoulder widths.
        const val JACK_OPEN = 1.4f
        const val JACK_CLOSED = 1.0f

        // Pull-up: the elbow angle.
        const val PULLUP_STRAIGHT = 150f
        const val PULLUP_BENT = 120f

        // Push-up and plank: shoulder, hip and ankle in a line.
        const val STRAIGHT_BODY = 155f

        // Lunge: the lower leg's rise, as the squat's; the back's lean judged from the side.
        const val LUNGE_DOWN = 0.40f
        const val LUNGE_UP = 0.80f
        const val LUNGE_SHALLOW = 0.65f
        const val LUNGE_LEAN = 35f

        // High knees: one leg's rise; up near the hips' level, down again with the leg straight.
        const val KNEE_UP = 0.35f
        const val KNEE_HALF = 0.60f
        const val KNEE_DOWN = 0.75f

        // Sit-up: the angle at the hips (shoulder, hip, knee).
        const val SITUP_UP = 70f
        const val SITUP_DOWN = 115f
        const val SITUP_SHALLOW = 95f

        // Glute bridge: degrees off a straight shoulder–hip–knee line.
        const val BRIDGE_UP = 15f
        const val BRIDGE_DOWN = 32f
        const val BRIDGE_SHALLOW = 24f

        // Toe touch: the hands' height over the hips in thigh lengths; the knee's angle that is "bent".
        const val TOE_UP = 0.30f
        const val TOE_DOWN = -0.60f
        const val TOE_SHALLOW = -0.10f
        const val TOE_KNEE = 150f

        // Jumping rope: the feet's lift off the floor in shin lengths; how fast the floor follows.
        const val JUMP_UP = 0.12f
        const val JUMP_DOWN = 0.05f
        const val FLOOR_DRIFT = 0.02f

        // Wall sit: the rise held below this; one leg: the feet this many shins apart in height.
        const val WALL_SIT = 0.45f
        const val ONE_LEG_UP = 0.35f

        /** Bad form in at least this many frames and this share of a repetition's frames makes it not count. */
        const val BAD_FRAMES = 3
        const val BAD_SHARE = 0.3f

        /**
         * Side view: one side is nearer the camera than the other by at least this share of the
         * torso's length (shoulder and hip depths added, so twice that). Facing the camera the
         * two sides are about equally deep.
         */
        const val NEAR_GAP = 0.25f
        const val MIN_TORSO_PX = 20f
    }
}
