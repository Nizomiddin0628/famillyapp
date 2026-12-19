// Checks of the weak-subject rules (Focus.kt has no Android in it):
//   kotlinc app/src/main/java/uz/famillyapp/child/Brain.kt app/src/main/java/uz/famillyapp/child/Focus.kt checks/FocusTest.kt -d out
//   kotlin -cp out FocusTestKt
import uz.famillyapp.child.*

var failed = 0
fun check(name: String, ok: Boolean) { if (!ok) { failed++; println("FAIL: $name") } else println("ok: $name") }

fun main() {
    check("marks 2, 3, 4 share 59, 30, 11 (as on the server)", Focus.shares(listOf(2.0, 3.0, 4.0)) == listOf(59, 30, 11))
    check("shares add up to 100", Focus.shares(listOf(2.4, 3.7, 4.1, 5.0)).sum() == 100)
    check("no subjects, no shares", Focus.shares(emptyList()).isEmpty())
    check("the parents' mark first", Focus.level(3, 4.8, false) == 3.0)
    check("then the average", Focus.level(null, 4.2, false) == 4.2)
    check("nothing known: 4.5", Focus.level(null, null, false) == Focus.DEFAULT_LEVEL)
    check("not interested: one lower, not under 2", Focus.level(3, null, true) == 2.0 && Focus.level(2, null, true) == 2.0)
    check("split keeps the total", Focus.split(listOf(59.0, 30.0, 11.0), 24) == listOf(14, 7, 3))
    val boosts = Focus.boosts(listOf(Triple("Matematika", "math", 3.0), Triple("Informatika", "informatics", 2.0), Triple("Fizika", "physics", 5.0)))
    check("the weakest subject names the shared game", boosts[Brain.SUDOKU] == "Informatika")
    check("a weak subject's games come", boosts[Brain.COUNT] == "Matematika")
    check("a strong subject gives none", Brain.CLOCK in boosts && boosts[Brain.CLOCK] == "Matematika")
    check("every game named is a real game", listOf("math", "informatics", "physics", "native", "nature", "other").flatMap { Focus.games(it) }.all { it in Brain.ALL })

    if (failed > 0) {
        println("$failed check(s) failed")
        kotlin.system.exitProcess(1)
    }
    println("All Focus checks passed")
}
