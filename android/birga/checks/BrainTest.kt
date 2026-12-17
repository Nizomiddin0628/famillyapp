// Checks of the brain games (Brain.kt has no Android in it):
//   kotlinc app/src/main/java/uz/famillyapp/child/Brain.kt checks/BrainTest.kt -d out
//   kotlin -cp out BrainTestKt
import uz.famillyapp.child.*
import kotlin.random.Random

var failed = 0
fun check(name: String, ok: Boolean) { if (!ok) { failed++; println("FAIL: $name") } else println("ok: $name") }

/** "7 + 5", "6 × 4 − 3", "42 : 6" or a bare number, worked out the way school teaches (× and : first). */
fun value(text: String): Int {
    val parts = text.replace(" = ?", "").split(" ")
    if (parts.size == 1) return parts[0].toInt()
    var total = 0
    var sign = 1
    var term = parts[0].toInt()
    var i = 1
    while (i < parts.size) {
        val op = parts[i]
        val n = parts[i + 1].toInt()
        when (op) {
            "×" -> term *= n
            ":" -> { if (term % n != 0) return Int.MIN_VALUE; term /= n }
            "+", "−" -> { total += sign * term; sign = if (op == "+") 1 else -1; term = n }
        }
        i += 2
    }
    return total + sign * term
}

fun isPrime(n: Int) = n > 1 && (2 until n).none { n % it == 0 }

fun main() {
    // The same tables as the server (games/services.py).
    check("start levels", listOf(null, 4, 6, 7, 9, 11, 15).map { Brain.startLevel(it) } == listOf(3, 1, 2, 3, 5, 7, 8))
    check("up after 8 of 10", Brain.nextLevel(3, 8, 10) == 4 && Brain.nextLevel(3, 7, 10) == 3)
    check("down under half", Brain.nextLevel(3, 4, 10) == 2 && Brain.nextLevel(1, 0, 10) == 1 && Brain.nextLevel(10, 10, 10) == 10)
    check("every game has an age", Brain.ALL.all { Brain.fromAge(it) in 3..8 })
    check("a 5-year-old's games", Brain.suits(Brain.MEMORY, 5) && !Brain.suits(Brain.SUDOKU, 5) && Brain.suits(Brain.SUDOKU, null))
    val noRounds = emptyMap<String, Int>()
    check("harder games wait", !Brain.opens(Brain.CLOCK, 5, emptyMap(), noRounds))
    val played = mapOf(Brain.MEMORY to 3, Brain.COUNT to 3)
    val twice = mapOf(Brain.MEMORY to 4, Brain.COUNT to 2)
    check("mastered two games of the age", Brain.masteredCount(5, played, twice) == 2 && Brain.opens(Brain.CLOCK, 5, played, twice))
    check("one is not enough", !Brain.opens(Brain.CLOCK, 5, mapOf(Brain.MEMORY to 3, Brain.COUNT to 2), twice))
    check("unplayed games do not count", Brain.masteredCount(5, played, mapOf(Brain.MEMORY to 1)) == 1)
    val ordered = Brain.order(Brain.ALL, 5, noRounds)
    check("age games first", ordered.takeWhile { Brain.suits(it, 5) }.size == Brain.ALL.count { Brain.suits(it, 5) } && ordered.first() == Brain.FREEZE)
    check("points", listOf(1 to 6, 1 to 7, 1 to 10, 5 to 8, 10 to 10).map { Brain.points(it.first, it.second, 10) } == listOf(0, 2, 3, 3, 5))

    var bad = ArrayList<String>()
    for (level in 1..Brain.MAX_LEVEL) {
        for (seed in 0 until 300) {
            val r = Random(seed * 31 + level)
            for (game in Brain.GAMES - Brain.MEMORY) {
                val q = Brain.question(game, level, r)
                val where = "$game level $level seed $seed"
                if (q.answer !in q.options.indices) { bad.add("$where: no answer"); continue }
                if (q.options.size != q.options.distinct().size && game != Brain.ODD && game != Brain.COMPARE) bad.add("$where: options repeat")
                when (game) {
                    Brain.COUNT -> {
                        val right = value(q.prompt)
                        if (q.options[q.answer].text.toInt() != right) bad.add("$where: ${q.prompt} is not ${q.options[q.answer].text}")
                        if (q.options.any { it.text.toInt() < 0 }) bad.add("$where: below zero")
                        if (q.options.size != 4) bad.add("$where: not four options")
                    }
                    Brain.NEXT -> {
                        val shown = q.prompt.removeSuffix(", ?").split(", ").map { it.toInt() }
                        if (shown.size < 4) bad.add("$where: too short")
                        if (q.options.count { it.text == q.options[q.answer].text } != 1) bad.add("$where: answer twice")
                    }
                    Brain.ODD -> {
                        val others = q.options.filterIndexed { i, _ -> i != q.answer }
                        val one = q.options[q.answer]
                        if (q.options.size != 4) bad.add("$where: not four")
                        if (level <= 4) {
                            val shape = others.map { it.shape }.distinct().size == 1 && one.shape != others[0].shape
                            val color = others.map { it.color }.distinct().size == 1 && one.color != others[0].color
                            // Only one rule may fit, or the child could be right with another answer.
                            if (!shape && !color) bad.add("$where: no rule")
                            if (level >= 2 && shape && color) bad.add("$where: two rules")
                            for (i in q.options.indices) {
                                if (i == q.answer) continue
                                val rest = q.options.filterIndexed { j, _ -> j != i }
                                val s = rest.map { it.shape }.distinct().size == 1 && q.options[i].shape != rest[0].shape
                                val c = rest.map { it.color }.distinct().size == 1 && q.options[i].color != rest[0].color
                                if (s || c) bad.add("$where: another answer also fits")
                            }
                        } else {
                            val n = others.map { it.text.toInt() }
                            val x = one.text.toInt()
                            val fits: (Int) -> Boolean = when (level) {
                                5 -> { v -> v % 2 == n[0] % 2 }
                                6 -> { v -> v % 5 == 0 }
                                7 -> { v -> v % 3 == 0 }
                                8 -> { v -> v % 4 == 0 }
                                9 -> { v -> isPrime(v) }
                                else -> { v -> (1..10).any { it * it == v } }
                            }
                            if (!n.all(fits) || fits(x)) bad.add("$where: $n and $x")
                            if ((n + x).distinct().size != 4) bad.add("$where: numbers repeat")
                        }
                    }
                    Brain.COLORS -> {
                        if (q.options[q.answer].color != q.ink) bad.add("$where: answer is not the ink")
                        if (level >= 3 && q.word == q.ink) bad.add("$where: word matches the ink")
                        if (q.options.none { it.color == q.word }) bad.add("$where: word not among the colours")
                        if (q.options.any { it.color !in 0 until Brain.COLOR_COUNT }) bad.add("$where: unknown colour")
                    }
                    Brain.CLOCK -> {
                        fun minutes(t: String): Int { val (h, m) = t.split(":").map { it.toInt() }; return (h % 12) * 60 + m }
                        if (q.clock !in 0 until 720) bad.add("$where: clock ${q.clock}")
                        if (minutes(q.options[q.answer].text) != (q.clock + q.plus) % 720) bad.add("$where: ${q.clock}+${q.plus} is not ${q.options[q.answer].text}")
                        if (q.options.size != 4) bad.add("$where: not four options")
                        if (q.options.any { minutes(it.text) !in 0 until 720 || !Regex("([1-9]|1[0-2]):[0-5][0-9]").matches(it.text) }) bad.add("$where: odd time")
                        if (level <= 6 && q.plus != 0 || level >= 7 && q.plus <= 0) bad.add("$where: plus ${q.plus}")
                    }
                    Brain.MONEY -> {
                        val right = q.notes.sum() - q.price
                        if (q.options[q.answer].text.replace(" ", "").toInt() != right) bad.add("$where: ${q.notes} - ${q.price}")
                        if (right <= 0 || q.notes.isEmpty()) bad.add("$where: nothing to count")
                        if (q.options.size != 4 || q.options.any { it.text.replace(" ", "").toInt() <= 0 }) bad.add("$where: options")
                        if (level >= 6 && q.price <= 0) bad.add("$where: no price")
                    }
                    Brain.ARROWS -> {
                        val row = q.prompt.split(" ")
                        if (row.size % 2 != 1 || row[row.size / 2] != Brain.ARROW[q.answer]) bad.add("$where: ${q.prompt}")
                        if (q.options.size != (if (level <= 3) 2 else 4)) bad.add("$where: options")
                    }
                    Brain.COMPARE -> {
                        val l = value(q.options[0].text)
                        val rr = value(q.options[2].text)
                        val right = if (l > rr) 0 else if (l == rr) 1 else 2
                        if (q.answer != right || q.options[1].text != "=") bad.add("$where: ${q.options[0].text} ? ${q.options[2].text}")
                        if (l < 0 || rr < 0) bad.add("$where: below zero")
                    }
                }
            }
            for (board in Brain.boards(level, r)) {
                if (board.lit.size < 3 || board.lit.size > board.size * board.size / 2 + 1) bad.add("memory level $level: ${board.lit.size} of ${board.size}")
                if (board.lit.any { it !in 0 until board.size * board.size }) bad.add("memory level $level: off the board")
            }
        }
    }
    bad.take(20).forEach { println("  $it") }
    check("every question has one right answer", bad.isEmpty())

    val round = Brain.round(Brain.COUNT, 1, Random(5))
    check("a round is ten", round.size == Brain.QUESTIONS)
    check("no two in a row are the same", round.zipWithNext().none { (a, b) -> a.prompt == b.prompt })
    check("five boards", Brain.boards(1, Random(1)).size == Brain.BOARDS && Brain.total(Brain.MEMORY) == 5)
    check("levels harder: bigger boards", Brain.boards(10, Random(1))[0].size > Brain.boards(1, Random(1))[0].size)
    check("equal comes up in compare", (0 until 200).any { Brain.question(Brain.COMPARE, 4, Random(it)).answer == 1 })
    check("not too fast", Brain.shortest(Brain.MEMORY, 5) == 10 && Brain.shortest(Brain.COUNT, 10) == 10)
    check("times read as on a wall clock", Brain.time(0) == "12:00" && Brain.time(65) == "1:05" && Brain.time(719) == "11:59" && Brain.time(725) == "12:05")
    check("soʻm with spaces", Brain.sum(500) == "500" && Brain.sum(12500) == "12 500" && Brain.sum(200000) == "200 000" && Brain.sum(1250000) == "1 250 000")
    check("arrows sometimes disagree", (0 until 200).any { val q = Brain.question(Brain.ARROWS, 5, Random(it)); q.prompt.split(" ").distinct().size > 1 })
    check("boards and moves count two seconds a step", Brain.shortest(Brain.SUDOKU, 10) == 20 && Brain.shortest(Brain.RUNNER, 20) == 40)
    check("every game listed once", Brain.ALL.size == Brain.ALL.distinct().size && Brain.ALL.size == 21)

    if (failed > 0) { println("$failed failed"); kotlin.system.exitProcess(1) }
    println("all ok")
}
