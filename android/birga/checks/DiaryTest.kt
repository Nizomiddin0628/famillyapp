import uz.famillyapp.child.Diary
import uz.famillyapp.child.DiaryGrade
import uz.famillyapp.child.DiaryHomework
import uz.famillyapp.child.DiaryLesson

private var failures = 0

private fun check(name: String, ok: Boolean) {
    if (!ok) {
        failures++
        println("FAIL $name")
    }
}

private fun homework(id: String, due: String, done: Boolean = false) = DiaryHomework(id, "math", due, "text $id", done, false)

fun main() {
    // 2026-12-12 is a Saturday, 2026-12-13 a Sunday, 2026-12-14 a Monday.
    check("weekday saturday", Diary.weekday("2026-12-12") == 6)
    check("weekday sunday", Diary.weekday("2026-12-13") == 7)
    check("school day of a weekday is itself", Diary.schoolDay("2026-12-11") == "2026-12-11")
    check("school day of a sunday is monday", Diary.schoolDay("2026-12-13") == "2026-12-14")
    check("after saturday comes monday", Diary.nextSchoolDay("2026-12-12") == "2026-12-14")
    check("after friday comes saturday", Diary.nextSchoolDay("2026-12-11") == "2026-12-12")
    check("after sunday comes monday", Diary.nextSchoolDay("2026-12-13") == "2026-12-14")
    check("days after", Diary.schoolDaysAfter("2026-12-11", 3) == listOf("2026-12-12", "2026-12-14", "2026-12-15"))
    check("new year", Diary.nextSchoolDay("2026-12-31") == "2027-01-01")

    val week = listOf(DiaryLesson(1, 2, "eng"), DiaryLesson(1, 1, "math"), DiaryLesson(3, 1, "eng"))
    check("a day's lessons in order", Diary.lessons(week, 1).map { it.subject } == listOf("math", "eng"))
    check("an empty day", Diary.lessons(week, 6).isEmpty())
    val moved = Diary.place(week, 1, 2, "math")
    check("place replaces", Diary.lessons(moved, 1).map { it.subject } == listOf("math", "math") && moved.size == 3)
    check("place removes", Diary.place(week, 1, 1, null).size == 2)
    check("place adds in order", Diary.place(week, 2, 1, "pe").map { it.weekday } == listOf(1, 1, 2, 3))
    check("next position", Diary.nextPosition(week, 1) == 3 && Diary.nextPosition(week, 5) == 1)
    val full = (1..Diary.MAX_POSITION).map { DiaryLesson(4, it, "x") }
    check("a full day", Diary.nextPosition(full, 4) == null)

    val list = listOf(homework("a", "2026-12-14"), homework("b", "2026-12-12"), homework("c", "2026-12-12", done = true), homework("d", "2026-12-10"))
    check("open, the soonest first", Diary.open(list, "2026-12-12").map { it.id } == listOf("b", "a"))
    check("due on a day, to do first", Diary.dueOn(list, "2026-12-12").map { it.id } == listOf("b", "c"))
    check("missed", Diary.missed(list, "2026-12-12").map { it.id } == listOf("d"))

    check("average", Diary.average(listOf(5, 4, 4)) == 4.3)
    check("average of none", Diary.average(emptyList()) == null)
    check("average text", Diary.averageText(4.3) == "4.3" && Diary.averageText(5.0) == "5.0" && Diary.averageText(null) == "–")
    check("tones", Diary.tone(5.0) == 2 && Diary.tone(4.0) == 2 && Diary.tone(3.5) == 2 && Diary.tone(3.0) == 1 && Diary.tone(2.4) == 0)

    check("a mark today", Diary.gradeDateOk("2026-12-12", "2026-12-12"))
    check("a mark tomorrow", !Diary.gradeDateOk("2026-12-13", "2026-12-12"))
    check("a mark 60 days back", Diary.gradeDateOk("2026-10-13", "2026-12-12"))
    check("a mark 61 days back", !Diary.gradeDateOk("2026-10-12", "2026-12-12"))

    val marks = listOf(DiaryGrade("1", "math", "2026-12-01", 5, "", false), DiaryGrade("2", "eng", "2026-12-05", 3, "", true), DiaryGrade("3", "math", "2026-12-09", 4, "", true))
    check("marks of a subject, newest first", Diary.gradesOf(marks, "math").map { it.id } == listOf("3", "1"))
    check("values", Diary.VALUES == listOf(5, 4, 3, 2, 1))

    check("stage: age not known", Diary.stage(null) == -1 && Diary.stage(0) == -1)
    check("stage: kindergarten", Diary.stage(3) == 0 && Diary.stage(6) == 0)
    check("stage: grades 1-4", Diary.stage(7) == 1 && Diary.stage(10) == 1)
    check("stage: grades 5-6", Diary.stage(11) == 2 && Diary.stage(12) == 2)
    check("stage: grades 7-9", Diary.stage(13) == 3 && Diary.stage(15) == 3)
    check("stage: grades 10-11", Diary.stage(16) == 4 && Diary.stage(17) == 4)
    check("school year", Diary.schoolYear(6) == null && Diary.schoolYear(7) == 1 && Diary.schoolYear(14) == 8 && Diary.schoolYear(19) == 11)
    check("subjects not yet added", Diary.notYet(listOf("Matematika", "Oʻqish", "Musiqa", "musiqa"), listOf("matematika", "O'qish")) == listOf("Musiqa"))

    if (failures > 0) {
        println("$failures check(s) failed")
        kotlin.system.exitProcess(1)
    }
    println("DiaryTest: all checks passed")
}
