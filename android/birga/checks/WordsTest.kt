import uz.famillyapp.child.Way
import uz.famillyapp.child.WordItem
import uz.famillyapp.child.Words
import kotlin.random.Random

/**
 * Soʻz yodlash without Android: the boxes match the server (backend/words/services.py), answers are
 * checked fairly, the wrong choices never repeat the right one, and typed lists are read.
 * Run in CI: kotlinc Words.kt WordsTest.kt, then kotlin WordsTestKt.
 */

var failures = 0

fun check(what: String, ok: Boolean) {
    if (!ok) {
        failures++
        println("FAIL: $what")
    }
}

fun word(text: String, lang: String = "en", meaning: String = "x") = WordItem("id-$text", text, meaning, mapOf("ru" to "р-$meaning"), lang, "List", 1, false)

fun main() {
    // The boxes: the same table as the server.
    check("box 1 right", Words.after(1, true) == Triple(2, 2, false))
    check("box 2 right", Words.after(2, true) == Triple(3, 4, false))
    check("box 3 right", Words.after(3, true) == Triple(4, 7, false))
    check("box 4 right", Words.after(4, true) == Triple(5, 14, false))
    check("box 5 right = learned", Words.after(5, true) == Triple(5, 30, true))
    check("wrong goes back", Words.after(4, false) == Triple(1, 1, false))

    // How each box asks.
    check("new: choose", Words.way(0, true, true) == Way.CHOOSE)
    check("box 1: choose", Words.way(1, true, true) == Way.CHOOSE)
    check("box 2: listen", Words.way(2, true, true) == Way.LISTEN)
    check("box 2 without voice: pick", Words.way(2, false, true) == Way.PICK)
    check("box 3: pick", Words.way(3, true, true) == Way.PICK)
    check("box 4: write", Words.way(4, true, true) == Way.WRITE)
    check("box 5: say", Words.way(5, true, true) == Way.SAY)
    check("box 5 without speech: write", Words.way(5, true, false) == Way.WRITE)

    // Comparing text.
    check("case and spaces", Words.normal("  Cat ") == "cat")
    check("apostrophes", Words.normal("oʻqimoq") == Words.normal("o'qimoq") && Words.normal("o’qimoq") == "o'qimoq")
    check("ё", Words.normal("Зелёный") == "зеленый")
    check("to run", Words.normal("to run", "en") == "run")
    check("a cat", Words.normal("a cat", "en") == "cat")
    check("only English drops 'a'", Words.normal("a b", "uz") == "a b")
    check("punctuation", Words.normal("cat!") == "cat" && Words.normal("thank-you") == "thank you")

    // Written answers.
    val elephant = word("elephant")
    check("exact", Words.writtenRight("elephant", elephant))
    check("capital", Words.writtenRight("Elephant ", elephant))
    check("one letter off in a long word", Words.writtenRight("elefant", elephant) == false) // two letters off
    check("one letter missing", Words.writtenRight("elephnt", elephant))
    check("misspelled is shown", Words.misspelled("elephnt", elephant) && !Words.misspelled("elephant", elephant))
    check("short words must be exact", !Words.writtenRight("cot", word("cat")))
    check("empty", !Words.writtenRight("  ", word("cat")))
    check("forms", Words.writtenRight("sis", word("sister / sis")) && Words.writtenRight("sister", word("sister / sis")))
    check("russian", Words.writtenRight("зеленый", word("зелёный", "ru")))
    check("uzbek apostrophe", Words.writtenRight("o'qimoq", word("oʻqimoq", "uz")))

    // Spoken answers.
    check("said exactly", Words.saidRight(listOf("cat"), word("cat")))
    check("one of the guesses", Words.saidRight(listOf("cut", "cat"), word("cat")))
    check("inside a sentence", Words.saidRight(listOf("it's a cat"), word("cat")))
    check("not a part of a longer word", !Words.saidRight(listOf("catalogue"), word("cat")))
    check("one sound off in a longer word", Words.saidRight(listOf("tigr"), word("tiger")))
    check("wrong word", !Words.saidRight(listOf("dog", "duck"), word("cat")))
    check("nothing heard", !Words.saidRight(emptyList(), word("cat")))
    check("russian spoken", Words.saidRight(listOf("Спасибо"), word("спасибо", "ru")))

    // Choices: four, the right one among them once, no two the same.
    val pool = listOf("cat", "dog", "Cat", "cow", "cow", "fox", "", "hen").map { word(it, meaning = it) }
    for (seed in 0 until 300) {
        val right = pool[1]
        val (options, at) = Words.choices(right, pool.filter { it != right }, { it.text }, Random(seed))
        check("four choices ($seed)", options.size == 4)
        check("the right one is where it says ($seed)", options[at] == right)
        val keys = options.map { Words.normal(it.text) }
        check("no two alike ($seed)", keys.toSet().size == keys.size && "" !in keys)
    }
    val few = Words.choices(pool[0], listOf(pool[2]), { it.text }, Random(1))
    check("too few others: only the right one", few.first.size == 1 && few.second == 0)

    // Lists the parents type.
    val (words, bad) = Words.parseList("cat - mushuk\ndog: it\n\n  cow = sigir \nbig\tkatta\nwell-known – mashhur\nhello\ncat - mushukcha")
    check("lines read", words == listOf("dog" to "it", "cow" to "sigir", "big" to "katta", "well-known" to "mashhur", "cat" to "mushukcha"))
    check("bad lines", bad == listOf("hello"))
    check("a hyphen inside the word stays", Words.splitLine("ice-cream - muzqaymoq") == ("ice-cream" to "muzqaymoq"))
    check("back to text", Words.listText(listOf("a" to "b", "c" to "d")) == "a - b\nc - d")
    check("meaning in the app's language", word("cat", meaning = "mushuk").meaningIn("ru") == "р-mushuk" && word("cat", meaning = "mushuk").meaningIn("en") == "mushuk")

    if (failures > 0) {
        println("$failures checks failed")
        kotlin.system.exitProcess(1)
    }
    println("Words: all checks passed")
}
