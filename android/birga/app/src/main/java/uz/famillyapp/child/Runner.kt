package uz.famillyapp.child

import uz.famillyapp.health.Joint
import uz.famillyapp.health.Joints
import uz.famillyapp.health.PoseFrame

import kotlin.math.abs
import kotlin.random.Random

/**
 * Yoʻlak poygasi: Birga's own running game played with the whole body. The phone stands up, the
 * child stands 2–3 metres away and runs on the spot down a road of three lanes. Things come along
 * the road: a crate in one or two lanes (step left or right into a free lane), a low fence across
 * the road (jump) and a high bar across the road (crouch). 20 of them a run; each one passed is a
 * point, so a run goes to the server like a round of 20 (Games.finish).
 *
 * This file makes the road and reads the body from a [PoseFrame]; no Android in it, so
 * checks/RunnerTest.kt runs it on CI.
 */
data class Obstacle(
    /** When it reaches the child, in ms of play from the start. */
    val at: Long,
    val kind: Int,
    /** The lanes a crate stands in (0 left, 1 middle, 2 right, as the child sees the screen); all three for the others. */
    val lanes: Set<Int>,
)

/** Where the child stood at the start: the middle lane, the height of the shoulders and hips, and the shoulders' width. */
data class Stance(val centerX: Float, val shoulderY: Float, val hipY: Float, val width: Float)

object Runner {
    const val LANES = 3
    const val CRATE = 0
    const val FENCE = 1
    const val BAR = 2

    /** The first obstacle comes after this much play, so the child can find the rhythm. */
    const val FIRST_MS = 3_000L
    /** A jump this long before the fence, or this long after, still clears it. */
    const val JUMP_BEFORE_MS = 600L
    const val JUMP_AFTER_MS = 300L
    /** Crouching this long before the bar, or after, still clears it. */
    const val DUCK_BEFORE_MS = 500L
    const val DUCK_AFTER_MS = 400L

    /** How long an obstacle takes from the far end of the road to the child: shorter as the level grows. */
    fun travelMs(level: Int): Long = 3_200L - (level.coerceIn(1, Brain.MAX_LEVEL) - 1) * 140L

    /** Time between two obstacles: never under 2.2 s, so there is time to get back to the middle. */
    fun gapMs(level: Int): Long = 3_600L - (level.coerceIn(1, Brain.MAX_LEVEL) - 1) * 150L

    /** The [Brain.OBSTACLES] obstacles of one run. */
    fun course(level: Int, random: Random): List<Obstacle> {
        val l = level.coerceIn(1, Brain.MAX_LEVEL)
        val kinds = when {
            l <= 2 -> listOf(CRATE)
            l <= 4 -> listOf(CRATE, CRATE, FENCE)
            else -> listOf(CRATE, FENCE, BAR)
        }
        val result = ArrayList<Obstacle>()
        var at = FIRST_MS + travelMs(l)
        var last = -1
        for (i in 0 until Brain.OBSTACLES) {
            var kind = kinds[random.nextInt(kinds.size)]
            // Not the same jump or crouch three times running: it should feel like a road.
            if (kind != CRATE && kind == last && result.size >= 2 && result[result.size - 2].kind == kind) kind = CRATE
            val lanes = if (kind == CRATE) {
                val wide = l >= 3 && random.nextInt(10) < (if (l >= 6) 7 else 4)
                (0 until LANES).shuffled(random).take(if (wide) 2 else 1).toSet()
            } else {
                (0 until LANES).toSet()
            }
            result.add(Obstacle(at, kind, lanes))
            last = kind
            at += gapMs(l) + random.nextLong(0L, 600L)
        }
        return result
    }

    /** The play time when the run ends: a moment after the last obstacle. */
    fun endMs(course: List<Obstacle>): Long = (course.lastOrNull()?.at ?: 0L) + 1_500L

    /**
     * Whether the child got past [o]: in a free lane when a crate arrives, or a jump or a crouch
     * seen near the moment it arrives ([lastJump] and [lastDuck] are play times; -1 = never).
     */
    fun cleared(o: Obstacle, lane: Int, lastJump: Long, lastDuck: Long): Boolean = when (o.kind) {
        CRATE -> lane !in o.lanes
        FENCE -> lastJump >= 0 && lastJump in (o.at - JUMP_BEFORE_MS)..(o.at + JUMP_AFTER_MS)
        else -> lastDuck >= 0 && lastDuck in (o.at - DUCK_BEFORE_MS)..(o.at + DUCK_AFTER_MS)
    }

    /** When [o] is judged: a crate as it arrives, a fence or a bar once the time to clear it is over. */
    fun judgeAt(o: Obstacle): Long = when (o.kind) {
        CRATE -> o.at
        FENCE -> o.at + JUMP_AFTER_MS
        else -> o.at + DUCK_AFTER_MS
    }

    // --- Reading the body ------------------------------------------------------------------------

    private fun middle(a: Joint?, b: Joint?): Pair<Float, Float>? = when {
        a != null && b != null -> (a.x + b.x) / 2f to (a.y + b.y) / 2f
        else -> null
    }

    /** The child standing upright, facing the phone: where the lanes and the jump are measured from. */
    fun stance(frame: PoseFrame): Stance? {
        val ls = frame.seen(Joints.LEFT_SHOULDER) ?: return null
        val rs = frame.seen(Joints.RIGHT_SHOULDER) ?: return null
        val width = abs(ls.x - rs.x)
        if (width < frame.width * 0.04f) return null
        val shoulders = middle(ls, rs) ?: return null
        val hips = middle(frame.seen(Joints.LEFT_HIP), frame.seen(Joints.RIGHT_HIP))
        return Stance(hips?.first ?: shoulders.first, shoulders.second, hips?.second ?: -1f, width)
    }

    /**
     * The lane the child is in, as the screen shows it (the picture is [mirror]ed for the front
     * camera): a step of most of a shoulder's width to one side is the next lane. Null when the
     * body is not seen.
     */
    fun lane(frame: PoseFrame, start: Stance, mirror: Boolean): Int? {
        val now = stance(frame) ?: return null
        var offset = (now.centerX - start.centerX) / start.width
        if (mirror) offset = -offset
        return when {
            offset < -0.7f -> 0
            offset > 0.7f -> 2
            else -> 1
        }
    }

    /** Up in the air: the shoulders, and the hips when seen, higher than standing by a quarter of the shoulders' width. */
    fun jumping(frame: PoseFrame, start: Stance): Boolean {
        val now = stance(frame) ?: return false
        val shoulderRise = (start.shoulderY - now.shoulderY) / start.width
        if (shoulderRise < 0.25f) return false
        if (start.hipY >= 0f && now.hipY >= 0f) return (start.hipY - now.hipY) / start.width >= 0.2f
        return true
    }

    /** Crouched: the shoulders down by over half their width, or the legs bent in a squat. */
    fun ducking(frame: PoseFrame, start: Stance): Boolean {
        if (Moves.squatting(frame)) return true
        val now = stance(frame) ?: return false
        return (now.shoulderY - start.shoulderY) / start.width > 0.55f
    }

    /**
     * The standing height follows the child slowly (they drift nearer or further while running),
     * but only while they stand: a jump or a crouch does not move it.
     */
    fun follow(start: Stance, frame: PoseFrame): Stance {
        val now = stance(frame) ?: return start
        if (abs(now.shoulderY - start.shoulderY) / start.width > 0.15f) return start
        val k = 0.05f
        return start.copy(
            shoulderY = start.shoulderY + (now.shoulderY - start.shoulderY) * k,
            hipY = if (start.hipY >= 0f && now.hipY >= 0f) start.hipY + (now.hipY - start.hipY) * k else start.hipY,
            width = start.width + (now.width - start.width) * k,
        )
    }
}
