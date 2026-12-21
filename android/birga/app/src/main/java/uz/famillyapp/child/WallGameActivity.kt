package uz.famillyapp.child

import uz.famillyapp.tr

import uz.famillyapp.R
import uz.famillyapp.Ui
import uz.famillyapp.health.PoseFrame

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.media.ToneGenerator
import kotlin.random.Random

/**
 * Shakl devori: a wall comes at the child from far away, growing on the screen, with a hole in the
 * shape of a body (both arms up, one arm up, arms out, squatting). Before it arrives the child
 * takes that shape: held long enough while the wall is near, the child goes through and the wall
 * flies past; otherwise the wall hits, the screen shakes and the wall breaks. Ten walls a round,
 * faster and with more shapes as the level grows (Moves.wallRound).
 */
class WallGameActivity : BodyGameActivity() {

    private companion object {
        /** The pause between two walls, and how long a passed or broken wall stays on screen. */
        const val BETWEEN_MS = 1_300L
        const val AFTER_MS = 700L
    }

    override val game = Brain.WALL
    override val total = Brain.QUESTIONS

    private var walls: List<Wall> = emptyList()
    private var index = 0
    /** When the wall now coming started its way, in the round's time. */
    private var startedMs = 0L
    /** How long the body has shown the wall's shape while the wall was near. */
    private var matchedMs = 0L
    private var matchingNow = false
    /** 0 coming, 1 went through, 2 hit the child. */
    private var outcome = 0
    private var outcomeAt = 0L
    private var passed = 0

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val hole = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
    }
    private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    override fun prepare(level: Int, random: Random) {
        walls = Moves.wallRound(level, random)
        index = 0
        startedMs = 400L
        matchedMs = 0L
        matchingNow = false
        outcome = 0
        passed = 0
    }

    override fun needsLegs(): Boolean = Moves.wallsNeedLegs(walls)

    override fun readyTip(): String = tr("Devordagi teshik shaklini qabul qil: devor yetib kelguncha shu holatda tur.")

    override fun playingCue(): String = walls.getOrNull(index)?.let { name(it.pose) } ?: ""

    override fun scoreText(): String = passed.toString()

    override fun progressText(): String = tr("{0} / {1}", (index + 1).coerceAtMost(total), total)

    /** The shape said in words, for a child who does not read the picture at once. */
    private fun name(pose: Int): String = when (pose) {
        Moves.BOTH_UP -> tr("Ikkala qoʻl tepaga!")
        Moves.LEFT_UP -> tr("Chap qoʻl tepaga!")
        Moves.RIGHT_UP -> tr("Oʻng qoʻl tepaga!")
        Moves.ARMS_OUT -> tr("Qoʻllarni yonga yoz!")
        else -> tr("Choʻkka oʻtir!")
    }

    /** How far the wall now coming is on its way, 0 far away to 1 at the child. */
    private fun progress(): Float {
        val wall = walls.getOrNull(index) ?: return 0f
        return ((activeMs - startedMs).toFloat() / wall.approachMs).coerceIn(0f, 1f)
    }

    override fun advance(dtMs: Long): Boolean {
        val wall = walls.getOrNull(index) ?: return true
        if (activeMs < startedMs) return false
        if (outcome == 0) {
            val p = progress()
            if (p >= Moves.WALL_NEAR && matchingNow) matchedMs += dtMs
            if (p >= 1f) {
                outcome = if (matchedMs >= Moves.WALL_HOLD_MS) 1 else 2
                outcomeAt = activeMs
                val cx = picture.width / 2f
                val cy = (upper.bottom + bottom.top) / 2f
                if (outcome == 1) {
                    correct++
                    passed++
                    say(tr("Oʻtding!"))
                    burst(cx, cy, GameArt.COLORS[3], 24, Ui.dp(this, 420).toFloat())
                    rise("+1", cx, cy, GameArt.COLORS[3])
                    beep(ToneGenerator.TONE_PROP_BEEP2, 120)
                } else {
                    say(tr("Devor urildi!"))
                    shake(GameArt.COLORS[0])
                    burst(cx, cy, wallColor(wall.pose), 26, Ui.dp(this, 380).toFloat())
                    beep(ToneGenerator.TONE_SUP_ERROR, 250)
                }
            }
        } else if (activeMs - outcomeAt >= BETWEEN_MS) {
            index++
            if (index >= walls.size) return true
            startedMs = activeMs
            matchedMs = 0L
            matchingNow = false
            outcome = 0
        }
        return false
    }

    override fun watch(frame: PoseFrame) {
        val wall = walls.getOrNull(index) ?: return
        matchingNow = outcome == 0 && Moves.matches(wall.pose, frame)
    }

    private fun darker(color: Int): Int {
        val r = ((color shr 16) and 0xFF) * 55 / 100
        val g = ((color shr 8) and 0xFF) * 55 / 100
        val b = (color and 0xFF) * 55 / 100
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }

    /** Each shape its own colour, so the walls look different from one another. */
    private fun wallColor(pose: Int): Int = when (pose) {
        Moves.BOTH_UP -> GameArt.COLORS[1]
        Moves.LEFT_UP, Moves.RIGHT_UP -> GameArt.COLORS[2]
        Moves.ARMS_OUT -> GameArt.COLORS[4]
        else -> GameArt.COLORS[0]
    }

    override fun paint(canvas: Canvas) {
        val wall = walls.getOrNull(index) ?: return
        if (activeMs < startedMs) return
        val p = progress()
        val areaTop = upper.bottom.toFloat()
        val areaLow = bottom.top.toFloat()
        val cx = picture.width / 2f
        val cy = (areaTop + areaLow) / 2f
        val fullW = picture.width * 0.94f
        val fullH = (areaLow - areaTop) * 0.98f
        // Coming: from small and far to full size, faster at the end (it rushes at the child).
        var size = 0.12f + 0.88f * p * p
        var alpha = 1f
        var tilt = 0f
        if (outcome == 1) {
            // Went through: the wall flies on past the child and fades.
            val t = ((activeMs - outcomeAt).toFloat() / AFTER_MS).coerceIn(0f, 1f)
            size = 1f + 0.9f * t
            alpha = 1f - t
        } else if (outcome == 2) {
            // Hit: the wall stays, tips over and fades.
            val t = ((activeMs - outcomeAt).toFloat() / AFTER_MS).coerceIn(0f, 1f)
            tilt = 18f * t
            alpha = 1f - t
        }
        if (alpha <= 0f) return
        val w = fullW * size
        val h = fullH * size
        val rect = RectF(cx - w / 2f, cy - h / 2f, cx + w / 2f, cy + h / 2f)
        val layer = canvas.saveLayer(null, null)
        canvas.rotate(tilt, cx, rect.bottom)
        val color = wallColor(wall.pose)
        fill.style = Paint.Style.FILL
        // The wall's thickness: a darker block under and beside it, so it looks solid.
        val depth = w * 0.035f
        fill.color = (darker(color) and 0x00FFFFFF) or ((0xE0 * alpha).toInt() shl 24)
        canvas.drawRoundRect(RectF(rect.left + depth, rect.top + depth, rect.right + depth, rect.bottom + depth), w * 0.04f, w * 0.04f, fill)
        fill.color = (color and 0x00FFFFFF) or ((0xE8 * alpha).toInt() shl 24)
        canvas.drawRoundRect(rect, w * 0.04f, w * 0.04f, fill)
        // Light from above on the top row of bricks.
        fill.color = (0xFFFFFF) or ((0x30 * alpha).toInt() shl 24)
        canvas.drawRoundRect(RectF(rect.left, rect.top, rect.right, rect.top + h / 7f), w * 0.04f, w * 0.04f, fill)
        // Bricks: a row of lines, every other row shifted.
        fill.color = (0x000000) or ((0x40 * alpha).toInt() shl 24)
        val rows = 7
        val brick = h / rows
        for (row in 1 until rows) {
            val y = rect.top + brick * row
            canvas.drawRect(rect.left, y - size * 2f, rect.right, y + size * 2f, fill)
        }
        for (row in 0 until rows) {
            val shift = if (row % 2 == 0) 0f else w / 8f
            var x = rect.left + shift + w / 4f
            while (x < rect.right) {
                canvas.drawRect(x - size * 2f, rect.top + brick * row, x + size * 2f, rect.top + brick * (row + 1), fill)
                x += w / 4f
            }
        }
        // A bright edge round the hole (green while the child's shape fits), then the hole itself,
        // cut through the wall so the child shows through it.
        val stroke = w * 0.075f
        val fits = matchingNow && outcome == 0
        edge.color = ((if (fits) getColor(R.color.teal) else 0xFFFFFF) and 0x00FFFFFF) or ((0xEE * alpha).toInt() shl 24)
        edge.strokeWidth = stroke + w * 0.025f
        figure(canvas, wall.pose, rect, edge, solidHead = true, headGrow = w * 0.0125f)
        hole.strokeWidth = stroke
        figure(canvas, wall.pose, rect, hole, solidHead = true)
        canvas.restoreToCount(layer)
        // How long the shape still has to be held, under the wall once it is near.
        if (outcome == 0 && p >= Moves.WALL_NEAR) {
            val done = (matchedMs.toFloat() / Moves.WALL_HOLD_MS).coerceIn(0f, 1f)
            val barW = w * 0.5f
            val barY = rect.bottom + depth + Ui.dp(this, 14)
            fill.color = 0x66000000
            canvas.drawRoundRect(cx - barW / 2f, barY - 6f, cx + barW / 2f, barY + 6f, 6f, 6f, fill)
            fill.color = getColor(R.color.teal)
            canvas.drawRoundRect(cx - barW / 2f, barY - 6f, cx - barW / 2f + barW * done, barY + 6f, 6f, 6f, fill)
        }
    }

    /**
     * A body drawn as thick lines and a round head in [rect] (the wall), in [pose]. The arm the
     * child raises shows on their side of the screen: the front camera's picture is a mirror.
     */
    private fun figure(canvas: Canvas, pose: Int, rect: RectF, paint: Paint, solidHead: Boolean, headGrow: Float = 0f) {
        fun px(x: Float) = rect.left + rect.width() * x
        fun py(y: Float) = rect.top + rect.height() * y
        fun bone(x1: Float, y1: Float, x2: Float, y2: Float) = canvas.drawLine(px(x1), py(y1), px(x2), py(y2), paint)
        val squat = pose == Moves.SQUAT
        val drop = if (squat) 0.16f else 0f
        val headY = 0.2f + drop
        val neckY = 0.3f + drop
        val hipY = 0.58f + drop
        // The head: a filled circle.
        val oldStyle = paint.style
        if (solidHead) paint.style = Paint.Style.FILL_AND_STROKE
        canvas.drawCircle(px(0.5f), py(headY), rect.width() * 0.055f + headGrow, paint)
        paint.style = oldStyle
        // The body: shoulders and hips as short bars, so the arms and legs start apart.
        val shoulderY = neckY + 0.035f
        val ls = 0.4f
        val rs = 0.6f
        bone(0.5f, neckY, 0.5f, hipY)
        bone(ls, shoulderY, rs, shoulderY)
        bone(0.45f, hipY, 0.55f, hipY)
        // Legs.
        if (squat) {
            bone(0.45f, hipY, 0.33f, 0.8f)
            bone(0.33f, 0.8f, 0.38f, 0.95f)
            bone(0.55f, hipY, 0.67f, 0.8f)
            bone(0.67f, 0.8f, 0.62f, 0.95f)
        } else {
            bone(0.45f, hipY, 0.41f, 0.95f)
            bone(0.55f, hipY, 0.59f, 0.95f)
        }
        // Arms: up, out or down. "Left" is the screen's left for the front camera (a mirror).
        val leftArmUp = when (pose) {
            Moves.BOTH_UP -> true
            Moves.LEFT_UP -> mirror
            Moves.RIGHT_UP -> !mirror
            else -> false
        }
        val rightArmUp = when (pose) {
            Moves.BOTH_UP -> true
            Moves.LEFT_UP -> !mirror
            Moves.RIGHT_UP -> mirror
            else -> false
        }
        when {
            pose == Moves.ARMS_OUT -> {
                bone(ls, shoulderY, 0.08f, shoulderY)
                bone(rs, shoulderY, 0.92f, shoulderY)
            }
            squat -> {
                // Arms forward for balance: out and a little down.
                bone(ls, shoulderY, 0.22f, shoulderY + 0.1f)
                bone(rs, shoulderY, 0.78f, shoulderY + 0.1f)
            }
            else -> {
                if (leftArmUp) bone(ls, shoulderY, 0.3f, 0.04f) else bone(ls, shoulderY, 0.33f, hipY + 0.03f)
                if (rightArmUp) bone(rs, shoulderY, 0.7f, 0.04f) else bone(rs, shoulderY, 0.67f, hipY + 0.03f)
            }
        }
    }
}
