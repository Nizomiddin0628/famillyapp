package uz.famillyapp.child

import java.util.Locale
import kotlin.random.Random

/** One exercise of a lesson. */
sealed class Exercise {
    /** Put the words of [sentence] in order. [meaning] is the sentence in Uzbek. */
    data class Order(val sentence: String, val meaning: String) : Exercise()

    /** Fill the gap (_) of [sentence]; [options] first is the right one (they are shuffled when shown). */
    data class Fill(val sentence: String, val options: List<String>, val meaning: String) : Exercise() {
        val answer: String get() = options.first()
        val full: String get() = sentence.replace("_", answer)
    }

    /** [meaning] in Uzbek: pick [right] among it and [wrong]. */
    data class Pick(val meaning: String, val right: String, val wrong: List<String>) : Exercise()
}

/**
 * One lesson: a short rule in Uzbek with examples, then the exercises. [key] is what the server
 * keeps (languages.LessonResult.lesson): never change a key once the app is out, or the child's
 * results for that lesson are lost.
 */
data class Lesson(
    val key: String,
    val lang: String,
    val title: String,
    val tip: String,
    val examples: List<Pair<String, String>>,
    val items: List<Exercise>,
)

/**
 * Tillar, the parts without Android: Birga's lessons of English and Russian for children, the rule
 * for passing (the same as the server's languages/services.py), and putting words in order.
 */
object Course {
    const val EN = "en"
    const val RU = "ru"
    val LANGUAGES = listOf(EN, RU)

    /** 8 of 10 or more right. */
    fun passed(correct: Int, total: Int): Boolean = total > 0 && correct * 10 >= total * 8

    /** Two seconds a question at the least, or the lesson does not count. */
    fun tooFast(seconds: Int, total: Int): Boolean = seconds < total * 2

    fun lessons(lang: String): List<Lesson> = LESSONS.filter { it.lang == lang }

    fun lesson(key: String): Lesson? = LESSONS.firstOrNull { it.key == key }

    /** A lesson opens when it is the first one or the lesson before it was passed. */
    fun open(lang: String, index: Int, passed: Set<String>): Boolean =
        index == 0 || lessons(lang).getOrNull(index - 1)?.key in passed

    private val END = Regex("[.?!]+$")

    /** The mark at the end of a sentence ("." "?" "!"), shown after the words. */
    fun ending(sentence: String): String = END.find(sentence.trim())?.value.orEmpty()

    /**
     * The words to put in order: without the mark at the end, and the first word in small letters
     * (it would give the start away), unless it is English "I".
     */
    fun tiles(sentence: String): List<String> {
        val words = sentence.trim().replace(END, "").split(Regex("\\s+")).filter { it.isNotEmpty() }
        return words.mapIndexed { i, word ->
            if (i == 0 && word != "I") word.replaceFirstChar { it.lowercase(Locale.ROOT) } else word
        }
    }

    /** The tiles in an order other than the right one (when the words allow it). */
    fun shuffled(sentence: String, random: Random): List<String> {
        val right = tiles(sentence)
        if (right.toSet().size < 2) return right
        var mixed = right.shuffled(random)
        while (mixed == right) mixed = right.shuffled(random)
        return mixed
    }

    /** Whether the words the child put are the sentence: compared by text, so equal words may swap. */
    fun isRight(chosen: List<String>, sentence: String): Boolean =
        chosen.map { it.lowercase(Locale.ROOT) } == tiles(sentence).map { it.lowercase(Locale.ROOT) }

    /** The sentence as it is written, from the tiles in the right order. */
    fun written(sentence: String): String = sentence.trim()

    // --- The lessons -------------------------------------------------------------------------

    private fun order(sentence: String, meaning: String) = Exercise.Order(sentence, meaning)
    private fun fill(sentence: String, vararg options: String, meaning: String) = Exercise.Fill(sentence, options.toList(), meaning)
    private fun pick(meaning: String, right: String, vararg wrong: String) = Exercise.Pick(meaning, right, wrong.toList())

    val LESSONS: List<Lesson> = listOf(
        // --- English ---
        Lesson(
            "en-be", EN, "Am, is, are",
            "I bilan am, he, she, it bilan is, you, we, they bilan are ishlatiladi. Oʻzbekchada bu soʻz aytilmaydi: «Men oʻquvchiman» inglizchada «I am a pupil».",
            listOf("I am a pupil." to "Men oʻquvchiman.", "She is my sister." to "U mening singlim.", "We are friends." to "Biz doʻstmiz."),
            listOf(
                fill("I _ ten years old.", "am", "is", "are", meaning = "Men oʻn yoshdaman."),
                fill("He _ my brother.", "is", "am", "are", meaning = "U mening akam."),
                fill("They _ at school.", "are", "is", "am", meaning = "Ular maktabda."),
                fill("It _ a big dog.", "is", "are", "am", meaning = "Bu katta it."),
                order("You are my friend.", "Sen mening doʻstimsan."),
                order("She is a doctor.", "U shifokor."),
                pick("Biz uydamiz.", "We are at home.", "We is at home.", "We am at home."),
                pick("Mushuk kichkina.", "The cat is small.", "The cat are small.", "The cat am small."),
            ),
        ),
        Lesson(
            "en-this", EN, "This, that, these, those",
            "Yaqindagi narsa: this (bitta), these (koʻp). Uzoqdagi narsa: that (bitta), those (koʻp).",
            listOf("This is my book." to "Bu mening kitobim.", "Those are birds." to "Anavilar qushlar."),
            listOf(
                fill("_ is my pen.", "This", "These", "Those", meaning = "Bu mening ruchkam."),
                fill("_ are my shoes.", "These", "This", "That", meaning = "Bular mening oyoq kiyimlarim."),
                fill("_ is a tall tree.", "That", "Those", "These", meaning = "Anavi baland daraxt."),
                fill("Look at _ stars!", "those", "that", "this", meaning = "Anavi yulduzlarga qara!"),
                order("This is my bag.", "Bu mening sumkam."),
                order("These apples are red.", "Bu olmalar qizil."),
                pick("Anavi mening uyim.", "That is my house.", "Those is my house.", "These is my house."),
                pick("Bular mening doʻstlarim.", "These are my friends.", "This are my friends.", "These is my friends."),
            ),
        ),
        Lesson(
            "en-have", EN, "Have va has",
            "«Menda bor» deyish uchun have ishlatiladi. He, she, it bilan has boʻladi: I have a cat, she has a dog.",
            listOf("I have a red ball." to "Mening qizil toʻpim bor.", "She has two brothers." to "Uning ikkita akasi bor."),
            listOf(
                fill("I _ a new bike.", "have", "has", meaning = "Mening yangi velosipedim bor."),
                fill("He _ a cat.", "has", "have", meaning = "Uning mushugi bor."),
                fill("We _ a big garden.", "have", "has", meaning = "Bizning katta bogʻimiz bor."),
                fill("My sister _ long hair.", "has", "have", meaning = "Singlimning sochi uzun."),
                order("They have three books.", "Ularda uchta kitob bor."),
                order("She has a blue dress.", "Uning koʻk koʻylagi bor."),
                pick("Mening akam bor.", "I have a brother.", "I has a brother.", "I am a brother."),
                pick("Uning telefoni bor.", "He has a phone.", "He have a phone.", "He is a phone."),
            ),
        ),
        Lesson(
            "en-plural", EN, "A, an va koʻplik",
            "Bitta narsa oldidan a qoʻyiladi, soʻz unli tovush bilan boshlansa an: a cat, an apple. Koʻplikda soʻz oxiriga -s qoʻshiladi: two cats. Baʼzi soʻzlar boshqacha: child, children.",
            listOf("an orange" to "bitta apelsin", "three dogs" to "uchta it"),
            listOf(
                fill("I have _ apple.", "an", "a", meaning = "Menda bitta olma bor."),
                fill("It is _ dog.", "a", "an", meaning = "Bu it."),
                fill("She has _ egg.", "an", "a", meaning = "Unda bitta tuxum bor."),
                fill("I see two _.", "cats", "cat", meaning = "Men ikkita mushukni koʻryapman."),
                fill("There are five _ in the park.", "children", "childs", "child", meaning = "Bogʻda beshta bola bor."),
                order("I have two sisters.", "Mening ikkita singlim bor."),
                pick("Bu tuxum.", "It is an egg.", "It is a egg.", "It is egg."),
                pick("Menda uchta qalam bor.", "I have three pencils.", "I have three pencil.", "I have a three pencils."),
            ),
        ),
        Lesson(
            "en-present", EN, "Har kuni: present simple",
            "Har doim yoki har kuni boʻladigan ish uchun feʼlning oʻzi ishlatiladi: I play. He, she, it bilan feʼlga -s qoʻshiladi: she plays, he reads.",
            listOf("I go to school every day." to "Men har kuni maktabga boraman.", "He likes ice cream." to "U muzqaymoqni yaxshi koʻradi."),
            listOf(
                fill("She _ milk every morning.", "drinks", "drink", meaning = "U har tongda sut ichadi."),
                fill("I _ football on Sundays.", "play", "plays", meaning = "Men yakshanba kunlari futbol oʻynayman."),
                fill("My dad _ in a bank.", "works", "work", meaning = "Dadam bankda ishlaydi."),
                fill("We _ English at school.", "learn", "learns", meaning = "Biz maktabda ingliz tilini oʻrganamiz."),
                order("He reads books every day.", "U har kuni kitob oʻqiydi."),
                order("They live in Tashkent.", "Ular Toshkentda yashaydi."),
                pick("Mushugim baliqni yaxshi koʻradi.", "My cat likes fish.", "My cat like fish.", "My cat liking fish."),
                pick("Men erta turaman.", "I get up early.", "I gets up early.", "I am get up early."),
            ),
        ),
        Lesson(
            "en-can", EN, "Can: qila olaman",
            "Can «qila olaman», can't «qila olmayman» degani. Can dan keyin feʼl oʻzgarmaydi: she can swim, he can't fly.",
            listOf("I can swim." to "Men suza olaman.", "Birds can fly." to "Qushlar ucha oladi."),
            listOf(
                fill("Fish _ swim.", "can", "can't", meaning = "Baliqlar suza oladi."),
                fill("A cat _ fly.", "can't", "can", meaning = "Mushuk ucha olmaydi."),
                fill("She can _ well.", "sing", "sings", "singing", meaning = "U yaxshi qoʻshiq ayta oladi."),
                fill("_ you help me?", "Can", "Is", "Are", meaning = "Menga yordam bera olasanmi?"),
                order("I can ride a bike.", "Men velosiped hayday olaman."),
                order("He can't swim.", "U suza olmaydi."),
                pick("Biz inglizcha gapira olamiz.", "We can speak English.", "We can speaks English.", "We cans speak English."),
                pick("Men ucha olmayman.", "I can't fly.", "I can't flying.", "I not can fly."),
            ),
        ),
        Lesson(
            "en-now", EN, "Hozir: present continuous",
            "Ayni paytda boʻlayotgan ish: am, is yoki are, keyin feʼlga -ing qoʻshiladi: I am reading, she is running, they are playing.",
            listOf("I am eating now." to "Men hozir ovqatlanyapman.", "They are playing outside." to "Ular tashqarida oʻynashyapti."),
            listOf(
                fill("She is _ a letter.", "writing", "write", "writes", meaning = "U xat yozyapti."),
                fill("We _ watching TV.", "are", "is", "am", meaning = "Biz televizor koʻryapmiz."),
                fill("I am _ now.", "sleeping", "sleep", "sleeps", meaning = "Men hozir uxlayapman."),
                fill("The dog _ running.", "is", "are", "am", meaning = "It yuguryapti."),
                order("He is drinking water.", "U suv ichyapti."),
                order("They are playing football.", "Ular futbol oʻynashyapti."),
                pick("Oyim ovqat pishiryapti.", "My mom is cooking.", "My mom cooking.", "My mom is cook."),
                pick("Men kitob oʻqiyapman.", "I am reading a book.", "I reading a book.", "I am read a book."),
            ),
        ),
        Lesson(
            "en-there", EN, "There is, there are; in, on, under",
            "«...da bor» deyish uchun bitta narsaga there is, koʻp narsaga there are. Joy: in (ichida), on (ustida), under (tagida).",
            listOf("There is a cat on the bed." to "Karavot ustida mushuk bor.", "There are two pens in the bag." to "Sumkada ikkita ruchka bor."),
            listOf(
                fill("There _ a book on the table.", "is", "are", meaning = "Stol ustida kitob bor."),
                fill("There _ three cups in the box.", "are", "is", meaning = "Qutida uchta piyola bor."),
                fill("The ball is _ the chair.", "under", "in", "on", meaning = "Toʻp stulning tagida."),
                fill("The milk is _ the fridge.", "in", "under", "on", meaning = "Sut muzlatgichning ichida."),
                order("There is a bird in the tree.", "Daraxtda qush bor."),
                order("The cat is on the bed.", "Mushuk karavot ustida."),
                pick("Sinfda koʻp bolalar bor.", "There are many children in the class.", "There is many children in the class.", "There are many child in the class."),
                pick("Qalam sumkaning ichida.", "The pencil is in the bag.", "The pencil is under the bag.", "The pencil are in the bag."),
            ),
        ),
        Lesson(
            "en-was", EN, "Oʻtgan zamon: was, were",
            "Kecha yoki oldin boʻlgan holat: I, he, she, it bilan was, you, we, they bilan were.",
            listOf("I was at home yesterday." to "Kecha men uyda edim.", "They were happy." to "Ular xursand edi."),
            listOf(
                fill("I _ tired yesterday.", "was", "were", meaning = "Kecha men charchagan edim."),
                fill("We _ at the park.", "were", "was", meaning = "Biz bogʻda edik."),
                fill("The weather _ cold.", "was", "were", meaning = "Havo sovuq edi."),
                fill("You _ late.", "were", "was", meaning = "Sen kechikkan eding."),
                order("She was in Samarkand.", "U Samarqandda edi."),
                order("They were good friends.", "Ular yaxshi doʻst edi."),
                pick("Kecha juda issiq edi.", "It was very hot yesterday.", "It were very hot yesterday.", "It is very hot yesterday."),
                pick("Biz maktabda edik.", "We were at school.", "We was at school.", "We be at school."),
            ),
        ),
        Lesson(
            "en-do", EN, "Savol: do va does",
            "Har kungi ish haqida savol do bilan boshlanadi: Do you like tea? He, she, it bilan does: Does she play chess? Does dan keyin feʼlga -s qoʻshilmaydi.",
            listOf("Do you like apples?" to "Olmani yaxshi koʻrasanmi?", "Does he speak English?" to "U inglizcha gapiradimi?"),
            listOf(
                fill("_ you like music?", "Do", "Does", meaning = "Musiqani yoqtirasanmi?"),
                fill("_ she have a brother?", "Does", "Do", meaning = "Uning akasi bormi?"),
                fill("Does he _ football?", "play", "plays", meaning = "U futbol oʻynaydimi?"),
                fill("_ they live here?", "Do", "Does", meaning = "Ular shu yerda yashaydimi?"),
                order("Do you speak English?", "Inglizcha gapirasanmi?"),
                order("Does your cat sleep a lot?", "Mushuging koʻp uxlaydimi?"),
                pick("Sen choy ichasanmi?", "Do you drink tea?", "Does you drink tea?", "Do you drinks tea?"),
                pick("U maktabga boradimi?", "Does she go to school?", "Does she goes to school?", "Do she go to school?"),
            ),
        ),

        // --- Russian ---
        Lesson(
            "ru-eto", RU, "Это: bu",
            "Rus tilida «bu» это boʻladi. «Bu nima?» Что это? «Bu kim?» Кто это? Gapga «...dir» kabi qoʻshimcha kerak emas: Это мама.",
            listOf("Это мой дом." to "Bu mening uyim.", "Кто это? Это папа." to "Bu kim? Bu dadam."),
            listOf(
                fill("_ это? Это стол.", "Что", "Кто", meaning = "Bu nima? Bu stol."),
                fill("_ это? Это мама.", "Кто", "Что", meaning = "Bu kim? Bu oyim."),
                fill("Что это? Это _.", "мяч", "мама", meaning = "Bu nima? Bu toʻp."),
                fill("Кто это? Это _.", "брат", "дом", meaning = "Bu kim? Bu akam."),
                order("Это наша школа.", "Bu bizning maktabimiz."),
                order("Кто это?", "Bu kim?"),
                pick("Bu mushuk.", "Это кошка.", "Это кошку.", "Эти кошка."),
                pick("Bu nima?", "Что это?", "Кто это?", "Где это?"),
            ),
        ),
        Lesson(
            "ru-ya", RU, "Я, ты, он, она",
            "Kishilik olmoshlari: я (men), ты (sen), он (u, oʻgʻil bola), она (u, qiz bola), мы (biz), вы (siz), они (ular). Feʼl kim qilayotganiga qarab oʻzgaradi: я читаю, ты читаешь, он читает.",
            listOf("Я читаю книгу." to "Men kitob oʻqiyapman.", "Мы играем." to "Biz oʻynayapmiz."),
            listOf(
                fill("Я _ книгу.", "читаю", "читает", "читаешь", meaning = "Men kitob oʻqiyapman."),
                fill("Ты _ по-русски?", "говоришь", "говорю", "говорит", meaning = "Sen ruscha gapirasanmi?"),
                fill("Он _ в футбол.", "играет", "играю", "играем", meaning = "U futbol oʻynayapti."),
                fill("Мы _ телевизор.", "смотрим", "смотрит", "смотрю", meaning = "Biz televizor koʻryapmiz."),
                fill("_ моя сестра.", "Она", "Он", meaning = "U mening singlim."),
                order("Она рисует кошку.", "U mushuk chizyapti."),
                order("Мы идём в школу.", "Biz maktabga ketyapmiz."),
                pick("Ular oʻynashyapti.", "Они играют.", "Они играет.", "Они играю."),
            ),
        ),
        Lesson(
            "ru-est", RU, "У меня есть: menda bor",
            "«Menda bor» у меня есть boʻladi. Sen: у тебя есть, u (oʻgʻil bola): у него есть, u (qiz bola): у неё есть. Savol: У тебя есть ручка?",
            listOf("У меня есть собака." to "Mening itim bor.", "У неё есть брат." to "Uning akasi bor."),
            listOf(
                fill("У _ есть кошка.", "меня", "я", meaning = "Mening mushugim bor."),
                fill("У _ есть велосипед?", "тебя", "ты", meaning = "Sening velosipeding bormi?"),
                fill("У _ есть сестра.", "него", "он", meaning = "Uning (oʻgʻil bolaning) singlisi bor."),
                fill("У неё _ кукла.", "есть", "это", meaning = "Uning qoʻgʻirchogʻi bor."),
                order("У меня есть мяч.", "Mening toʻpim bor."),
                order("У тебя есть ручка?", "Sening ruchkang bormi?"),
                pick("Uning (qiz bolaning) mushugi bor.", "У неё есть кошка.", "У она есть кошка.", "Она есть кошка."),
                pick("Mening akam bor.", "У меня есть брат.", "Я есть брат.", "У мне есть брат."),
            ),
        ),
        Lesson(
            "ru-moy", RU, "Мой, моя, моё",
            "Rus tilida soʻzlar uch turga boʻlinadi. Мой: мой дом, мой папа. Моя: моя мама, моя книга (oxiri -а, -я). Моё: моё окно, моё яблоко (oxiri -о, -е).",
            listOf("Это мой брат." to "Bu mening akam.", "Это моя школа." to "Bu mening maktabim."),
            listOf(
                fill("Это _ папа.", "мой", "моя", "моё", meaning = "Bu mening dadam."),
                fill("Это _ сестра.", "моя", "мой", "моё", meaning = "Bu mening singlim."),
                fill("Это _ яблоко.", "моё", "мой", "моя", meaning = "Bu mening olmam."),
                fill("Где _ ручка?", "моя", "мой", "моё", meaning = "Mening ruchkam qayerda?"),
                fill("_ кот спит.", "Мой", "Моя", "Моё", meaning = "Mening mushugim uxlayapti."),
                order("Это моя комната.", "Bu mening xonam."),
                pick("Bu mening derazam.", "Это моё окно.", "Это мой окно.", "Это моя окно."),
                pick("Bu mening stolim.", "Это мой стол.", "Это моя стол.", "Это моё стол."),
            ),
        ),
        Lesson(
            "ru-gde", RU, "Где? Qayerda?",
            "«Qayerda?» где boʻladi. Joy: в (ichida), на (ustida), под (tagida). Bu soʻzlardan keyin narsaning oxiri oʻzgaradi: стол, на столе; коробка, в коробке.",
            listOf("Книга на столе." to "Kitob stol ustida.", "Кот под стулом." to "Mushuk stul tagida."),
            listOf(
                fill("Где мама? Мама _ кухне.", "на", "под", meaning = "Oyim qayerda? Oyim oshxonada."),
                fill("Ручка _ сумке.", "в", "под", meaning = "Ruchka sumkaning ichida."),
                fill("Мяч под _.", "столом", "стол", meaning = "Toʻp stol tagida."),
                fill("Книга на _.", "полке", "полка", meaning = "Kitob javonda."),
                fill("_ мой телефон?", "Где", "Кто", "Что", meaning = "Telefonim qayerda?"),
                order("Кошка спит на диване.", "Mushuk divanda uxlayapti."),
                order("Где твой брат?", "Sening akang qayerda?"),
                pick("Olma qutida.", "Яблоко в коробке.", "Яблоко в коробка.", "Яблоко на коробка."),
            ),
        ),
    )
}
