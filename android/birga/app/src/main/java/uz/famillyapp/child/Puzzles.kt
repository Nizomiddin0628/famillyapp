package uz.famillyapp.child

import kotlin.random.Random

/**
 * Jumboqlar: Birga's own short logic puzzles, each with levels 1 to 10.
 * - sudoku (Kichik sudoku): a 4 × 4 board, later 6 × 6; every row, column and box holds each digit once.
 * - binary (Ikki rang): every cell one of two colours; as many of each in every row and column, and
 *   never three of one colour side by side.
 * - path (Raqamli yoʻl): one line through every cell, from 1 to the biggest number, passing the
 *   numbers in order.
 * - pairs (Juftini top): cards face down; open two at a time and find the pairs.
 *
 * The boards have one answer (sudoku and binary) or are made from a line that exists (path), so a
 * board is never impossible. A wrong move counts as a mistake and is not kept; a round scores
 * 10 less one for each mistake, so it goes to the server like the other games (Games.finish).
 * No Android here: checks/PuzzlesTest.kt runs it on CI.
 */
class Grid(
    val size: Int,
    /** The box of sudoku: rows × columns; 0 for binary, which has no boxes. */
    val boxRows: Int,
    val boxCols: Int,
    /** The whole answer: digits 1..size for sudoku, 0 or 1 for binary, row by row. */
    val solution: List<Int>,
    /** The cells shown at the start. */
    val given: Set<Int>,
)

/** Raqamli yoʻl: a [size] × [size] board; [marks] puts the numbers 1..n on cells; [line] is one answer. */
class Trail(val size: Int, val marks: Map<Int, Int>, val line: List<Int>) {
    val last: Int get() = marks.values.maxOrNull() ?: 0
}

object Puzzles {

    /** Boards in one round: one for Juftini top, two for the rest. */
    fun boards(game: String): Int = if (game == Brain.PAIRS) 1 else 2

    /** 10 less one for each mistake, never below 0. */
    fun score(mistakes: Int): Int = (Brain.QUESTIONS - mistakes).coerceIn(0, Brain.QUESTIONS)

    // --- Kichik sudoku ------------------------------------------------------------------------

    fun sudoku(level: Int, random: Random): Grid {
        val l = level.coerceIn(1, Brain.MAX_LEVEL)
        val size = if (l <= 5) 4 else 6
        val boxRows = 2
        val boxCols = size / 2
        val givens = if (size == 4) listOf(11, 10, 9, 8, 7)[l - 1] else listOf(24, 22, 20, 18, 16)[l - 6]
        val full = IntArray(size * size)
        fillSudoku(full, 0, size, boxRows, boxCols, random)
        val shown = full.copyOf()
        for (cell in (0 until size * size).shuffled(random)) {
            if (shown.count { it != 0 } <= givens) break
            val keep = shown[cell]
            shown[cell] = 0
            if (sudokuAnswers(shown.copyOf(), size, boxRows, boxCols, 2) != 1) shown[cell] = keep
        }
        return Grid(size, boxRows, boxCols, full.toList(), shown.indices.filter { shown[it] != 0 }.toSet())
    }

    /** Whether [digit] can stand in [cell] of [cells] (0 = empty) without breaking a rule. */
    fun sudokuFits(cells: IntArray, cell: Int, digit: Int, size: Int, boxRows: Int, boxCols: Int): Boolean {
        val row = cell / size
        val col = cell % size
        for (i in 0 until size) {
            if (i != col && cells[row * size + i] == digit) return false
            if (i != row && cells[i * size + col] == digit) return false
        }
        val top = row / boxRows * boxRows
        val left = col / boxCols * boxCols
        for (r in top until top + boxRows) for (c in left until left + boxCols) {
            if ((r != row || c != col) && cells[r * size + c] == digit) return false
        }
        return true
    }

    private fun fillSudoku(cells: IntArray, at: Int, size: Int, boxRows: Int, boxCols: Int, random: Random): Boolean {
        if (at == cells.size) return true
        for (digit in (1..size).shuffled(random)) {
            if (sudokuFits(cells, at, digit, size, boxRows, boxCols)) {
                cells[at] = digit
                if (fillSudoku(cells, at + 1, size, boxRows, boxCols, random)) return true
            }
        }
        cells[at] = 0
        return false
    }

    /** How many ways [cells] can be finished, counting no further than [limit]. */
    fun sudokuAnswers(cells: IntArray, size: Int, boxRows: Int, boxCols: Int, limit: Int): Int {
        val at = cells.indexOf(0)
        if (at < 0) return 1
        var found = 0
        for (digit in 1..size) {
            if (sudokuFits(cells, at, digit, size, boxRows, boxCols)) {
                cells[at] = digit
                found += sudokuAnswers(cells, size, boxRows, boxCols, limit - found)
                cells[at] = 0
                if (found >= limit) return found
            }
        }
        return found
    }

    /** A finished sudoku is right: every cell filled and no rule broken. */
    fun sudokuSolved(cells: List<Int>, size: Int, boxRows: Int, boxCols: Int): Boolean {
        val a = cells.toIntArray()
        return a.size == size * size && a.indices.all { a[it] in 1..size && sudokuFits(a, it, a[it], size, boxRows, boxCols) }
    }

    // --- Ikki rang ----------------------------------------------------------------------------

    fun binary(level: Int, random: Random): Grid {
        val l = level.coerceIn(1, Brain.MAX_LEVEL)
        val size = if (l <= 4) 4 else 6
        val givens = if (size == 4) listOf(10, 8, 7, 6)[l - 1] else listOf(22, 20, 18, 16, 14, 12)[l - 5]
        val full = IntArray(size * size) { -1 }
        fillBinary(full, 0, size, random)
        val shown = full.copyOf()
        for (cell in (0 until size * size).shuffled(random)) {
            if (shown.count { it >= 0 } <= givens) break
            val keep = shown[cell]
            shown[cell] = -1
            if (binaryAnswers(shown.copyOf(), size, 2) != 1) shown[cell] = keep
        }
        return Grid(size, 0, 0, full.toList(), shown.indices.filter { shown[it] >= 0 }.toSet())
    }

    /** Whether [value] (0 or 1) can stand in [cell] of [cells] (-1 = empty) without breaking a rule. */
    fun binaryFits(cells: IntArray, cell: Int, value: Int, size: Int): Boolean {
        val row = cell / size
        val col = cell % size
        fun at(r: Int, c: Int): Int = if (r == row && c == col) value else cells[r * size + c]
        var inRow = 0
        var inCol = 0
        for (i in 0 until size) {
            if (at(row, i) == value) inRow++
            if (at(i, col) == value) inCol++
        }
        if (inRow > size / 2 || inCol > size / 2) return false
        // Three side by side, across or down, through this cell.
        for (start in (col - 2)..col) {
            if (start >= 0 && start + 2 < size && (0..2).all { at(row, start + it) == value }) return false
        }
        for (start in (row - 2)..row) {
            if (start >= 0 && start + 2 < size && (0..2).all { at(start + it, col) == value }) return false
        }
        return true
    }

    private fun fillBinary(cells: IntArray, at: Int, size: Int, random: Random): Boolean {
        if (at == cells.size) return true
        for (value in listOf(0, 1).shuffled(random)) {
            if (binaryFits(cells, at, value, size)) {
                cells[at] = value
                if (fillBinary(cells, at + 1, size, random)) return true
            }
        }
        cells[at] = -1
        return false
    }

    fun binaryAnswers(cells: IntArray, size: Int, limit: Int): Int {
        val at = cells.indexOf(-1)
        if (at < 0) return 1
        var found = 0
        for (value in 0..1) {
            if (binaryFits(cells, at, value, size)) {
                cells[at] = value
                found += binaryAnswers(cells, size, limit - found)
                cells[at] = -1
                if (found >= limit) return found
            }
        }
        return found
    }

    fun binarySolved(cells: List<Int>, size: Int): Boolean {
        val a = cells.toIntArray()
        return a.size == size * size && a.indices.all { a[it] in 0..1 && binaryFits(a, it, a[it], size) }
    }

    // --- Raqamli yoʻl -------------------------------------------------------------------------

    fun path(level: Int, random: Random): Trail {
        val l = level.coerceIn(1, Brain.MAX_LEVEL)
        val size = when {
            l <= 2 -> 4
            l <= 5 -> 5
            else -> 6
        }
        val numbers = listOf(7, 6, 8, 7, 6, 10, 9, 8, 7, 6)[l - 1]
        val line = line(size, random)
        // 1 on the first cell, the biggest number on the last, the rest spread along the line.
        val stops = sortedSetOf(0, line.size - 1)
        val inner = (1 until line.size - 1).shuffled(random)
        for (i in inner) {
            if (stops.size >= numbers) break
            if (stops.none { kotlin.math.abs(it - i) < 2 }) stops.add(i)
        }
        val marks = HashMap<Int, Int>()
        stops.forEachIndexed { n, i -> marks[line[i]] = n + 1 }
        return Trail(size, marks, line)
    }

    /** One line through every cell of a [size] × [size] board, cell to neighbouring cell. */
    fun line(size: Int, random: Random): List<Int> {
        repeat(30) {
            val start = random.nextInt(size * size)
            val seen = BooleanArray(size * size)
            val result = arrayListOf(start)
            seen[start] = true
            var steps = 0
            fun walk(): Boolean {
                if (result.size == size * size) return true
                if (++steps > 20_000) return false
                // Go first where there are fewest ways on, so the line does not leave a corner behind.
                val options = neighbours(result.last(), size).filter { !seen[it] }.shuffled(random)
                    .sortedBy { next -> neighbours(next, size).count { !seen[it] } }
                for (next in options) {
                    seen[next] = true
                    result.add(next)
                    if (walk()) return true
                    result.removeAt(result.size - 1)
                    seen[next] = false
                }
                return false
            }
            if (walk()) return result
        }
        // A snake, row by row: always a line, never needed in practice.
        return (0 until size).flatMap { r -> if (r % 2 == 0) (0 until size).map { r * size + it } else (size - 1 downTo 0).map { r * size + it } }
    }

    fun neighbours(cell: Int, size: Int): List<Int> {
        val row = cell / size
        val col = cell % size
        val result = ArrayList<Int>(4)
        if (row > 0) result.add(cell - size)
        if (row < size - 1) result.add(cell + size)
        if (col > 0) result.add(cell - 1)
        if (col < size - 1) result.add(cell + 1)
        return result
    }

    /**
     * Whether the child may step from the end of [drawn] onto [cell]: next to it, not yet on the
     * line, the next number when it has one, and the biggest number only as the very last cell.
     */
    fun pathStep(trail: Trail, drawn: List<Int>, cell: Int): Boolean {
        if (drawn.isEmpty()) return trail.marks[cell] == 1
        if (cell in drawn || cell !in neighbours(drawn.last(), trail.size)) return false
        val mark = trail.marks[cell] ?: return true
        val reached = drawn.mapNotNull { trail.marks[it] }.maxOrNull() ?: 0
        if (mark != reached + 1) return false
        return mark != trail.last || drawn.size == trail.size * trail.size - 1
    }

    /** A finished line is right: every cell once, neighbour to neighbour, the numbers in order. */
    fun pathSolved(trail: Trail, drawn: List<Int>): Boolean {
        if (drawn.size != trail.size * trail.size || drawn.toSet().size != drawn.size) return false
        val built = ArrayList<Int>()
        for (cell in drawn) {
            if (!pathStep(trail, built, cell)) return false
            built.add(cell)
        }
        return true
    }

    // --- Juftini top --------------------------------------------------------------------------

    /** How many pairs at [level], and the board's columns. */
    fun pairsAt(level: Int): Pair<Int, Int> = when (level.coerceIn(1, Brain.MAX_LEVEL)) {
        1, 2 -> 6 to 3
        3, 4 -> 8 to 4
        5, 6 -> 10 to 4
        7, 8 -> 12 to 4
        else -> 15 to 5
    }

    /**
     * The cards, face down in this order; each picture is a shape (0..3) × 5 + a colour (0..4),
     * and every picture is on two cards. From level 6 the pictures share shapes or colours more,
     * so they are harder to tell apart.
     */
    fun pairs(level: Int, random: Random): List<Int> {
        val (count, _) = pairsAt(level)
        val all = (0 until 4).flatMap { shape -> (0 until 5).map { color -> shape * 5 + color } }
        val pictures = if (level >= 6) {
            // Two or three shapes only: the child must look at shape and colour together.
            val shapes = (0 until 4).shuffled(random).take(if (count <= 10) 2 else 3)
            all.filter { it / 5 in shapes }.shuffled(random).take(count)
        } else {
            all.shuffled(random).take(count)
        }
        return (pictures + pictures).shuffled(random)
    }

    /** Juftini top: a few misses are part of the game; each miss beyond the number of pairs is a mistake. */
    fun pairMistakes(pairs: Int, misses: Int): Int = (misses - pairs).coerceAtLeast(0)
}
