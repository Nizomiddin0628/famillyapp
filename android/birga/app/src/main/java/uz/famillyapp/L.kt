package uz.famillyapp

/**
 * The app's three languages (0.12): Uzbek, Russian and English. Every text the app shows goes
 * through [tr]. Its key is the Uzbek text as written in the code, with {0}, {1}... where values go:
 *
 *     tr("Bugun: {0} km", Format.km(metres))
 *
 * The translations are in assets/i18n/ru.tsv and en.tsv: the key, a tab, the translation (a line
 * break inside is written \n). A translation may pick a word by a number: {0|шаг|шага|шагов}
 * (Russian: one, two to four, five and more) or {0|step|steps} (English: one, more). A key with no
 * translation shows in Uzbek; tools/i18n/check.py finds any that is missing before a build.
 *
 * No Android here, so the checks on the computer use the same texts (in Uzbek).
 */
object L {
    const val UZ = "uz"
    const val RU = "ru"
    const val EN = "en"
    val ALL = listOf(UZ, RU, EN)

    @Volatile
    var lang = UZ
        private set

    @Volatile
    private var table: Map<String, String> = emptyMap()

    /** The language in use from now on, with its translations ([translations] empty for Uzbek). */
    fun use(language: String, translations: Map<String, String>) {
        table = translations
        lang = if (language in ALL) language else UZ
    }

    fun tr(key: String, vararg args: Any?): String {
        var text = if (lang == UZ) key else table[key] ?: key
        if (text.indexOf('{') < 0) return text
        if (text.indexOf('|') >= 0) text = PLURAL.replace(text) { match -> form(match.groupValues[2].split('|'), args.getOrNull(match.groupValues[1].toInt())) }
        for (i in args.indices) text = text.replace("{$i}", args[i].toString())
        return text
    }

    private val PLURAL = Regex("""\{(\d+)\|([^{}]*)\}""")

    /** The word form for the number in [value] ("12 430" counts as 12430; "1,24" takes the last form). */
    private fun form(forms: List<String>, value: Any?): String {
        val text = value?.toString().orEmpty()
        val last = forms.last()
        if (text.contains(',') || text.contains('.')) return last
        val n = text.filter { it.isDigit() }.toLongOrNull() ?: return last
        return when {
            forms.size >= 3 -> when {
                n % 10 == 1L && n % 100 != 11L -> forms[0]
                n % 10 in 2..4 && n % 100 !in 12..14 -> forms[1]
                else -> forms[2]
            }
            forms.size == 2 -> if (n == 1L) forms[0] else forms[1]
            else -> last
        }
    }

    /** One translation file: "key<TAB>translation" per line; \n, \t and \\ inside are escaped. Lines starting with # are notes. */
    fun parse(text: String): Map<String, String> {
        val out = HashMap<String, String>()
        for (line in text.split('\n')) {
            if (line.isEmpty() || line.startsWith("#")) continue
            val tab = line.indexOf('\t')
            if (tab <= 0) continue
            val value = unescape(line.substring(tab + 1).trimEnd('\r'))
            if (value.isNotEmpty()) out[unescape(line.substring(0, tab))] = value
        }
        return out
    }

    private fun unescape(text: String): String {
        if (text.indexOf('\\') < 0) return text
        val out = StringBuilder(text.length)
        var i = 0
        while (i < text.length) {
            val c = text[i]
            if (c == '\\' && i + 1 < text.length) {
                when (text[i + 1]) {
                    'n' -> out.append('\n')
                    't' -> out.append('\t')
                    '\\' -> out.append('\\')
                    else -> out.append(c).append(text[i + 1])
                }
                i += 2
            } else {
                out.append(c)
                i++
            }
        }
        return out.toString()
    }
}

/** A text in the language in use; see [L]. */
fun tr(key: String, vararg args: Any?): String = L.tr(key, *args)
