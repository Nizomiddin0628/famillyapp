package uz.famillyapp.child

/**
 * Where the child needs help, the same rules as the server's (backend/diary/focus.py): a subject's
 * level is the parents' own mark (2 to 5), else the average of the marks, else 4.5, and one lower
 * when the child is not interested. The weaker the subject, the bigger its share of the video
 * lessons: (5.5 - level)², so marks 2, 3 and 4 share them about 59%, 30% and 11%.
 *
 * The games follow it too: a game that trains a weak subject comes first, with the subject named.
 * No Android in this file, so checks/FocusTest.kt runs it on CI.
 */
object Focus {
    const val DEFAULT_LEVEL = 4.5
    /** A subject at this level or below counts as weak: its games come first. */
    const val WEAK = 4.0

    fun level(mark: Int?, average: Double?, lowInterest: Boolean): Double {
        var base = mark?.toDouble() ?: average ?: DEFAULT_LEVEL
        if (lowInterest) base -= 1.0
        return base.coerceIn(2.0, 5.0)
    }

    fun need(level: Double): Double = (5.5 - level) * (5.5 - level)

    /** Whole numbers in proportion to [weights] that add up to [total] (largest remainder). */
    fun split(weights: List<Double>, total: Int): List<Int> {
        val whole = weights.sum()
        if (weights.isEmpty() || whole <= 0.0 || total <= 0) return List(weights.size) { 0 }
        val exact = weights.map { it * total / whole }
        val parts = exact.map { it.toInt() }.toMutableList()
        val rest = total - parts.sum()
        weights.indices.sortedWith(compareBy<Int>({ -(exact[it] - parts[it]) }, { -weights[it] }, { it })).take(rest).forEach { parts[it]++ }
        return parts
    }

    fun shares(levels: List<Double>): List<Int> = split(levels.map { need(it) }, 100)

    /** Games that train a subject of [topic] (the server's topic keys). */
    fun games(topic: String): List<String> = when (topic) {
        "math" -> listOf(Brain.COUNT, Brain.COMPARE, Brain.NEXT, Brain.MONEY, Brain.CLOCK, Brain.ORDER, Brain.SUDOKU)
        "informatics" -> listOf(Brain.BINARY, Brain.PATH, Brain.ARROWS, Brain.SUDOKU)
        "physics" -> listOf(Brain.COMPARE, Brain.CLOCK, Brain.NEXT)
        "native", "literature", "english", "russian" -> listOf(Brain.VOICE, Brain.COLORS)
        "nature", "biology" -> listOf(Brain.ODD, Brain.PAIRS)
        else -> emptyList()
    }

    /**
     * The games that help the weak subjects, each with the weakest subject it helps:
     * [subjects] are (name, topic, level). Strong subjects (level above [WEAK]) give none.
     */
    fun boosts(subjects: List<Triple<String, String, Double>>): Map<String, String> {
        val result = LinkedHashMap<String, String>()
        for ((name, topic, level) in subjects.filter { it.third <= WEAK }.sortedBy { it.third }) {
            for (game in games(topic)) if (game !in result) result[game] = name
        }
        return result
    }
}
