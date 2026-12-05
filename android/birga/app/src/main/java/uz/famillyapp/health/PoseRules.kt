package uz.famillyapp.health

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
    var cue = "Kameraga koʻrining"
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
            cue = "Yotib boshlang"
            tip = "Kamerani yoningizga qoʻying: tanangiz yon tomondan koʻrinsin."
            return false
        }
        val angle = smoothed(Geometry.angle(side.shoulder, elbow, wrist))
        val body = Geometry.angle(side.shoulder, hip, foot)
        if (body < STRAIGHT_BODY) {
            badFrames++
            if (formBroken()) tip = if (Geometry.belowLine(hip, side.shoulder, foot) > 0) "Belingizni osiltirmang: tana toʻgʻri chiziq boʻlsin." else "Dumbani koʻtarmang: tana toʻgʻri chiziq boʻlsin."
        }
        return bend(angle, low = PUSHUP_DOWN, high = PUSHUP_UP, shallow = PUSHUP_SHALLOW, timeMs = timeMs, minGapMs = 500L,
            goDeep = "Pastga tushing", goBack = "Yuqoriga chiqing", tooShallow = "Pastroq tushing: tirsak toʻgʻri burchak boʻlsin.")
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
            if (formBroken()) tip = "Koʻkragingizni tik tuting: oldinga juda egilmang."
        }
        return bend(rise, low = SQUAT_DOWN, high = SQUAT_UP, shallow = SQUAT_SHALLOW, timeMs = timeMs, minGapMs = 700L,
            goDeep = "Pastga oʻtiring", goBack = "Turing", tooShallow = "Chuqurroq oʻtiring: sonlaringiz yerga parallel boʻlsin.")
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
            cue = "Sakrab oching"
            when {
                open -> {
                    deep = true
                    tip = ""
                }
                armsUp && feet <= JACK_OPEN -> tip = "Oyoqlarni ham keng oching."
                feet > JACK_OPEN && !armsUp -> tip = "Qoʻllarni boshdan yuqoriga koʻtaring."
            }
            return false
        }
        cue = "Yoping"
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
            cue = "Qoʻllarni toʻgʻrilab osiling"
            if (angle > PULLUP_STRAIGHT) {
                started = true
                tip = ""
            }
            return false
        }
        if (!deep) {
            cue = "Tortiling"
            if (chinOver) {
                deep = true
                tip = ""
                return counted(timeMs)
            }
            if (!best.isNaN() && best < PULLUP_BENT && angle > PULLUP_STRAIGHT) {
                tip = "Iyagingiz turnikdan oshsin."
                best = Float.NaN
            }
            best = if (best.isNaN()) angle else minOf(best, angle)
            return false
        }
        cue = "Sekin tushing"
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
            cue = "Plankaga tushing"
            tip = "Kamerani yoningizga qoʻying: tanangiz yon tomondan koʻrinsin."
            return
        }
        val body = Geometry.angle(side.shoulder, hip, foot)
        if (body >= STRAIGHT_BODY) {
            cue = "Ushlab turing"
            tip = ""
            heldMs += gapMs
        } else {
            cue = "Tanani toʻgʻrilang"
            tip = if (Geometry.belowLine(hip, side.shoulder, foot) > 0) "Belingizni osiltirmang." else "Dumbani tushiring."
        }
    }

    // --- Shared parts --------------------------------------------------------------------------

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
        cue = "Kameraga koʻrining"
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
        const val WHOLE_BODY = "Butun tanangiz kadrda koʻrinsin: telefondan 2–3 metr uzoqlashing."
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
