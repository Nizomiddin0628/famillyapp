// Checks of Jumboqlar (Puzzles.kt has no Android in it):
//   kotlinc app/src/main/java/uz/famillyapp/child/Brain.kt app/src/main/java/uz/famillyapp/child/Puzzles.kt checks/PuzzlesTest.kt -d out
//   kotlin -cp out PuzzlesTestKt
import uz.famillyapp.child.*
import kotlin.random.Random

var failed = 0
fun check(name: String, ok: Boolean) { if (!ok) { failed++; println("FAIL: $name") } else println("ok: $name") }

fun main() {
    val random = Random(7)
    for (level in 1..10) {
        repeat(5) {
            val s = Puzzles.sudoku(level, random)
            val shown = IntArray(s.size * s.size) { if (it in s.given) s.solution[it] else 0 }
            check("sudoku $level is solved", Puzzles.sudokuSolved(s.solution, s.size, s.boxRows, s.boxCols))
            check("sudoku $level has one answer", Puzzles.sudokuAnswers(shown, s.size, s.boxRows, s.boxCols, 2) == 1)
            check("sudoku $level leaves cells to fill", s.given.size < s.size * s.size - 3)

            val b = Puzzles.binary(level, random)
            val start = IntArray(b.size * b.size) { if (it in b.given) b.solution[it] else -1 }
            check("binary $level is solved", Puzzles.binarySolved(b.solution, b.size))
            check("binary $level has one answer", Puzzles.binaryAnswers(start, b.size, 2) == 1)
            check("binary $level leaves cells to fill", b.given.size < b.size * b.size - 3)

            val t = Puzzles.path(level, random)
            check("path $level covers the board", t.line.size == t.size * t.size && t.line.toSet().size == t.line.size)
            check("path $level starts at 1 and ends at the biggest number", t.marks[t.line.first()] == 1 && t.marks[t.line.last()] == t.last)
            check("path $level answer is accepted", Puzzles.pathSolved(t, t.line))
            check("path $level numbers run 1..n", t.marks.values.sorted() == (1..t.last).toList())

            val cards = Puzzles.pairs(level, random)
            val (pairs, columns) = Puzzles.pairsAt(level)
            check("pairs $level: every picture twice", cards.size == pairs * 2 && cards.groupBy { it }.values.all { it.size == 2 })
            check("pairs $level: fits the board", cards.size % columns == 0 && cards.all { it in 0 until 20 })
        }
    }
    // A line that skips a number, goes back on itself or ends early is not accepted.
    val t = Puzzles.path(3, Random(1))
    check("a line that is not finished is not solved", !Puzzles.pathSolved(t, t.line.dropLast(1)))
    check("a line in the wrong direction is not solved", !Puzzles.pathSolved(t, t.line.reversed()))
    check("the first step must be on 1", !Puzzles.pathStep(t, emptyList(), t.line[1]) && Puzzles.pathStep(t, emptyList(), t.line[0]))
    val bigCell = t.marks.entries.first { it.value == t.last }.key
    check("the biggest number waits until the end", t.line.indexOf(bigCell) == t.line.size - 1)
    check("a far cell is not a step", !Puzzles.pathStep(t, listOf(t.line[0]), t.line.last()) || Puzzles.neighbours(t.line[0], t.size).contains(t.line.last()))
    // Scores.
    check("score: no mistakes is 10", Puzzles.score(0) == 10)
    check("score: 12 mistakes is 0", Puzzles.score(12) == 0)
    check("pairs: misses up to the pairs are free", Puzzles.pairMistakes(8, 8) == 0 && Puzzles.pairMistakes(8, 11) == 3)
    check("boards: pairs one, the rest two", Puzzles.boards(Brain.PAIRS) == 1 && Puzzles.boards(Brain.SUDOKU) == 2)
    // A broken sudoku is not solved.
    val s = Puzzles.sudoku(1, Random(3))
    val broken = s.solution.toMutableList().also { it[0] = it[1] }
    check("a broken sudoku is not solved", !Puzzles.sudokuSolved(broken, s.size, s.boxRows, s.boxCols))
    val b = Puzzles.binary(5, Random(3))
    val flipped = b.solution.toMutableList().also { it[0] = 1 - it[0] }
    check("a broken binary board is not solved", !Puzzles.binarySolved(flipped, b.size))

    if (failed > 0) { println("$failed check(s) failed"); kotlin.system.exitProcess(1) }
    println("All puzzle checks passed")
}
