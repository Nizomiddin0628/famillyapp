package uz.famillyapp.child

import uz.famillyapp.tr

import uz.famillyapp.R
import uz.famillyapp.Ui
import uz.famillyapp.health.PoseFrame

import android.graphics.Canvas
import android.graphics.Paint
import android.media.ToneGenerator
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random

/**
 * Ninja chaqqonligi: stars fly across the screen and the child hits them with a hand; bombs fly
 * at the head (duck under them) and, from level 3, fall from above where the child stands (step
 * aside). Twenty things a round: a star hit or a bomb avoided is right. Stars hit one after
 * another build a combo. Moves.kt makes the round and knows where the head and chest are.
 */
class NinjaGameActivity : BodyGameActivity() {

    /** One thing on the screen. Its place is worked out from the time ([position]). */
    private class Live(val flyer: Flyer, val y: Float, val dropX: Float, val r: Float, val bornMs: Long) {
        /** 0 flying, 1 hit (a star by a hand, a bomb by the body), 2 gone past. */
        var end = 0
        var endedAt = 0L
        var spin = 0f
    }

    override val game = Brain.NINJA
    override val total = Brain.ITEMS

    private var flyers: List<Flyer> = emptyList()
    private val live = ArrayList<Live>()
    private var spawned = 0
    private var stars = 0
    private var combo = 0
    private var nextSpawnMs = 0L

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }

    override fun prepare(level: Int, random: Random) {
        flyers = Moves.ninjaRound(level, random)
        live.clear()
        spawned = 0
        stars = 0
        combo = 0
        nextSpawnMs = 600L
    }

    override fun readyTip(): String =
        if (flyers.any { it.kind == Moves.DROP }) tr("Yulduzlarni qoʻling bilan ur. Uchib kelgan bombadan engash, tepadan tushganidan chetga qoch!")
        else tr("Yulduzlarni qoʻling bilan ur. Bomba kelsa, engashib qol!")

    override fun playingCue(): String = when {
        combo >= 3 -> tr("Ketma-ket {0} ta!", combo)
        else -> tr("Yulduzlarni ur!")
    }

    override fun scoreText(): String = stars.toString()

    override fun progressText(): String = tr("{0} / {1}", spawned, total)

    /** Where [item] is on the screen now: across for a star or a swinging bomb, down for a falling bomb. */
    private fun position(item: Live): Pair<Float, Float> {
        val t = ((activeMs - item.bornMs).toFloat() / item.flyer.crossMs).coerceIn(0f, 1.2f)
        if (item.flyer.kind == Moves.DROP) {
            val top = upper.bottom.toFloat() - item.r
            val low = bottom.top.toFloat() + item.r
            // Falling faster and faster, as things fall.
            return item.dropX to top + (low - top) * (t * t)
        }
        val from = -item.r
        val to = picture.width + item.r
        val x = if (item.flyer.fromLeft) from + (to - from) * t else to - (to - from) * t
        // A star bobs a little on its way; a bomb flies straight.
        val bob = if (item.flyer.star) sin(t * 9f) * item.r * 0.35f else 0f
        return x to item.y + bob
    }

    private fun spawn(): Boolean {
        val frame = lastFrame ?: return false
        val flyer = flyers.getOrNull(spawned) ?: return false
        val width = shoulderWidth(frame)
        val r = Moves.flyerRadius(level) * width * picture.scale
        val y = Moves.flyerY(flyer, frame)?.let { picture.toScreen(0f, it)?.second } ?: return false
        val margin = Ui.dp(this, 8).toFloat()
        val top = upper.bottom + margin + r
        val low = bottom.top - margin - r
        val shownY = if (top < low) y.coerceIn(top, low) else picture.height / 2f
        val dropX = Moves.dropX(frame)?.let { x -> picture.toScreen(x, 0f)?.first } ?: (picture.width / 2f)
        live.add(Live(flyer, shownY, dropX, r, activeMs))
        spawned++
        return true
    }

    private fun shoulderWidth(frame: PoseFrame): Float {
        val l = frame.seen(uz.famillyapp.health.Joints.LEFT_SHOULDER) ?: return 60f
        val r = frame.seen(uz.famillyapp.health.Joints.RIGHT_SHOULDER) ?: return 60f
        return kotlin.math.abs(l.x - r.x).coerceAtLeast(20f)
    }

    override fun advance(dtMs: Long): Boolean {
        if (spawned < flyers.size && activeMs >= nextSpawnMs && spawn()) nextSpawnMs = activeMs + Moves.flyerGap(level)
        for (item in live) {
            item.spin += dtMs * 0.006f
            if (item.end != 0) continue
            if (activeMs - item.bornMs >= item.flyer.crossMs) {
                item.end = 2
                item.endedAt = activeMs
                if (item.flyer.star) {
                    combo = 0
                } else {
                    // A bomb that went by without touching the child: dodged.
                    correct++
                    val (x, y) = position(item)
                    rise(tr("Qochding!"), x.coerceIn(picture.width * 0.2f, picture.width * 0.8f), y, getColor(R.color.teal))
                }
            }
        }
        live.removeAll { it.end != 0 && activeMs - it.endedAt > 500L }
        return spawned >= flyers.size && live.isEmpty()
    }

    override fun watch(frame: PoseFrame) {
        val hands = Moves.handPoints(frame).mapNotNull { picture.toScreen(it.x, it.y) }
        val zones = Moves.bodyZones(frame)?.mapNotNull { (x, y, r) ->
            picture.toScreen(x, y)?.let { (sx, sy) -> Triple(sx, sy, r * picture.scale) }
        }
        val leeway = shoulderWidth(frame) * 0.2f * picture.scale
        for (item in live) {
            if (item.end != 0) continue
            val (x, y) = position(item)
            if (item.flyer.star) {
                if (hands.none { (hx, hy) -> hypot(hx - x, hy - y) <= item.r + leeway }) continue
                item.end = 1
                item.endedAt = activeMs
                correct++
                stars++
                combo++
                burst(x, y, GameArt.COLORS[3], 16)
                rise(if (combo >= 3) "×$combo" else "+1", x, y, GameArt.COLORS[3])
                beep(ToneGenerator.TONE_PROP_BEEP2, 90)
            } else if (zones != null && Moves.bombHits(x, y, item.r * 0.8f, zones)) {
                item.end = 1
                item.endedAt = activeMs
                combo = 0
                burst(x, y, 0xFFFF7A1A.toInt(), 22, Ui.dp(this, 360).toFloat())
                shake(GameArt.COLORS[0])
                say(tr("Bomba tegdi!"))
                beep(ToneGenerator.TONE_SUP_ERROR, 250)
            }
        }
    }

    override fun paint(canvas: Canvas) {
        for (item in live) {
            val (x, y) = position(item)
            if (item.end == 1) continue
            val fade = if (item.end == 2) (1f - (activeMs - item.endedAt) / 500f).coerceIn(0f, 1f) else 1f
            if (item.flyer.star) drawStar(canvas, item, x, y, fade) else drawBomb(canvas, item, x, y, fade)
        }
    }

    /** A gold star that turns as it flies, with a trail of light behind it. */
    private fun drawStar(canvas: Canvas, item: Live, x: Float, y: Float, fade: Float) {
        val gold = GameArt.COLORS[3]
        val back = if (item.flyer.fromLeft) -1f else 1f
        for (i in 1..4) {
            fill.style = Paint.Style.FILL
            fill.color = (gold and 0x00FFFFFF) or (((0x50 - i * 10) * fade).toInt().coerceAtLeast(0) shl 24)
            canvas.drawCircle(x + back * item.r * 0.7f * i, y, item.r * (0.75f - 0.12f * i), fill)
        }
        canvas.save()
        canvas.rotate(item.spin * 57f, x, y)
        fill.color = (gold and 0x00FFFFFF) or ((255 * fade).toInt() shl 24)
        canvas.drawPath(GameArt.star(x, y, item.r), fill)
        fill.color = (0xFFFFFF) or ((0x99 * fade).toInt() shl 24)
        canvas.drawPath(GameArt.star(x, y, item.r * 0.45f), fill)
        canvas.restore()
    }

    /** A round black bomb with a burning fuse; a falling one shows a shadow where it will land. */
    private fun drawBomb(canvas: Canvas, item: Live, x: Float, y: Float, fade: Float) {
        val alpha = (255 * fade).toInt()
        if (item.flyer.kind == Moves.DROP) {
            // Where it lands: a red shadow on the floor of the screen, growing as the bomb comes down.
            val t = ((activeMs - item.bornMs).toFloat() / item.flyer.crossMs).coerceIn(0f, 1f)
            fill.style = Paint.Style.FILL
            fill.color = (GameArt.COLORS[0] and 0x00FFFFFF) or ((0x30 + 0x50 * t).toInt() shl 24)
            canvas.drawOval(x - item.r * (0.6f + t), bottom.top - item.r * 0.5f, x + item.r * (0.6f + t), bottom.top - item.r * 0.1f, fill)
        }
        fill.style = Paint.Style.FILL
        fill.color = (0x222228) or (alpha shl 24)
        canvas.drawCircle(x, y, item.r, fill)
        fill.color = (0xFFFFFF) or ((0x55 * fade).toInt() shl 24)
        canvas.drawCircle(x - item.r * 0.35f, y - item.r * 0.35f, item.r * 0.22f, fill)
        line.strokeWidth = item.r * 0.16f
        line.color = (0x8B6B3D) or (alpha shl 24)
        val fx = x + item.r * 0.55f
        val fy = y - item.r * 0.85f
        canvas.drawLine(x + item.r * 0.35f, y - item.r * 0.6f, fx, fy, line)
        // The spark on the fuse flickers.
        val flicker = 0.6f + 0.4f * sin(activeMs / 40f)
        fill.color = (0xFFC23D) or (alpha shl 24)
        canvas.drawCircle(fx, fy, item.r * 0.22f * flicker, fill)
        fill.color = (0xFFFFFF) or (alpha shl 24)
        canvas.drawCircle(fx, fy, item.r * 0.09f * flicker, fill)
    }
}
