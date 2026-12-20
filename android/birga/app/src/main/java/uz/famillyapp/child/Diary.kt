package uz.famillyapp.child

import java.time.LocalDate
import java.util.Locale

/**
 * One subject of the child's school, with the average of its marks over the last 90 days. [level]
 * and [share]: how the child does (2 to 5) and the percent of the video lessons for it (Focus.kt).
 */
data class DiarySubject(
    val id: String,
    val name: String,
    val average: Double?,
    val grades: Int,
    val mark: Int? = null,
    val lowInterest: Boolean = false,
    val topic: String = "other",
    val level: Double = Focus.DEFAULT_LEVEL,
    val share: Int = 0,
)

/** A place of the week: the subject at lesson [position] on [weekday] (1 Monday ... 6 Saturday). */
data class DiaryLesson(val weekday: Int, val position: Int, val subject: String)

/** Homework. [waiting] = written down on this phone and not yet sent. [fromClass] = the group's name when the teacher gave it to the whole class. */
data class DiaryHomework(
    val id: String,
    val subject: String,
    val due: String,
    val text: String,
    val done: Boolean,
    val byChild: Boolean,
    val waiting: Boolean = false,
    val fromClass: String = "",
)

/** A mark of the 5-point scale. [waiting] = added on this phone and not yet sent. */
data class DiaryGrade(
    val id: String,
    val subject: String,
    val date: String,
    val value: Int,
    val note: String,
    val byChild: Boolean,
    val waiting: Boolean = false,
)

/**
 * Kundalik: the rules of the school diary, the same on the child's phone and in the parents' app.
 * Plain Kotlin with no Android in it, so checks/DiaryTest.kt runs it on its own. Dates are
 * "2026-12-12"; the school week is Monday to Saturday.
 */
object Diary {
    const val DAYS = 6
    const val MAX_POSITION = 10
    const val GRADE_OLDEST = 60 // days: an older mark is not taken (the server's rule too)
    val VALUES = listOf(5, 4, 3, 2, 1)

    /**
     * Where a child of [age] is at school, for the subjects offered to add: 0 kindergarten (up to
     * 6), 1 grades 1–4 (7–10), 2 grades 5–6 (11–12), 3 grades 7–9 (13–15), 4 grades 10–11 (16 on);
     * -1 when the age is not known (the parent picks the stage).
     */
    fun stage(age: Int?): Int = when {
        age == null || age <= 0 -> -1
        age <= 6 -> 0
        age <= 10 -> 1
        age <= 12 -> 2
        age <= 15 -> 3
        else -> 4
    }

    /** The school year for [age] (7 → 1st), null before school; at most the 11th. */
    fun schoolYear(age: Int?): Int? = age?.takeIf { it >= 7 }?.let { (it - 6).coerceAtMost(11) }

    /** [offered] without the subjects the child already has ([have]), letter case and apostrophes aside. */
    fun notYet(offered: List<String>, have: List<String>): List<String> {
        fun plain(text: String) = text.lowercase().replace(Regex("[ʻʼ‘’`´']"), "'").trim()
        val taken = have.map { plain(it) }.toSet()
        return offered.filter { plain(it) !in taken }.distinctBy { plain(it) }
    }

    /** 1 Monday ... 7 Sunday. */
    fun weekday(date: String): Int = LocalDate.parse(date).dayOfWeek.value

    /** The school day a date stands for: the date itself, or the Monday after a Sunday. */
    fun schoolDay(date: String): String {
        val day = LocalDate.parse(date)
        return if (day.dayOfWeek.value == 7) day.plusDays(1).toString() else date
    }

    /** The school day after [date]: Sunday is skipped. */
    fun nextSchoolDay(date: String): String {
        var day = LocalDate.parse(date).plusDays(1)
        if (day.dayOfWeek.value == 7) day = day.plusDays(1)
        return day.toString()
    }

    /** The next [count] school days after [date], for "due on" choices. */
    fun schoolDaysAfter(date: String, count: Int): List<String> {
        val out = ArrayList<String>()
        var day = date
        repeat(count) {
            day = nextSchoolDay(day)
            out.add(day)
        }
        return out
    }

    fun lessons(timetable: List<DiaryLesson>, weekday: Int): List<DiaryLesson> =
        timetable.filter { it.weekday == weekday }.sortedBy { it.position }

    /** Homework still to do: not ticked off and not past its day, the soonest first. */
    fun open(homework: List<DiaryHomework>, today: String): List<DiaryHomework> =
        homework.filter { !it.done && it.due >= today }.sortedBy { it.due }

    /** Homework due on a day, the ones still to do first. */
    fun dueOn(homework: List<DiaryHomework>, date: String): List<DiaryHomework> =
        homework.filter { it.due == date }.sortedBy { it.done }

    /** Homework whose day passed and was not ticked off: worth a word, not a scolding. */
    fun missed(homework: List<DiaryHomework>, today: String): List<DiaryHomework> =
        homework.filter { !it.done && it.due < today }

    /** The average of marks with one decimal, as the server gives it; null without marks. */
    fun average(values: List<Int>): Double? =
        if (values.isEmpty()) null else Math.round(values.average() * 10) / 10.0

    /** 4.3 as "4.3", 5 as "5.0", none as "–". */
    fun averageText(value: Double?): String = if (value == null) "–" else String.format(Locale.ROOT, "%.1f", value)

    /** 2 for 5 and 4 (good), 1 for 3, 0 for 2 and 1. An average is rounded first. */
    fun tone(value: Double): Int = when {
        value >= 3.5 -> 2
        value >= 2.5 -> 1
        else -> 0
    }

    /** A mark may be from today or up to [GRADE_OLDEST] days back, not from the future. */
    fun gradeDateOk(date: String, today: String): Boolean =
        date <= today && date >= LocalDate.parse(today).minusDays(GRADE_OLDEST.toLong()).toString()

    /** The week with [subject] at this place; null takes the lesson off. */
    fun place(timetable: List<DiaryLesson>, weekday: Int, position: Int, subject: String?): List<DiaryLesson> {
        val rest = timetable.filterNot { it.weekday == weekday && it.position == position }
        val week = if (subject == null) rest else rest + DiaryLesson(weekday, position, subject)
        return week.sortedWith(compareBy({ it.weekday }, { it.position }))
    }

    /** The place after a day's last lesson, or null when the day is full. */
    fun nextPosition(timetable: List<DiaryLesson>, weekday: Int): Int? {
        val next = (lessons(timetable, weekday).maxOfOrNull { it.position } ?: 0) + 1
        return if (next > MAX_POSITION) null else next
    }

    /** The marks of one subject, the newest first. */
    fun gradesOf(grades: List<DiaryGrade>, subject: String): List<DiaryGrade> =
        grades.filter { it.subject == subject }.sortedByDescending { it.date }
}
