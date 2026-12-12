package uz.famillyapp.child

import kotlin.random.Random

/**
 * Aql oʻyinlari: Birga's own short brain games. This file makes the questions and holds the rules
 * for levels and points; it has no Android in it, so checks/BrainTest.kt runs it on CI.
 *
 * Six games, each with levels 1 to 10:
 * - count (Tez hisob): sums, then times tables, then two steps.
 * - next (Davomini top): what comes next in a row of numbers.
 * - odd (Ortiqchasini top): which of four does not belong, first shapes and colours, then numbers.
 * - memory (Yodda tut): some squares of a board light up for a moment; tap the same squares.
 * - colors (Rang va soʻz): a colour's name printed in another colour; tap the colour of the letters.
 * - compare (Qaysi biri katta): which side is bigger, or are they equal.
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
    val GAMES = listOf(COUNT, NEXT, ODD, MEMORY, COLORS, COMPARE)

    /** Harakatli oʻyinlar (Moves.kt): the camera sees the child move, or the phone hears the answer. */
    const val HANDS = "hands"
    const val SIMON = "simon"
    const val VOICE = "voice"
    val MOVING = listOf(HANDS, SIMON, VOICE)

    /** Every game the server knows, for levels and the parents' report. */
    val ALL = GAMES + MOVING

    const val MAX_LEVEL = 10
    const val QUESTIONS = 10
    const val BOARDS = 5
    /** Red, blue, green, yellow, purple (the screens draw them; the names are in GameActivity). */
    const val COLOR_COUNT = 5
    const val SHAPES = 4

    fun total(game: String): Int = if (game == MEMORY) BOARDS else QUESTIONS

    /** Where a child starts in every game. The same table is on the server. */
    fun startLevel(age: Int?): Int {
        if (age == null) return 3
        for ((upto, level) in listOf(5 to 1, 6 to 2, 7 to 3, 8 to 4, 9 to 5, 10 to 6, 12 to 7)) {
            if (age <= upto) return level
        }
        return 8
    }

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
    fun shortest(game: String, total: Int): Int = total * (if (game == MEMORY || game in MOVING) 2 else 1)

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

    private fun same(a: Question, b: Question) = a.prompt == b.prompt && a.options.toSet() == b.options.toSet() && a.word == b.word && a.ink == b.ink

    fun question(game: String, level: Int, random: Random): Question {
        val l = level.coerceIn(1, MAX_LEVEL)
        return when (game) {
            COUNT -> count(l, random)
            NEXT -> next(l, random)
            ODD -> odd(l, random)
            COLORS -> colors(l, random)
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
}
