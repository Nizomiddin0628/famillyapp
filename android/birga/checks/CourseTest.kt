import uz.famillyapp.child.Course
import uz.famillyapp.child.Exercise
import kotlin.random.Random
import kotlin.system.exitProcess

// Tillar: the lessons are whole and the rules match the server (languages/services.py).
// Run: kotlinc app/src/main/java/uz/famillyapp/child/Course.kt checks/CourseTest.kt -d out/course && kotlin -cp out/course CourseTestKt

private var failures = 0

private fun check(name: String, ok: Boolean) {
    if (!ok) {
        failures++
        println("FAIL: $name")
    }
}

fun main() {
    // The rules match the server.
    check("7 of 8 passes", Course.passed(7, 8))
    check("8 of 10 passes", Course.passed(8, 10))
    check("6 of 8 does not", !Course.passed(6, 8))
    check("15 s for 8 is too fast", Course.tooFast(15, 8))
    check("16 s for 8 is not", !Course.tooFast(16, 8))

    // Every lesson is whole.
    val keys = Course.LESSONS.map { it.key }
    check("lesson keys are unique", keys.size == keys.toSet().size)
    check("10 English lessons", Course.lessons(Course.EN).size == 10)
    check("5 Russian lessons", Course.lessons(Course.RU).size == 5)
    val keyShape = Regex("^[a-z]{2}-[a-z0-9-]{1,37}$")
    for (lesson in Course.LESSONS) {
        val name = lesson.key
        check("$name: key fits the server", keyShape.matches(lesson.key) && lesson.key.startsWith(lesson.lang + "-"))
        check("$name: language is known", lesson.lang in Course.LANGUAGES)
        check("$name: 8 exercises", lesson.items.size == 8)
        check("$name: has a rule and examples", lesson.tip.isNotBlank() && lesson.examples.isNotEmpty() && lesson.title.isNotBlank())
        check("$name: some ordering", lesson.items.any { it is Exercise.Order })
        for (item in lesson.items) {
            when (item) {
                is Exercise.Fill -> {
                    check("$name: one gap in ${item.sentence}", item.sentence.count { it == '_' } == 1)
                    check("$name: options differ in ${item.sentence}", item.options.size >= 2 && item.options.toSet().size == item.options.size)
                    check("$name: meaning for ${item.sentence}", item.meaning.isNotBlank())
                }
                is Exercise.Order -> {
                    check("$name: at least 2 words in ${item.sentence}", Course.tiles(item.sentence).size >= 2)
                    check("$name: ends with a mark: ${item.sentence}", Course.ending(item.sentence).isNotEmpty())
                }
                is Exercise.Pick -> {
                    check("$name: wrong answers differ from ${item.right}", item.wrong.isNotEmpty() && item.right !in item.wrong && item.wrong.toSet().size == item.wrong.size)
                }
            }
        }
    }

    // Opening lessons.
    val en = Course.lessons(Course.EN)
    check("the first lesson is open", Course.open(Course.EN, 0, emptySet()))
    check("the second waits for the first", !Course.open(Course.EN, 1, emptySet()))
    check("the second opens after the first", Course.open(Course.EN, 1, setOf(en[0].key)))

    // Putting words in order.
    check("tiles drop the end mark", Course.tiles("You are my friend.") == listOf("you", "are", "my", "friend"))
    check("I stays capital", Course.tiles("I can swim.").first() == "I")
    check("Russian first word is small", Course.tiles("Кто это?") == listOf("кто", "это"))
    check("ending", Course.ending("Кто это?") == "?" && Course.ending("Look at those stars!") == "!")
    check("right order", Course.isRight(listOf("you", "are", "my", "friend"), "You are my friend."))
    check("wrong order", !Course.isRight(listOf("are", "you", "my", "friend"), "You are my friend."))
    check("equal words may swap", Course.isRight(listOf("the", "cat", "is", "on", "the", "bed"), "The cat is on the bed."))
    for (seed in 0 until 200) {
        val random = Random(seed)
        for (lesson in Course.LESSONS) for (item in lesson.items) if (item is Exercise.Order) {
            val mixed = Course.shuffled(item.sentence, random)
            if (mixed.sorted() != Course.tiles(item.sentence).sorted() || Course.isRight(mixed, item.sentence)) {
                check("shuffle of ${item.sentence} (seed $seed)", false)
            }
        }
    }
    check("fill puts the answer in", (Course.lessons(Course.EN)[0].items[0] as Exercise.Fill).full == "I am ten years old.")

    if (failures > 0) {
        println("$failures check(s) failed")
        exitProcess(1)
    }
    println("All course checks passed")
}
