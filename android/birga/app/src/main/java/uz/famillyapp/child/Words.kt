package uz.famillyapp.child

import java.util.Locale
import kotlin.random.Random

/** One word the child learns. [box]: 0 = new, 1 to 5 = the box it is in. */
data class WordItem(
    val id: String,
    val text: String,
    val meaning: String,
    val meanings: Map<String, String>,
    val lang: String,
    val list: String,
    val box: Int,
    val isNew: Boolean,
) {
    /** The meaning in the app's language when the list has one, otherwise the main one. */
    fun meaningIn(language: String): String = meanings[language]?.takeIf { it.isNotBlank() } ?: meaning
}

/** How a word is asked. */
enum class Way(val code: String) {
    CHOOSE("choose"), // the word is shown (and said): pick its meaning
    LISTEN("listen"), // the word is only said: pick it from four words
    PICK("pick"), // the meaning is shown: pick the word
    WRITE("write"), // the meaning is shown: write the word
    SAY("say"), // the meaning is shown: say the word aloud
}

/**
 * Soʻz yodlash, the parts without Android: the five boxes (the same as the server's
 * words/services.py), how a word is asked in each box, checking a written or spoken answer, the
 * wrong choices of a question and reading a list the parents typed.
 */
object Words {
    const val BOXES = 5
    const val LEARNED_WAIT = 30

    /** Days until a word in this box comes back. */
    val WAIT = mapOf(1 to 1, 2 to 2, 3 to 4, 4 to 7, 5 to 14)

    /** (new box, days until it comes back, learned now) for an answer that counts. */
    fun after(box: Int, right: Boolean): Triple<Int, Int, Boolean> = when {
        !right -> Triple(1, WAIT.getValue(1), false)
        box >= BOXES -> Triple(BOXES, LEARNED_WAIT, true)
        else -> Triple(box + 1, WAIT.getValue(box + 1), false)
    }

    /**
     * New words and the first box: pick the meaning; then hear it, pick it, write it and say it.
     * Without the phone's voice the listening question becomes picking; without speech recognition
     * saying becomes writing.
     */
    fun way(box: Int, canListen: Boolean, canSpeak: Boolean): Way = when {
        box <= 1 -> Way.CHOOSE
        box == 2 -> if (canListen) Way.LISTEN else Way.PICK
        box == 3 -> Way.PICK
        box == 4 -> Way.WRITE
        else -> if (canSpeak) Way.SAY else Way.WRITE
    }

    private val APOSTROPHES = Regex("[ʻʼ’‘`´]")
    private val NOT_LETTERS = Regex("[^\\p{L}\\p{N}' ]")
    private val SPACES = Regex("\\s+")

    /** A text as it is compared: small letters, one kind of apostrophe, ё as е, no punctuation. */
    fun normal(text: String, lang: String = ""): String {
        var value = text.lowercase(Locale.ROOT).replace(APOSTROPHES, "'").replace('ё', 'е')
        value = value.replace('-', ' ').replace(NOT_LETTERS, " ").replace(SPACES, " ").trim()
        if (lang == "en") {
            for (lead in listOf("to ", "the ", "an ", "a ")) {
                if (value.startsWith(lead) && value.length > lead.length + 1) {
                    value = value.substring(lead.length)
                    break
                }
            }
        }
        return value
    }

    /** "aunt" or, for a word typed as "sister / sis", each form. */
    fun forms(text: String, lang: String): List<String> =
        text.split('/', ',', ';').map { normal(it, lang) }.filter { it.isNotEmpty() }.ifEmpty { listOf(normal(text, lang)) }

    fun distance(a: String, b: String): Int {
        if (a == b) return 0
        var previous = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val current = IntArray(b.length + 1)
            current[0] = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                current[j] = minOf(previous[j] + 1, current[j - 1] + 1, previous[j - 1] + cost)
            }
            previous = current
        }
        return previous[b.length]
    }

    /** A written answer: the word itself, or one letter off in a word of five letters or more. */
    fun writtenRight(answer: String, word: WordItem): Boolean {
        val typed = normal(answer, word.lang)
        if (typed.isEmpty()) return false
        return forms(word.text, word.lang).any { it == typed || (it.length >= 5 && distance(it, typed) <= 1) }
    }

    /** Whether the written answer was right but not spelled quite right (the right spelling is then shown). */
    fun misspelled(answer: String, word: WordItem): Boolean =
        writtenRight(answer, word) && forms(word.text, word.lang).none { it == normal(answer, word.lang) }

    /**
     * A spoken answer: what the phone heard (its few guesses). Right when a guess is the word, holds
     * it among its words ("it's a cat"), or is one sound off in a word of four letters or more.
     */
    fun saidRight(heard: List<String>, word: WordItem): Boolean {
        val wanted = forms(word.text, word.lang)
        for (guess in heard) {
            val said = normal(guess, word.lang)
            if (said.isEmpty()) continue
            for (form in wanted) {
                if (said == form) return true
                if (" $said ".contains(" $form ")) return true
                if (form.length >= 4 && distance(form, said) <= 1) return true
            }
        }
        return false
    }

    /**
     * Four choices for a question: the right one and three others whose text differs from it and from
     * each other. [text] gives what a choice shows (a meaning or a word). Returns the choices and
     * where the right one is.
     */
    fun <T> choices(right: T, pool: List<T>, text: (T) -> String, random: Random, count: Int = 4): Pair<List<T>, Int> {
        val seen = mutableSetOf(normal(text(right)))
        val others = mutableListOf<T>()
        for (item in pool.shuffled(random)) {
            if (others.size >= count - 1) break
            val key = normal(text(item))
            if (key.isEmpty() || key in seen) continue
            seen.add(key)
            others.add(item)
        }
        val all = (others + right).shuffled(random)
        return all to all.indexOf(right)
    }

    /** One line of a typed list: "cat - mushuk", "cat: mushuk", "cat = mushuk" or with a tab. */
    fun splitLine(line: String): Pair<String, String>? {
        val clean = line.trim()
        if (clean.isEmpty()) return null
        for (mark in listOf("\t", " - ", " – ", " — ", "=", ":", "–", "—", "-")) {
            val at = clean.indexOf(mark)
            if (at > 0) {
                val word = clean.substring(0, at).trim()
                val meaning = clean.substring(at + mark.length).trim()
                if (word.isNotEmpty() && meaning.isNotEmpty()) return word to meaning
            }
        }
        return null
    }

    /** A list the parents typed, one word a line. Returns the words and the lines that could not be read. */
    fun parseList(text: String): Pair<List<Pair<String, String>>, List<String>> {
        val words = LinkedHashMap<String, String>()
        val bad = mutableListOf<String>()
        for (line in text.lines()) {
            if (line.isBlank()) continue
            val pair = splitLine(line)
            if (pair == null || pair.first.length > 80 || pair.second.length > 160) {
                bad.add(line.trim())
            } else {
                words.remove(pair.first)
                words[pair.first] = pair.second
            }
        }
        return words.map { it.key to it.value } to bad
    }

    /** The parents' words as one text again, for changing them. */
    fun listText(words: List<Pair<String, String>>): String = words.joinToString("\n") { "${it.first} - ${it.second}" }

    /** A language code as Android's voice and speech recognition want it. */
    fun voiceTag(lang: String): String = when (lang) {
        "en" -> "en-US"
        "ru" -> "ru-RU"
        "uz" -> "uz-UZ"
        "de" -> "de-DE"
        "fr" -> "fr-FR"
        "tr" -> "tr-TR"
        "ar" -> "ar-SA"
        "es" -> "es-ES"
        "ko" -> "ko-KR"
        "zh" -> "zh-CN"
        else -> lang
    }

    /** The languages a parent can choose for a list of their own. */
    val LANGUAGES = listOf("en", "ru", "uz", "de", "fr", "tr", "ar", "ko", "zh", "es")
}
