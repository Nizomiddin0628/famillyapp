package uz.famillyapp.child

import kotlin.random.Random

/**
 * Aql oʻyinlari: Birga's own short brain games. This file makes the questions and holds the rules
 * for levels and points; it has no Android in it, so checks/BrainTest.kt runs it on CI.
 *
 * Nine games, each with levels 1 to 10:
 * - count (Tez hisob): sums, then times tables, then two steps.
 * - next (Davomini top): what comes next in a row of numbers.
 * - odd (Ortiqchasini top): which of four does not belong, first shapes and colours, then numbers.
 * - memory (Yodda tut): some squares of a board light up for a moment; tap the same squares.
 * - colors (Rang va soʻz): a colour's name printed in another colour; tap the colour of the letters.
 * - compare (Qaysi biri katta): which side is bigger, or are they equal.
 * - clock (Soatni oʻqi): what time the clock shows; later, what time it will be after a while.
 * - money (Pul sanash): how much the notes come to; later, the change from a price.
 * - arrows (Strelkalar): where the middle arrow points, whatever its neighbours do.
 *
 * A round is 10 questions (5 boards in the memory game). 8 right goes one level up, under half goes
 * one down. The server keeps the same rules (games/services.py) and decides the points.
 */
data class Choice(
    val text: String = "",
    /** Ortiqchasini top: 0 circle, 1 square, 2 triangle, 3 diamond; -1 = no shape. */
    val shape: Int = -1,
    /** An index into the game colours; -1 = none. */
    val color: Int = -1,
)

data class Question(
    /** What is asked: "7 + 5 = ?", "2, 4, 6, ?"; empty when the picture or the choices say it. */
    val prompt: String,
    val options: List<Choice>,
    /** The index of the right option. */
    val answer: Int,
    /** Rang va soʻz: the colour whose name is printed, and the colour it is printed in. */
    val word: Int = -1,
    val ink: Int = -1,
    /** Seconds to answer; 0 = no hurry. */
    val seconds: Int = 0,
    /** Soatni oʻqi: the time the clock shows, in minutes after 12:00 (0 to 719); -1 = no clock. */
    val clock: Int = -1,
    /** Soatni oʻqi: what time it will be this many minutes later (0 = the time shown). */
    val plus: Int = 0,
    /** Pul sanash: the notes and coins shown, in soʻm. */
    val notes: List<Int> = emptyList(),
    /** Pul sanash: the price paid with [notes]; the answer is the change. 0 = count the notes. */
    val price: Int = 0,
)

/** Yodda tut: a [size] × [size] board; the [lit] squares show for [showMs], then the child taps them. */
data class Board(val size: Int, val lit: Set<Int>, val showMs: Long)

object Brain {
    const val COUNT = "count"
    const val NEXT = "next"
    const val ODD = "odd"
    const val MEMORY = "memory"
    const val COLORS = "colors"
    const val COMPARE = "compare"
    const val CLOCK = "clock"
    const val MONEY = "money"
    const val ARROWS = "arrows"
    val GAMES = listOf(COUNT, NEXT, ODD, MEMORY, COLORS, COMPARE, CLOCK, MONEY, ARROWS)

    /** Harakatli oʻyinlar (Moves.kt): the camera sees the child move, or the phone hears the answer. */
    const val HANDS = "hands"
    const val SIMON = "simon"
    const val VOICE = "voice"
    /** Yoʻlak poygasi (Runner.kt) and Toʻxta-yur (Moves.kt): the whole body moves. */
    const val RUNNER = "runner"
    const val FREEZE = "freeze"
    /** Pufaklarni yor (Moves.kt): bubbles come up around the child; the hands pop them. */
    const val BUBBLES = "bubbles"
    /** Ninja chaqqonligi (Moves.kt): hit the stars that fly past, duck and step away from the bombs. */
    const val NINJA = "ninja"
    /** Shakl devori (Moves.kt): a wall comes with a hole in a body's shape; the child takes that shape. */
    const val WALL = "wall"
    /**
     * Aytganimni qil (SIMON) and Toʻxta-yur (FREEZE) are no longer on the lists: too plain, they made
     * way for Ninja chaqqonligi and Shakl devori. Their codes stay for the rounds already played.
     */
    val MOVING = listOf(HANDS, VOICE, RUNNER, BUBBLES, NINJA, WALL)
    /** The games played with the camera, on their own list («Kamera bilan»): the rest are played on the screen. */
    val CAMERA = listOf(NINJA, WALL, BUBBLES, HANDS, RUNNER)

    /** Jumboqlar (Puzzles.kt): two boards a round; 10 less one for each mistake is the score. */
    const val SUDOKU = "sudoku"
    const val BINARY = "binary"
    const val PATH = "path"
    const val PAIRS = "pairs"
    val PUZZLES = listOf(SUDOKU, BINARY, PATH, PAIRS)

    /** Tezkor oʻyinlar (Arcade.kt): taps against the clock. */
    const val ORDER = "order"
    const val CATCH = "catch"
    val ARCADE = listOf(ORDER, CATCH)

    /** Every game the server knows, for levels and the parents' report. */
    val ALL = GAMES + PUZZLES + ARCADE + MOVING

    const val MAX_LEVEL = 10
    const val QUESTIONS = 10
    const val BOARDS = 5
    /** Red, blue, green, yellow, purple (the screens draw them; the names are in GameActivity). */
    const val COLOR_COUNT = 5
    const val SHAPES = 4

    /** Yoʻlak poygasi: obstacles in one run. */
    const val OBSTACLES = 20
    /** Yulduz ushla and Pufaklarni yor: things that come up in one round. */
    const val ITEMS = 20

    fun total(game: String): Int = when (game) {
        MEMORY -> BOARDS
        RUNNER -> OBSTACLES
        CATCH, BUBBLES, NINJA -> ITEMS
        else -> QUESTIONS
    }

    /** Where a child starts in every game. The same table is on the server. */
    fun startLevel(age: Int?): Int {
        if (age == null) return 3
        for ((upto, level) in listOf(5 to 1, 6 to 2, 7 to 3, 8 to 4, 9 to 5, 10 to 6, 12 to 7)) {
            if (age <= upto) return level
        }
        return 8
    }

    /**
     * The youngest age each game is made for. A game for older children waits until the child
     * has mastered [MASTERED_TO_OPEN] of the games for their age (see [opens]).
     */
    private val FROM_AGE = mapOf(
        FREEZE to 3, WALL to 3, ODD to 4, MEMORY to 4, HANDS to 4, SIMON to 4, PAIRS to 4, CATCH to 4, BUBBLES to 4,
        COUNT to 5, COMPARE to 5, RUNNER to 5, ORDER to 5, NINJA to 5,
        NEXT to 6, ARROWS to 6, VOICE to 6, PATH to 6,
        COLORS to 7, CLOCK to 7, MONEY to 7, SUDOKU to 7,
        BINARY to 8,
    )
    const val MASTERED_TO_OPEN = 2

    fun fromAge(game: String): Int = FROM_AGE[game] ?: 6

    /** Made for this age (an unknown age suits every game). */
    fun suits(game: String, age: Int?): Boolean = age == null || age >= fromAge(game)

    /** The child has mastered a game: two levels above where children of that age start, or the top. */
    fun mastered(level: Int, age: Int?): Boolean = level >= minOf(startLevel(age) + 2, MAX_LEVEL)

    /** How many of the games for this age the child has mastered (only games played count). */
    fun masteredCount(age: Int?, levels: Map<String, Int>, rounds: Map<String, Int>): Int =
        ALL.count { suits(it, age) && (rounds[it] ?: 0) > 0 && mastered(levels[it] ?: 0, age) }

    /** A game may be played: made for the age, or the child mastered enough of those. */
    fun opens(game: String, age: Int?, levels: Map<String, Int>, rounds: Map<String, Int>): Boolean =
        suits(game, age) || masteredCount(age, levels, rounds) >= MASTERED_TO_OPEN

    /** Games for the age first (the youngest first, then the one played least), then the harder ones. */
    fun order(games: List<String>, age: Int?, rounds: Map<String, Int>): List<String> =
        games.sortedWith(compareBy<String>({ if (suits(it, age)) 0 else 1 }, { fromAge(it) }, { rounds[it] ?: 0 }))

    fun nextLevel(level: Int, correct: Int, total: Int): Int = when {
        total <= 0 -> level
        correct * 10 >= total * 8 -> minOf(MAX_LEVEL, level + 1)
        correct * 2 < total -> maxOf(1, level - 1)
        else -> level
    }

    fun passed(correct: Int, total: Int): Boolean = total > 0 && correct * 10 >= total * 7

    /** What the round is worth before the parents' daily limit. */
    fun points(level: Int, correct: Int, total: Int): Int =
        if (!passed(correct, total)) 0 else 2 + (level - 1) / 4 + (if (correct == total) 1 else 0)

    /** A round faster than this many seconds earns nothing (no one reads, moves or speaks that fast). */
    fun shortest(game: String, total: Int): Int = total * (if (game == MEMORY || game in MOVING || game in PUZZLES) 2 else 1)

    /** Ten questions of one game; two questions in a row are never the same. */
    fun round(game: String, level: Int, random: Random): List<Question> {
        val result = ArrayList<Question>()
        while (result.size < QUESTIONS) {
            var question = question(game, level, random)
            var tries = 0
            while (tries < 8 && result.isNotEmpty() && same(result.last(), question)) {
                question = question(game, level, random)
                tries++
            }
            result.add(question)
        }
        return result
    }

    private fun same(a: Question, b: Question) = a.prompt == b.prompt && a.options.toSet() == b.options.toSet() &&
        a.word == b.word && a.ink == b.ink && a.clock == b.clock && a.notes == b.notes

    fun question(game: String, level: Int, random: Random): Question {
        val l = level.coerceIn(1, MAX_LEVEL)
        return when (game) {
            COUNT -> count(l, random)
            NEXT -> next(l, random)
            ODD -> odd(l, random)
            COLORS -> colors(l, random)
            CLOCK -> clock(l, random)
            MONEY -> money(l, random)
            ARROWS -> arrows(l, random)
            else -> compare(l, random)
        }
    }

    fun boards(level: Int, random: Random): List<Board> {
        val l = level.coerceIn(1, MAX_LEVEL)
        val size = when {
            l <= 3 -> 3
            l <= 7 -> 4
            else -> 5
        }
        val lit = listOf(3, 4, 5, 5, 6, 7, 8, 8, 9, 10)[l - 1]
        val show = if (l <= 4) 2_000L else 1_500L
        return List(BOARDS) { Board(size, (0 until size * size).shuffled(random).take(lit).toSet(), show) }
    }

    // --- Tez hisob ------------------------------------------------------------------------

    private fun count(level: Int, r: Random): Question {
        val (text, value) = when (level) {
            1 -> { val a = r.nextInt(1, 6); val b = r.nextInt(1, 6); "$a + $b" to a + b }
            2 -> { val a = r.nextInt(2, 11); val b = r.nextInt(1, 10); "$a + $b" to a + b }
            3 -> plusMinus(r, 20)
            4 -> plusMinus(r, 50)
            5 -> plusMinus(r, 100)
            6 -> times(r, 2, 6)
            7 -> times(r, 3, 10)
            8 -> if (r.nextBoolean()) {
                val b = r.nextInt(2, 10)
                val c = r.nextInt(2, 10)
                "${b * c} : $b" to c
            } else {
                times(r, 3, 10)
            }
            9 -> { val a = r.nextInt(2, 10); val b = r.nextInt(2, 10); val c = r.nextInt(1, 30); "$a × $b + $c" to a * b + c }
            else -> { val a = r.nextInt(3, 10); val b = r.nextInt(3, 10); val c = r.nextInt(1, a * b); "$a × $b − $c" to a * b - c }
        }
        return numbers("$text = ?", value, r)
    }

    private fun plusMinus(r: Random, max: Int): Pair<String, Int> = if (r.nextBoolean()) {
        val a = r.nextInt(1, max)
        val b = r.nextInt(1, max - a + 1)
        "$a + $b" to a + b
    } else {
        val a = r.nextInt(2, max + 1)
        val b = r.nextInt(1, a)
        "$a − $b" to a - b
    }

    private fun times(r: Random, from: Int, until: Int): Pair<String, Int> {
        val a = r.nextInt(from, until)
        val b = r.nextInt(2, 10)
        return "$a × $b" to a * b
    }

    /** Four numbers: the answer and three close to it, in a random order. */
    private fun numbers(prompt: String, value: Int, r: Random): Question {
        val near = listOf(1, 2, 3, 10, -1, -2, -3, -10).map { value + it }.filter { it >= 0 && it != value }.distinct().shuffled(r).take(3)
        val all = (near + value).shuffled(r)
        return Question(prompt, all.map { Choice(text = it.toString()) }, all.indexOf(value))
    }

    // --- Davomini top ---------------------------------------------------------------------

    private fun next(level: Int, r: Random): Question {
        val terms: List<Int> = when (level) {
            1 -> { val s = r.nextInt(1, 6); val d = r.nextInt(1, 3); List(5) { s + it * d } }
            2 -> { val s = r.nextInt(1, 10); val d = r.nextInt(2, 6); List(5) { s + it * d } }
            3 -> { val d = r.nextInt(2, 6); val s = r.nextInt(4 * d + 1, 4 * d + 20); List(5) { s - it * d } }
            4 -> { val s = r.nextInt(10, 50); val d = r.nextInt(5, 12); List(5) { s + it * d } }
            5 -> { val s = r.nextInt(1, 4); List(5) { s shl it } }
            6 -> {
                // Two steps in turn: +2, +5, +2, +5...
                val s = r.nextInt(1, 10)
                val a = r.nextInt(1, 5)
                val b = r.nextInt(5, 10)
                val list = arrayListOf(s)
                for (i in 1 until 6) list.add(list.last() + if (i % 2 == 1) a else b)
                list
            }
            7 -> {
                // The step grows by one: +1, +2, +3...
                val s = r.nextInt(1, 10)
                val k = r.nextInt(1, 3)
                val list = arrayListOf(s)
                for (i in 1 until 6) list.add(list.last() + k + i - 1)
                list
            }
            8 -> if (r.nextBoolean()) {
                val n = r.nextInt(1, 6)
                List(5) { (n + it) * (n + it) }
            } else {
                val s = r.nextInt(1, 3)
                var power = 1
                List(5) { (s * power).also { power *= 3 } }
            }
            9 -> {
                // Two rows woven together: one goes up, the other goes down.
                val a = r.nextInt(1, 10)
                val b = r.nextInt(20, 40)
                val up = r.nextInt(2, 5)
                val down = r.nextInt(1, 4)
                List(7) { if (it % 2 == 0) a + (it / 2) * up else b - (it / 2) * down }
            }
            else -> {
                // Each number is the sum of the two before it.
                val list = arrayListOf(r.nextInt(1, 5), r.nextInt(1, 5))
                while (list.size < 7) list.add(list[list.size - 1] + list[list.size - 2])
                list
            }
        }
        val prompt = terms.dropLast(1).joinToString(", ") + ", ?"
        return numbers(prompt, terms.last(), r)
    }

    // --- Ortiqchasini top -----------------------------------------------------------------

    private fun odd(level: Int, r: Random): Question {
        if (level <= 4) return shapes(level, r)
        val (members, others) = when (level) {
            5 -> {
                val even = (1..50).filter { it % 2 == 0 }
                val odd = (1..50).filter { it % 2 == 1 }
                if (r.nextBoolean()) even to odd else odd to even
            }
            6 -> (5..50 step 5).toList() to (1..50).filter { it % 5 != 0 }
            7 -> (3..60 step 3).toList() to (1..60).filter { it % 3 != 0 }
            8 -> (4..80 step 4).toList() to (1..80).filter { it % 4 != 0 }
            9 -> listOf(2, 3, 5, 7, 11, 13, 17, 19, 23, 29, 31, 37, 41, 43, 47) to listOf(9, 15, 21, 25, 27, 33, 35, 39, 45, 49)
            else -> (1..10).map { it * it } to (2..99).filter { n -> (1..10).none { it * it == n } }
        }
        val three = members.shuffled(r).take(3)
        val one = others.random(r)
        val all = (three + one).shuffled(r)
        return Question("", all.map { Choice(text = it.toString()) }, all.indexOf(one))
    }

    /**
     * Level 1: three alike, one of another shape. 2: three of one shape in three colours, one other
     * shape. 3: three of one colour in three shapes, one other colour. 4: either, at random.
     */
    private fun shapes(level: Int, r: Random): Question {
        val byShape = when (level) {
            1, 2 -> true
            3 -> false
            else -> r.nextBoolean()
        }
        val shapeOrder = (0 until SHAPES).shuffled(r)
        val colorOrder = (0 until COLOR_COUNT).shuffled(r)
        val three: List<Choice>
        val one: Choice
        if (level == 1) {
            three = List(3) { Choice(shape = shapeOrder[0], color = colorOrder[0]) }
            one = Choice(shape = shapeOrder[1], color = colorOrder[0])
        } else if (byShape) {
            three = List(3) { Choice(shape = shapeOrder[0], color = colorOrder[it]) }
            one = Choice(shape = shapeOrder[1], color = colorOrder[3])
        } else {
            three = List(3) { Choice(shape = shapeOrder[it], color = colorOrder[0]) }
            one = Choice(shape = shapeOrder[3], color = colorOrder[1])
        }
        val all = (three + one).shuffled(r)
        return Question("", all, all.indexOf(one))
    }

    // --- Rang va soʻz ---------------------------------------------------------------------

    private fun colors(level: Int, r: Random): Question {
        val count = when {
            level <= 3 -> 3
            level <= 6 -> 4
            else -> 5
        }
        val palette = (0 until COLOR_COUNT).shuffled(r).take(count)
        val ink = palette[0]
        // At first the word sometimes matches its colour; from level 3 it never does.
        val word = if (level <= 2 && r.nextBoolean()) ink else palette[1]
        val options = palette.shuffled(r)
        val seconds = when (level) {
            in 1..6 -> 0
            7 -> 5
            8 -> 4
            else -> 3
        }
        return Question("", options.map { Choice(color = it) }, options.indexOf(ink), word = word, ink = ink, seconds = seconds)
    }

    // --- Qaysi biri katta -----------------------------------------------------------------

    private fun compare(level: Int, r: Random): Question {
        val left = side(level, r)
        var right = side(level, r)
        // About one in five is equal, so "=" is a real answer.
        if (r.nextInt(5) == 0) right = left.second.toString() to left.second
        val answer = when {
            left.second > right.second -> 0
            left.second == right.second -> 1
            else -> 2
        }
        return Question("", listOf(Choice(text = left.first), Choice(text = "="), Choice(text = right.first)), answer)
    }

    private fun side(level: Int, r: Random): Pair<String, Int> = when (level) {
        1 -> r.nextInt(1, 21).let { it.toString() to it }
        2 -> r.nextInt(10, 100).let { it.toString() to it }
        3 -> { val a = r.nextInt(1, 11); val b = r.nextInt(1, 11); "$a + $b" to a + b }
        4 -> plusMinus(r, 30)
        5 -> plusMinus(r, 100)
        6 -> times(r, 2, 6)
        7 -> times(r, 2, 10)
        8 -> if (r.nextBoolean()) times(r, 3, 10) else plusMinus(r, 100)
        9 -> { val a = r.nextInt(2, 10); val b = r.nextInt(2, 10); val c = r.nextInt(1, 20); "$a × $b + $c" to a * b + c }
        else -> if (r.nextBoolean()) {
            val a = r.nextInt(3, 10)
            val b = r.nextInt(3, 10)
            val c = r.nextInt(1, a * b)
            "$a × $b − $c" to a * b - c
        } else {
            val b = r.nextInt(2, 10)
            val c = r.nextInt(2, 10)
            "${b * c} : $b" to c
        }
    }

    // --- Soatni oʻqi ----------------------------------------------------------------------

    /** "3:05": the hour 1 to 12 and the minutes, as a clock on the wall is read. */
    fun time(minutes: Int): String {
        val m = ((minutes % 720) + 720) % 720
        val hour = if (m / 60 == 0) 12 else m / 60
        return "$hour:${(m % 60).toString().padStart(2, '0')}"
    }

    private fun clock(level: Int, r: Random): Question {
        val step = when (level) {
            1 -> 60
            2 -> 30
            3 -> 15
            4, 5 -> 5
            6 -> 1
            else -> 5
        }
        val shown = r.nextInt(720 / step) * step
        val plus = when (level) {
            in 1..6 -> 0
            7 -> listOf(15, 30, 60).random(r)
            8 -> listOf(45, 90, 120).random(r)
            9 -> r.nextInt(1, 12) * 5
            else -> r.nextInt(13, 36) * 5
        }
        val answer = shown + plus
        val hour = (answer / 60) % 12
        val minute = answer % 60
        // The mistakes children make: the hands swapped, an hour off, the minutes a little off.
        val tries = arrayListOf(answer + 60, answer - 60, answer + if (level <= 3) 30 else 5, answer - if (level <= 3) 15 else 5)
        if (minute % 5 == 0) {
            val swapped = (minute / 5 % 12) * 60 + hour * 5
            if (level >= 3) tries.add(0, swapped)
        }
        if (level >= 7) tries.add(0, shown)
        val wrong = tries.map { ((it % 720) + 720) % 720 }.filter { it != answer % 720 }.distinct().take(3)
        val all = (wrong + answer % 720).shuffled(r)
        return Question("", all.map { Choice(text = time(it)) }, all.indexOf(answer % 720), clock = shown, plus = plus)
    }

    // --- Pul sanash -----------------------------------------------------------------------

    /** 12500 -> "12 500": soʻm are written with a space between the thousands. */
    fun sum(value: Int): String {
        val digits = value.toString()
        val groups = ArrayList<String>()
        var end = digits.length
        while (end > 0) {
            groups.add(0, digits.substring(maxOf(0, end - 3), end))
            end -= 3
        }
        return groups.joinToString(" ")
    }

    private fun money(level: Int, r: Random): Question {
        val kinds = when (level) {
            1 -> listOf(1_000, 2_000)
            2 -> listOf(1_000, 2_000, 5_000)
            3 -> listOf(1_000, 2_000, 5_000, 10_000)
            4 -> listOf(500, 1_000, 5_000, 10_000, 20_000)
            5 -> listOf(500, 1_000, 2_000, 5_000, 10_000, 20_000, 50_000)
            6 -> listOf(1_000, 2_000, 5_000, 10_000)
            7 -> listOf(5_000, 10_000, 20_000)
            8 -> listOf(10_000, 20_000, 50_000)
            9 -> listOf(10_000, 50_000, 100_000)
            else -> listOf(50_000, 100_000, 200_000)
        }
        if (level <= 5) {
            val count = when (level) {
                1 -> r.nextInt(2, 4)
                2 -> r.nextInt(2, 5)
                3 -> r.nextInt(3, 5)
                else -> r.nextInt(3, 6)
            }
            val notes = List(count) { kinds.random(r) }.sortedDescending()
            val total = notes.sum()
            return money(total, kinds.minOrNull() ?: 1_000, r, notes, 0)
        }
        // A price and the notes it was paid with: how much change comes back.
        val unit = if (level <= 7) 1_000 else 500
        var notes = List(r.nextInt(1, 3)) { kinds.random(r) }
        while (notes.sum() <= unit) notes = notes + kinds.random(r)
        notes = notes.sortedDescending()
        val paid = notes.sum()
        val price = (paid - unit * r.nextInt(1, (paid / unit).coerceAtMost(40).coerceAtLeast(2))).coerceAtLeast(unit)
        return money(paid - price, unit, r, notes, price)
    }

    private fun money(answer: Int, unit: Int, r: Random, notes: List<Int>, price: Int): Question {
        val near = listOf(unit, -unit, 2 * unit, -2 * unit, 5 * unit, -5 * unit, 10 * unit, -10 * unit)
            .map { answer + it }.filter { it > 0 && it != answer }.distinct().shuffled(r).take(3)
        val all = (near + answer).shuffled(r)
        return Question("", all.map { Choice(text = sum(it)) }, all.indexOf(answer), notes = notes, price = price)
    }

    // --- Strelkalar -----------------------------------------------------------------------

    /** Left, right, up, down. */
    val ARROW = listOf("←", "→", "↑", "↓")

    private fun arrows(level: Int, r: Random): Question {
        val directions = if (level <= 3) 2 else 4
        val length = if (level <= 1) 3 else if (level <= 6) 5 else 7
        val middle = r.nextInt(directions)
        // At first the neighbours mostly agree with the middle; later they mostly do not.
        val agree = r.nextInt(10) < (if (level <= 2) 5 else 3)
        val others = if (agree) middle else (0 until directions).filter { it != middle }.random(r)
        val row = List(length) { if (it == length / 2) ARROW[middle] else ARROW[others] }.joinToString(" ")
        val seconds = when (level) {
            in 1..4 -> 0
            5, 6 -> 4
            7, 8 -> 3
            else -> 2
        }
        return Question(row, (0 until directions).map { Choice(text = ARROW[it]) }, middle, seconds = seconds)
    }
}
