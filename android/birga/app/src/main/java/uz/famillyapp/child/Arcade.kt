package uz.famillyapp.child

import kotlin.random.Random

/**
 * Tezkor oʻyinlar: two quick tap games with a clock in them, so they feel like a game, not a test.
 * - order (Tartib bilan bos): the numbers of a board are mixed up; tap them in turn as fast as you
 *   can. Bigger boards, counting back and counting by twos and threes as the level grows.
 * - catch (Yulduz ushla): stars and bombs come up in the holes of a board for a moment. Tap every
 *   star, leave every bomb alone. They stay up for less time as the level grows.
 *
 * This file has the boards and the rules and no Android, so checks/ArcadeTest.kt runs it on CI.
 * A round goes to the server like every game (Games.finish): Tartib bilan bos scores 10 less the
 * mistakes, Yulduz ushla one for each star caught and each bomb left alone, out of 20.
 */

/** Tartib bilan bos: one [size] × [size] board. [numbers]: what each cell shows; [sequence]: the order to tap them. */
data class OrderBoard(val size: Int, val numbers: List<Int>, val sequence: List<Int>)

/** Yulduz ushla: one thing in the hole [cell]: a star to tap, or a bomb ([star] false) to leave. */
data class CatchItem(val cell: Int, val star: Boolean, val showMs: Long, val gapMs: Long)

object Arcade {
    /** Tartib bilan bos: boards in one round. */
    const val ORDER_BOARDS = 3

    /** The board's side at [level]: 3 × 3 to begin with, then 4 × 4 and 5 × 5. */
    fun orderSize(level: Int): Int = when (level.coerceIn(1, Brain.MAX_LEVEL)) {
        1, 2 -> 3
        3, 4, 5 -> 4
        else -> 5
    }

    /** How the numbers go at [level]: 1 up, back down, by twos, by threes. Returns (start, step). */
    private fun counting(level: Int): Pair<Int, Int> = when (level.coerceIn(1, Brain.MAX_LEVEL)) {
        5, 9 -> -1 to -1 // backwards: from the biggest down to 1
        8 -> 2 to 2
        10 -> 3 to 3
        else -> 1 to 1
    }

    fun orderBoard(level: Int, random: Random): OrderBoard {
        val size = orderSize(level)
        val cells = size * size
        val (start, step) = counting(level)
        val sequence = if (step < 0) (cells downTo 1).toList() else List(cells) { start + it * step }
        return OrderBoard(size, sequence.shuffled(random), sequence)
    }

    /** What the hint line says the child counts: "1 → 9", "16 → 1", "2, 4, 6 … 50". */
    fun orderRule(board: OrderBoard): String {
        val s = board.sequence
        return if (s.size > 2 && s[1] - s[0] > 1) "${s[0]}, ${s[1]}, ${s[2]} … ${s.last()}" else "${s.first()} → ${s.last()}"
    }

    /** The round's score: 10 less one for each wrong tap. */
    fun orderScore(mistakes: Int): Int = (Brain.QUESTIONS - mistakes).coerceIn(0, Brain.QUESTIONS)

    // --- Yulduz ushla ------------------------------------------------------------------------------

    /** The board's side: nine holes, then sixteen. */
    fun catchSize(level: Int): Int = if (level.coerceIn(1, Brain.MAX_LEVEL) <= 5) 3 else 4

    /**
     * Twenty things at [level]. The first is always a star. A thing stays up 1.5 seconds at
     * level 1 and under 0.7 at level 10; the next comes half a second after it goes, so a round
     * lasts at least 20 seconds (the server's shortest round). Never the same hole twice in a row.
     */
    fun catchRound(level: Int, random: Random): List<CatchItem> {
        val l = level.coerceIn(1, Brain.MAX_LEVEL)
        val cells = catchSize(l) * catchSize(l)
        val show = 1_500L - (l - 1) * 90L
        val gap = show + 500L
        val bombs = when {
            l == 1 -> 3
            l <= 4 -> 5
            else -> 7
        }
        val bombAt = (1 until Brain.ITEMS).shuffled(random).take(bombs).toSet()
        val result = ArrayList<CatchItem>()
        var last = -1
        for (i in 0 until Brain.ITEMS) {
            var cell = random.nextInt(cells)
            if (cell == last) cell = (cell + 1 + random.nextInt(cells - 1)) % cells
            result.add(CatchItem(cell, i !in bombAt, show, gap))
            last = cell
        }
        return result
    }

    /** Whether the child did right by one thing: tapped a star, or left a bomb alone. */
    fun catchRight(item: CatchItem, tapped: Boolean): Boolean = item.star == tapped
}
