package uz.famillyapp.parent

import uz.famillyapp.tr

import uz.famillyapp.R
import uz.famillyapp.Ui
import uz.famillyapp.child.Words

import android.os.Bundle
import android.widget.EditText
import org.json.JSONArray
import org.json.JSONObject

/**
 * A list of words the parents type for their child (the words from school, say): a name, the
 * language of the words, and one word a line as "cat - mushuk". The child learns these first.
 * Changing a list keeps the child's progress in the words that stay. Parents only.
 */
class WordListActivity : Screen() {
    private val child by lazy { intent.getStringExtra("child").orEmpty() }
    private val list by lazy { intent.getStringExtra("list")?.let { runCatching { JSONObject(it) }.getOrNull() } }
    private lateinit var name: EditText
    private lateinit var lines: EditText
    private var lang = "en"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        lang = list?.optString("lang")?.takeIf { it.isNotEmpty() } ?: "en"
        val start = list?.let { existing ->
            val array = existing.optJSONArray("words") ?: JSONArray()
            Words.listText((0 until array.length()).map { array.getJSONObject(it).let { w -> w.optString("text") to w.optString("meaning") } })
        }.orEmpty()
        name = field(tr("Masalan: Maktab, 3-dars"), list?.optString("title").orEmpty(), max = 80)
        lines = longField("cat - mushuk", start).apply { minLines = 8 }
        draw()
    }

    private fun languageName(code: String): String = when (code) {
        "en" -> tr("Ingliz tili")
        "ru" -> tr("Rus tili")
        "uz" -> tr("Oʻzbek tili")
        "de" -> tr("Nemis tili")
        "fr" -> tr("Fransuz tili")
        "tr" -> tr("Turk tili")
        "ar" -> tr("Arab tili")
        "ko" -> tr("Koreys tili")
        "zh" -> tr("Xitoy tili")
        "es" -> tr("Ispan tili")
        else -> code
    }

    private fun draw() {
        clear()
        (name.parent as? android.view.ViewGroup)?.removeView(name)
        (lines.parent as? android.view.ViewGroup)?.removeView(lines)
        title(if (list == null) tr("Yangi roʻyxat") else tr("Roʻyxatni oʻzgartirish"))
        groupTitle(tr("Nomi"))
        page.addView(name)
        gap(16)
        groupTitle(tr("Soʻzlar qaysi tilda"))
        page.addView(choices(Words.LANGUAGES.map { it to languageName(it) }, lang) { pick ->
            lang = pick
            draw()
        })
        gap(16)
        groupTitle(tr("Soʻzlar"))
        page.addView(text(tr("Har qatorga bitta soʻz: avval soʻz, keyin chiziqcha va maʼnosi. Masalan: apple - olma"), 13f, R.color.text_second))
        gap(8)
        page.addView(lines)
        gap(18)
        page.addView(Ui.button(this, tr("Saqlash")) { save() })
        if (list != null) {
            gap(10)
            page.addView(Ui.button(this, tr("Roʻyxatni oʻchirish"), primary = false) {
                confirm(tr("Bu roʻyxat va undagi soʻzlardagi yutuqlar oʻchiriladi."), tr("Oʻchirish")) { remove() }
            })
        }
    }

    private fun save() {
        val title = name.text.toString().trim()
        if (title.isEmpty()) return notice(tr("Roʻyxatga nom bering"), error = true)
        val (words, bad) = Words.parseList(lines.text.toString())
        if (bad.isNotEmpty()) {
            return notice(tr("Bu qatorlarni oʻqib boʻlmadi: {0}. Soʻz va maʼnosi orasiga chiziqcha qoʻying.", bad.take(3).joinToString("; ")), error = true)
        }
        if (words.isEmpty()) return notice(tr("Kamida bitta soʻz yozing"), error = true)
        if (words.size > 300) return notice(tr("Bir roʻyxatda koʻpi bilan 300 ta soʻz boʻladi"), error = true)
        val array = JSONArray()
        for ((text, meaning) in words) array.put(JSONObject().put("text", text).put("meaning", meaning))
        val body = JSONObject().put("title", title).put("lang", lang).put("words", array)
        val existing = list
        val (method, path) = if (existing == null) {
            "POST" to "children/$child/words/lists/"
        } else {
            "PATCH" to "children/$child/words/lists/${existing.optString("id")}/"
        }
        call(method, path, body) { reply ->
            if (failed(reply)) return@call
            finishWith(tr("Saqlandi"))
        }
    }

    private fun remove() {
        val id = list?.optString("id") ?: return
        call("DELETE", "children/$child/words/lists/$id/") { reply ->
            if (failed(reply)) return@call
            finishWith(tr("Roʻyxat oʻchirildi"))
        }
    }
}
