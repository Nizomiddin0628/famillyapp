// Checks of Tartib bilan bos and Yulduz ushla (Arcade.kt has no Android in it):
//   kotlinc app/src/main/java/uz/famillyapp/child/Brain.kt app/src/main/java/uz/famillyapp/child/Arcade.kt checks/ArcadeTest.kt -d out
//   kotlin -cp out ArcadeTestKt
import uz.famillyapp.child.*
import kotlin.random.Random

var failed = 0
fun check(name: String, ok: Boolean) { if (!ok) { failed++; println("FAIL: $name") } else println("ok: $name") }

fun main() {
    // --- Tartib bilan bos ---
    for (level in 1..10) {
        val board = Arcade.orderBoard(level, Random(level.toLong()))
        val size = Arcade.orderSize(level)
        check("order $level: a $size × $size board", board.size == size && board.numbers.size == size * size)
        check("order $level: every number to tap is on the board once", board.numbers.sorted() == board.sequence.sorted() && board.numbers.toSet().size == board.numbers.size)
        check("order $level: the numbers are mixed up", board.numbers != board.sequence)
        check("order $level: the rule names the first and the last", Arcade.orderRule(board).contains(board.sequence.first().toString()) && Arcade.orderRule(board).contains(board.sequence.last().toString()))
    }
    check("order: bigger boards as the level grows", Arcade.orderSize(1) == 3 && Arcade.orderSize(4) == 4 && Arcade.orderSize(10) == 5)
    check("order: level 5 counts back", Arcade.orderBoard(5, Random(1)).sequence.let { it.first() == 16 && it.last() == 1 })
    check("order: level 8 counts by twos", Arcade.orderBoard(8, Random(1)).sequence.take(3) == listOf(2, 4, 6))
    check("order: score is 10 less the mistakes", Arcade.orderScore(0) == 10 && Arcade.orderScore(3) == 7 && Arcade.orderScore(15) == 0)

    // --- Yulduz ushla ---
    for (level in 1..10) {
        val items = Arcade.catchRound(level, Random(level * 11L))
        val cells = Arcade.catchSize(level) * Arcade.catchSize(level)
        check("catch $level: twenty things", items.size == Brain.ITEMS)
        check("catch $level: the first is a star", items.first().star)
        check("catch $level: stars and bombs", items.count { it.star } > items.count { !it.star } && items.any { !it.star })
        check("catch $level: in the holes", items.all { it.cell in 0 until cells })
        check("catch $level: never the same hole twice in a row", items.zipWithNext().all { (a, b) -> a.cell != b.cell })
        check("catch $level: a thing is up long enough to tap", items.all { it.showMs >= 600L && it.gapMs > it.showMs })
        check("catch $level: a round lasts at least the server's shortest",
            items.sumOf { it.gapMs } >= Brain.shortest(Brain.CATCH, Brain.ITEMS) * 1000L)
    }
    check("catch: shorter as the level grows", Arcade.catchRound(1, Random(1)).first().showMs > Arcade.catchRound(10, Random(1)).first().showMs)
    val star = CatchItem(0, true, 1_000L, 1_500L)
    val bomb = CatchItem(0, false, 1_000L, 1_500L)
    check("catch: a star tapped and a bomb left are right", Arcade.catchRight(star, true) && Arcade.catchRight(bomb, false))
    check("catch: a star missed and a bomb tapped are wrong", !Arcade.catchRight(star, false) && !Arcade.catchRight(bomb, true))
    check("catch and order are screen games", Brain.CATCH in Brain.ARCADE && Brain.ORDER in Brain.ARCADE && Brain.CATCH !in Brain.CAMERA)
    check("bubbles is a camera game", Brain.BUBBLES in Brain.CAMERA && Brain.BUBBLES in Brain.ALL)

    if (failed > 0) {
        println("$failed check(s) failed")
        kotlin.system.exitProcess(1)
    }
    println("All Arcade checks passed")
}
