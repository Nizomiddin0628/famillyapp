// The app's languages (L.kt) with the real translation files. Not part of the app:
//   kotlinc app/src/main/java/uz/famillyapp/L.kt checks/LTest.kt -d out && kotlin -cp out LTestKt

import uz.famillyapp.L
import uz.famillyapp.tr
import java.io.File

private var failures = 0

private fun check(what: String, ok: Boolean) {
    println((if (ok) "ok: " else "FAIL: ") + what)
    if (!ok) failures++
}

private fun table(lang: String) = L.parse(File("app/src/main/assets/i18n/$lang.tsv").readText())

fun main() {
    val ru = table("ru")
    val en = table("en")
    check("the files have over a thousand texts each", ru.size > 1000 && en.size > 1000)
    check("both files translate the same texts", ru.keys == en.keys)
    check("the notes at the top are not texts", ru.keys.none { it.startsWith("#") })

    L.use(L.UZ, emptyMap())
    check("Uzbek shows the key with the values", tr("Bugun {0} qadam, maqsad {1}", "5 200", "8 000") == "Bugun 5 200 qadam, maqsad 8 000")

    L.use(L.RU, ru)
    check("Russian: 1 шаг", tr("{0} qadam", 1) == "1 шаг")
    check("Russian: 3 шага", tr("{0} qadam", 3) == "3 шага")
    check("Russian: 5 шагов", tr("{0} qadam", 5) == "5 шагов")
    check("Russian: 11 шагов, not шаг", tr("{0} qadam", 11) == "11 шагов")
    check("Russian: 21 шаг", tr("{0} qadam", 21) == "21 шаг")
    check("Russian: 12 434 шага (a number with a space)", tr("{0} qadam", "12 434") == "12 434 шага")
    check("Russian: the month in a date takes its own form", tr("{0}-{1}, {2}", 5, tr("dekabr"), tr("juma")) == "5 декабря, пятница")
    check("a text with no translation stays in Uzbek", tr("Bunday matn yoʻq") == "Bunday matn yoʻq")
    check("a line break in a translation is a real one", tr("1. «Telegramga ulash» ni bosing: Telegram ochiladi.\n2. Botda «Start» ni bosing.\n3. Shu sahifaga qayting: «Ulangan» deb chiqadi.").contains('\n'))
    check("a space at the end is kept", tr("Himoya: ") == "Защита: ")

    L.use(L.EN, en)
    check("English: 1 step", tr("{0} qadam", 1) == "1 step")
    check("English: 2 steps", tr("{0} qadam", 2) == "2 steps")
    check("English: the date turns round", tr("{0}-{1}, {2}", 5, tr("dekabr"), tr("juma")) == "Friday, December 5")
    check("English: a parent's plan line", tr("{0} ta katta (ota-ona, buvi-bobo)", 1) == "1 adult (parents, grandparents)")

    // Every translation formats with values 1, 2 and 5 without any {…} left over.
    for ((lang, t) in listOf(L.RU to ru, L.EN to en)) {
        L.use(lang, t)
        val left = t.keys.filter { key ->
            val count = Regex("""\{(\d+)""").findAll(key).map { it.groupValues[1].toInt() + 1 }.maxOrNull() ?: 0
            listOf(1, 2, 5).any { n -> Regex("""\{\d""").containsMatchIn(tr(key, *Array(count) { n })) }
        }
        check("$lang: every text fills in all its values (${left.take(3)})", left.isEmpty())
    }

    if (failures > 0) {
        println("$failures failed")
        kotlin.system.exitProcess(1)
    }
    println("all ok")
}
