package uz.famillyapp.parent

import uz.famillyapp.tr

import uz.famillyapp.R
import uz.famillyapp.Ui
import uz.famillyapp.lib.Links

import android.app.AlertDialog
import android.os.Bundle
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * The child's internet: the browser closed with only the allowed sites open inside Birga, the
 * YouTube app closed with only the chosen videos playing inside Birga, and study time, when only
 * one subject's apps, sites and videos open.
 */
class InternetActivity : Screen() {
    private val child by lazy { intent.getStringExtra("child").orEmpty() }
    private val name by lazy { intent.getStringExtra("name").orEmpty() }
    private val parent by lazy { intent.getStringExtra("parent") != "0" }
    private var rule = JSONObject()
    private var items = JSONArray()
    private var appSubjects = listOf<String>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        loading(tr("Saytlar, YouTube va dars"))
        load()
    }

    private fun load() {
        call("GET", "children/$child/screen-rule/") { first ->
            if (!first.ok) return@call trouble(tr("Saytlar, YouTube va dars"), first) { load() }
            rule = first.obj ?: JSONObject()
            call("GET", "children/$child/allowed/") { second ->
                if (!second.ok) return@call trouble(tr("Saytlar, YouTube va dars"), second) { load() }
                items = second.arr
                call("GET", "children/$child/apps/") { third ->
                    val apps = third.obj?.optJSONArray("apps") ?: JSONArray()
                    appSubjects = (0 until apps.length()).map { apps.getJSONObject(it).optString("subject").trim() }
                        .filter { it.isNotEmpty() && it != "null" }
                    draw()
                }
            }
        }
    }

    private fun list(): List<JSONObject> = (0 until items.length()).map { items.getJSONObject(it) }
    private fun sites() = list().filter { it.optString("kind") == "site" }
    private fun videos() = list().filter { it.optString("kind") != "site" }

    private fun subjects(): List<String> =
        (list().map { it.optString("subject").trim() } + appSubjects)
            .filter { it.isNotEmpty() }
            .distinctBy { it.lowercase() }
            .sortedBy { it.lowercase() }

    private fun draw() {
        clear()
        title(tr("Saytlar, YouTube va dars"))
        page.addView(text(tr("{0} telefonida nima ochilishini shu yerda tanlaysiz.", name), 14f, R.color.text_second))
        gap(16)
        study()
        browser()
        youtube()
        gap(4)
        page.addView(text(tr("Qoidalar bola telefoniga 2 daqiqa ichida yetadi."), 13f, R.color.text_second))
    }

    // --- Study time ---

    private fun study() {
        groupTitle(tr("Dars vaqti"))
        val group = group()
        val until = rule.optString("study_until").takeIf { it.isNotEmpty() && it != "null" && isFuture(it) }
        val subject = rule.optString("study_subject").takeIf { it != "null" }.orEmpty()
        if (until != null) {
            group.addView(line(R.drawable.ic_school, R.color.brand_tint, tr("Hozir dars: {0}", subject.ifEmpty { tr("barcha darslar") }),
                hint = tr("{0} gacha faqat shu darsning ilovalari, saytlari va videolari ochiq.", Texts.time(until)), chevron = false, last = !parent))
            if (parent) {
                group.addView(line(R.drawable.ic_time, R.color.rose_tint, tr("Dars vaqtini tugatish"), last = true) {
                    patch(JSONObject().put("study_until", JSONObject.NULL))
                })
            }
        } else {
            group.addView(line(R.drawable.ic_school, R.color.brand_tint, tr("Dars vaqti oʻchiq"),
                hint = tr("Yoqsangiz, belgilangan vaqtgacha faqat bitta darsning ilovalari, saytlari va videolari ochiladi. Qoʻngʻiroqlar va doim ochiq ilovalar ishlaydi."),
                chevron = false, last = !parent))
            if (parent) {
                group.addView(line(R.drawable.ic_time, R.color.teal_tint, tr("Dars vaqtini boshlash"), last = true) { pickSubject() })
            }
        }
        page.addView(group)
        gap(18)
    }

    private fun pickSubject() {
        val subjects = subjects()
        if (subjects.isEmpty()) {
            confirm(tr("Hali hech bir ilova, sayt yoki video darsga belgilanmagan. Dars vaqtida faqat qoʻngʻiroq va doim ochiq ilovalar ishlaydi. Baribir boshlansinmi?"), tr("Boshlash")) {
                pickLength("")
            }
            return
        }
        val names = (subjects + tr("Hamma darslar")).toTypedArray()
        uz.famillyapp.Ask(this)
            .setTitle(tr("Qaysi dars?"))
            .setItems(names) { _, which -> pickLength(if (which < subjects.size) subjects[which] else "") }
            .setNegativeButton(tr("Bekor qilish"), null)
            .show()
    }

    private fun pickLength(subject: String) {
        val minutes = listOf(30, 45, 60, 90, 120)
        val names = minutes.map { Texts.minutes(it * 60) }.toTypedArray()
        uz.famillyapp.Ask(this)
            .setTitle(tr("Qancha vaqt?"))
            .setItems(names) { _, which ->
                val until = Api.now().plusSeconds(minutes[which] * 60L).toString()
                patch(JSONObject().put("study_subject", subject).put("study_until", until))
            }
            .setNegativeButton(tr("Bekor qilish"), null)
            .show()
    }

    // --- Browser and sites ---

    private fun browser() {
        groupTitle(tr("Brauzer va saytlar"))
        val group = group()
        val on = rule.optBoolean("web_filter")
        group.addView(line(R.drawable.ic_globe, R.color.teal_tint, tr("Faqat ruxsat berilgan saytlar"),
            hint = tr("Chrome va boshqa brauzerlar yopiladi. Quyidagi saytlar Birga ichida ochiladi."),
            end = switch(on, locked = !parent), last = sites().isEmpty() && !parent,
            onTap = if (parent) ({ patch(JSONObject().put("web_filter", !on)) }) else null))
        val sites = sites()
        sites.forEachIndexed { index, site ->
            group.addView(line(R.drawable.ic_globe, R.color.bg, site.optString("title").ifEmpty { site.optString("ref") },
                hint = hint(site), last = index == sites.lastIndex && !parent,
                onTap = if (parent) ({ itemMenu(site) }) else null))
        }
        if (parent) {
            group.addView(line(R.drawable.ic_edit, R.color.brand_tint, tr("Sayt qoʻshish"), last = true) { addSite() })
        }
        page.addView(group)
        gap(18)
    }

    private fun addSite() {
        ask(tr("Sayt manzili. Uning barcha sahifalari ochiladi."), tr("Masalan, kitob.uz"), tr("Qoʻshish")) { typed ->
            val domain = Links.site(typed)
            if (domain == null) {
                notice(tr("Bu sayt manziliga oʻxshamaydi. Masalan: kitob.uz"), error = true)
                return@ask
            }
            add(JSONObject().put("kind", "site").put("ref", domain).put("title", domain).put("subject", ""))
        }
    }

    // --- YouTube ---

    private fun youtube() {
        groupTitle(tr("YouTube"))
        val group = group()
        val on = rule.optBoolean("youtube_filter")
        group.addView(line(R.drawable.ic_play, R.color.saffron_tint, tr("YouTube faqat tanlangan videolar"),
            hint = tr("Yoqilganda YouTube ilovasi yopiq: unda bola koʻrmasligi kerak boʻlgan videolar ham chiqadi. Bola video darslarni va siz tanlagan videolarni Birga ichida koʻradi."),
            end = switch(on, locked = !parent), last = videos().isEmpty() && !parent,
            onTap = if (parent) ({ patch(JSONObject().put("youtube_filter", !on)) }) else null))
        val videos = videos()
        videos.forEachIndexed { index, video ->
            group.addView(line(R.drawable.ic_play, R.color.bg, video.optString("title").ifEmpty { kindName(video) },
                hint = hint(video), last = index == videos.lastIndex && !parent,
                onTap = if (parent) ({ itemMenu(video) }) else null))
        }
        if (parent) {
            group.addView(line(R.drawable.ic_edit, R.color.brand_tint, tr("Video, pleylist yoki kanal qoʻshish"),
                hint = tr("Oila Premium tarifida"), last = true) { addVideo() })
        }
        page.addView(group)
        if (on && !rule.optBoolean("web_filter")) {
            gap(8)
            page.addView(text(tr("YouTube brauzerda ham ochilmasligi uchun brauzer filtrini ham yoqing."), 14f, R.color.danger))
        }
        gap(18)
    }

    private fun kindName(item: JSONObject): String = when (item.optString("kind")) {
        "playlist" -> tr("Pleylist")
        "channel" -> tr("Kanal")
        "site" -> tr("Sayt")
        else -> tr("Video")
    }

    private fun hint(item: JSONObject): String {
        val subject = item.optString("subject").trim()
        val first = if (item.optString("kind") == "site") item.optString("ref") else kindName(item)
        return if (subject.isEmpty()) first else tr("{0} · Dars: {1}", first, subject)
    }

    private fun addVideo() {
        ask(tr("YouTube havolasini qoʻying: video, pleylist yoki kanal. YouTube ilovasida Ulashish, keyin Nusxa olish."),
            tr("youtube.com/…"), tr("Qoʻshish")) { typed ->
            val found = Links.youtube(typed)
            val handle = if (found == null) Links.youtubeHandle(typed) else null
            if (found == null && handle == null) {
                notice(tr("Bu YouTube havolasiga oʻxshamaydi."), error = true)
                return@ask
            }
            toast(tr("Nomini olyapman…"))
            work({ describe(found, handle) }) { result ->
                if (result == null) {
                    notice(tr("Kanal topilmadi. Internetni tekshirib, qayta urinib koʻring."), error = true)
                } else {
                    add(JSONObject().put("kind", result.first.kind).put("ref", result.first.ref).put("title", result.second).put("subject", ""))
                }
            }
        }
    }

    /** The id and a name for the list, asked from YouTube; a channel's @name becomes its id. */
    private fun describe(found: Links.YouTube?, handle: String?): Pair<Links.YouTube, String>? {
        if (found == null) {
            val page = fetch("https://www.youtube.com/$handle") ?: return null
            val id = Links.channelIdIn(page) ?: return null
            return Links.YouTube("channel", id) to (Links.pageTitle(page) ?: handle.orEmpty())
        }
        val address = when (found.kind) {
            "video" -> "https://www.youtube.com/watch?v=${found.ref}"
            "playlist" -> "https://www.youtube.com/playlist?list=${found.ref}"
            else -> "https://www.youtube.com/channel/${found.ref}"
        }
        val title = if (found.kind == "channel") {
            fetch(address)?.let { Links.pageTitle(it) }
        } else {
            fetch("https://www.youtube.com/oembed?format=json&url=" + URLEncoder.encode(address, "UTF-8"))
                ?.let { runCatching { JSONObject(it).optString("title") }.getOrNull() }
        }
        val fallback = when (found.kind) {
            "playlist" -> tr("Pleylist")
            "channel" -> tr("Kanal")
            else -> tr("Video")
        }
        return found to (title?.trim()?.take(120)?.ifEmpty { null } ?: fallback)
    }

    private fun fetch(address: String): String? {
        var connection: HttpURLConnection? = null
        return try {
            connection = URL(address).openConnection() as HttpURLConnection
            connection.connectTimeout = 8_000
            connection.readTimeout = 10_000
            connection.setRequestProperty("Accept-Language", "en")
            if (connection.responseCode !in 200..299) return null
            connection.inputStream.use { stream ->
                val bytes = stream.readNBytesCompat(2_000_000)
                String(bytes, Charsets.UTF_8)
            }
        } catch (e: Exception) {
            null
        } finally {
            connection?.disconnect()
        }
    }

    private fun java.io.InputStream.readNBytesCompat(limit: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(16_384)
        while (out.size() < limit) {
            val read = read(buffer)
            if (read < 0) break
            out.write(buffer, 0, read)
        }
        return out.toByteArray()
    }

    // --- One site or video ---

    private fun itemMenu(item: JSONObject) {
        val subject = item.optString("subject").trim()
        val options = arrayOf(
            if (subject.isEmpty()) tr("Darsga belgilash") else tr("Dars: {0} · oʻzgartirish", subject),
            tr("Nomini oʻzgartirish"),
            tr("Oʻchirish"),
        )
        uz.famillyapp.Ask(this)
            .setTitle(item.optString("title").ifEmpty { item.optString("ref") })
            .setItems(options) { _, which ->
                when (which) {
                    0 -> ask(tr("Qaysi dars uchun? Dars vaqtida faqat shu darsning narsalari ochiladi. Boʻsh qoldirsangiz, belgi olinadi."),
                        tr("Masalan, Matematika"), tr("Saqlash"), value = subject, max = 40) { typed -> change(item) { it.put("subject", typed.take(40)) } }
                    1 -> ask(tr("Bola koʻradigan nom"), tr("Nomi"), tr("Saqlash"), value = item.optString("title")) { typed ->
                        change(item) { it.put("title", typed.take(120).ifEmpty { item.optString("ref") }) }
                    }
                    else -> confirm(tr("Roʻyxatdan olib tashlansinmi?"), tr("Oʻchirish")) { save(list().filterNot { same(it, item) }) }
                }
            }
            .setNegativeButton(tr("Bekor qilish"), null)
            .show()
    }

    private fun same(a: JSONObject, b: JSONObject) = a.optString("kind") == b.optString("kind") && a.optString("ref") == b.optString("ref")

    private fun change(item: JSONObject, edit: (JSONObject) -> Unit) {
        save(list().map { if (same(it, item)) JSONObject(it.toString()).also(edit) else it })
    }

    private fun add(item: JSONObject) {
        if (list().any { same(it, item) }) {
            notice(tr("Bu roʻyxatda bor."), error = true)
            return
        }
        save(list() + item)
    }

    /** The server takes the whole list at once. */
    private fun save(next: List<JSONObject>) {
        val body = JSONArray()
        for (item in next) {
            body.put(JSONObject().put("kind", item.optString("kind")).put("ref", item.optString("ref"))
                .put("title", item.optString("title")).put("subject", item.optString("subject")))
        }
        call("PUT", "children/$child/allowed/", body) { reply ->
            if (failed(reply)) return@call
            toast(tr("Saqlandi"))
            load()
        }
    }

    private fun patch(body: JSONObject) {
        call("PATCH", "children/$child/screen-rule/", body) { reply ->
            if (failed(reply)) return@call
            load()
        }
    }

    private fun isFuture(text: String): Boolean = try {
        java.time.OffsetDateTime.parse(text).toInstant().isAfter(Api.now())
    } catch (e: Exception) {
        false
    }
}
