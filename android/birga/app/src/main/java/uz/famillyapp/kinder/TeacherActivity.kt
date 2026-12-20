package uz.famillyapp.kinder

import uz.famillyapp.R
import uz.famillyapp.Ui
import uz.famillyapp.parent.Api
import uz.famillyapp.parent.Kind
import uz.famillyapp.parent.Screen
import uz.famillyapp.parent.Texts
import uz.famillyapp.tr

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.widget.LinearLayout
import org.json.JSONArray
import org.json.JSONObject

/** The teacher's part: its bottom menu and the group in use (a teacher may have several). */
object Teacher {
    enum class Place { TODAY, GROUP, INBOX, PROFILE }

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences("kinder", Context.MODE_PRIVATE)

    fun group(context: Context): String = prefs(context).getString("group", "") ?: ""

    fun setGroup(context: Context, id: String) {
        prefs(context).edit().putString("group", id).apply()
    }

    /** The bottom menu: Bugun stays underneath, the other three replace each other above it. */
    fun menu(screen: Screen, page: LinearLayout, current: Place, unread: Int = 0) {
        val places = listOf(
            Triple(Place.TODAY, tr("Bugun"), R.drawable.ic_home),
            Triple(Place.GROUP, tr("Guruh"), R.drawable.ic_family),
            Triple(Place.INBOX, if (unread > 0) tr("Xabarlar · {0}", unread) else tr("Xabarlar"), R.drawable.ic_send),
            Triple(Place.PROFILE, tr("Profil"), R.drawable.ic_person),
        )
        Ui.menu(screen, page, places.map { (place, name, icon) ->
            Ui.Place(name, icon, place == current) {
                if (place == current) return@Place
                if (place == Place.TODAY) {
                    screen.finish()
                    return@Place
                }
                val target = when (place) {
                    Place.GROUP -> GroupActivity::class.java
                    Place.INBOX -> InboxActivity::class.java
                    else -> TeacherProfileActivity::class.java
                }
                screen.startActivity(Intent(screen, target))
                if (current != Place.TODAY) screen.finish()
            }
        })
    }
}

/**
 * The teacher's «Bugun» (design: Teacher-Today): the group, how many came, are absent and not
 * marked yet, and what to watch today: food (with the cook's list), medicine with its time and
 * «Berdim», who picks up whom, who is absent and why, other notes, the standing notes (allergies),
 * the day's menu. «Davomat» marks each child came, absent or picked up (the family gets a push).
 * A teacher with no group yet makes one here, or joins one as a second teacher with its code.
 */
class TeacherActivity : Screen() {
    private var groups: List<JSONObject> = emptyList()
    private var day: JSONObject? = null
    private var marking = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // The moving logo until the day's answer is drawn.
        uz.famillyapp.Splash.cover(this, savedInstanceState, waits = true)
        uz.famillyapp.PushInbox.askOnce(this)
        loading(tr("Bugun"), back = false)
    }

    override fun onResume() {
        super.onResume()
        load()
    }

    private fun load() {
        work({
            val list = Api.call(this, "GET", "kinder/groups/")
            if (!list.ok) return@work list to null
            val all = Kinder.list(list.arr)
            val chosen = all.firstOrNull { it.optString("id") == Teacher.group(this) } ?: all.firstOrNull()
            list to chosen?.let { Api.call(this, "GET", "kinder/groups/${it.optString("id")}/today/") }
        }) { (list, today) ->
            uz.famillyapp.Splash.ready(this)
            if (!list.ok) {
                trouble(tr("Bugun"), list, back = false) { load() }
                return@work
            }
            groups = Kinder.list(list.arr)
            if (groups.isEmpty()) {
                setup()
                return@work
            }
            if (today == null || !today.ok) {
                trouble(tr("Bugun"), today ?: list, back = false) { load() }
                return@work
            }
            day = today.obj
            Teacher.setGroup(this, day?.optJSONObject("group")?.optString("id").orEmpty())
            draw()
        }
    }

    private fun draw() {
        val today = day ?: return
        val group = today.optJSONObject("group") ?: JSONObject()
        val groupId = group.optString("id")
        clear()
        if (groups.size > 1) {
            page.addView(Kinder.chips(this, groups.map { it.optString("id") to it.optString("name") }, setOf(groupId)) { id ->
                Teacher.setGroup(this, id)
                load()
            })
            gap(12)
        }
        val head = Ui.card(this, R.color.brand, 20)
        head.addView(Ui.label(this, "«${group.optString("name")}»" + if (group.optString("kind") == "school") "" else tr(" guruhi"), 20f, R.color.on_brand, heading = true))
        head.addView(Ui.label(this, listOf(Texts.date(java.time.LocalDate.parse(today.optString("date"))), group.optString("place")).filter { it.isNotBlank() }.joinToString(" · "), 14f, R.color.on_brand_soft))
        head.addView(Ui.gap(this, 14))
        val counts = today.optJSONObject("counts") ?: JSONObject()
        val tiles = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        for ((index, item) in listOf("present" to tr("keldi"), "absent" to tr("kelmaydi"), "unmarked" to tr("belgilanmagan")).withIndex()) {
            val box = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                background = Ui.rounded(this@TeacherActivity, R.color.card, 16)
                setPadding(0, Ui.dp(this@TeacherActivity, 10), 0, Ui.dp(this@TeacherActivity, 10))
            }
            box.addView(Ui.label(this, counts.optInt(item.first).toString(), 22f, heading = true).apply { gravity = Gravity.CENTER })
            box.addView(Ui.label(this, item.second, 12f, R.color.text_second, weight = 600).apply { gravity = Gravity.CENTER })
            tiles.addView(box, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { if (index > 0) leftMargin = Ui.dp(this@TeacherActivity, 8) })
        }
        head.addView(tiles)
        head.addView(Ui.gap(this, 12))
        head.addView(Ui.label(this, if (marking) tr("Davomatni yopish") else tr("Davomat"), 16f, R.color.brand_text, weight = 700).apply {
            gravity = Gravity.CENTER
            minHeight = Ui.dp(this@TeacherActivity, 48)
            background = Ui.rounded(this@TeacherActivity, R.color.card, 14)
            Ui.tap(this, 14) {
                marking = !marking
                draw()
            }
        })
        page.addView(head)
        gap(12)
        val pending = today.optInt("pending")
        if (pending > 0) {
            page.addView(Ui.button(this, tr("{0} ta yangi qoʻshilish soʻrovi", pending)) { startActivity(Intent(this, GroupActivity::class.java)) })
            gap(12)
        }
        if (marking) attendance(today, groupId) else attention(today, groupId)
        Teacher.menu(this, page, Teacher.Place.TODAY, today.optInt("unread"))
    }

    // --- What to watch today ---------------------------------------------------------------------------

    private fun attention(today: JSONObject, groupId: String) {
        val notes = Kinder.list(today.optJSONArray("notes"))
        val standing = Kinder.list(today.optJSONArray("standing"))
        section(tr("Bugun eʼtibor bering"))
        if (notes.isEmpty() && standing.isEmpty()) page.addView(text(tr("Bugun ota-onalardan xabar yoʻq."), 15f, R.color.text_second))
        for (kind in Kinder.KINDS) {
            val mine = notes.filter { it.optString("kind") == kind }
            val lasting = if (kind == Kinder.FOOD) standing.filter { it.optString("kind") in setOf("allergy", "food") } else emptyList()
            if (mine.isEmpty() && lasting.isEmpty()) continue
            val head = row(Kinder.pill(this, "${Kinder.kindName(kind)} · ${mine.size + lasting.size}", Kinder.kindTint(kind)).apply {
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { gravity = Gravity.START }
            })
            val headBox = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            headBox.addView(head, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            if (kind == Kinder.FOOD) {
                headBox.addView(text(tr("Oshpazga roʻyxat"), 14f, R.color.brand_text, 700).apply {
                    minHeight = Ui.dp(this@TeacherActivity, 40)
                    gravity = Gravity.CENTER_VERTICAL
                    Ui.tap(this, 10) { shareCookList(mine, lasting) }
                })
            }
            page.addView(headBox)
            gap(6)
            for (note in mine) {
                val id = note.optString("id")
                val actions = ArrayList<Pair<String, () -> Unit>>()
                if (kind == Kinder.MEDICINE && note.isNull("done_at")) actions.add(tr("Berdim") to { act("kinder/notes/$id/done/") })
                if (note.isNull("seen_at")) actions.add(tr("Koʻrdim") to { act("kinder/notes/$id/seen/") })
                val status = when {
                    !note.isNull("done_at") -> tr("Berildi {0}", Texts.clock(note.optString("done_at")))
                    !note.isNull("seen_at") -> tr("Koʻrildi {0}", Texts.clock(note.optString("seen_at")))
                    else -> tr("Yangi")
                }
                val card = Kinder.noteCard(this, note, status, child = note.optString("child"), actions = actions)
                Ui.tap(card, 16) { openThread(note.optString("enrollment"), note.optString("child")) }
                page.addView(card)
                gap(8)
            }
            for (item in lasting) {
                val card = Ui.card(this, R.color.saffron_tint)
                card.addView(text(item.optString("child"), 16f, weight = 700))
                card.addView(text(item.optString("text") + " · " + tr("doim"), 15f))
                Ui.tap(card, 16) { openThread(item.optString("enrollment"), item.optString("child")) }
                page.addView(card)
                gap(8)
            }
            gap(6)
        }
        val others = standing.filter { it.optString("kind") !in setOf("allergy", "food") }
        if (others.isNotEmpty()) {
            section(tr("Doimiy eslatmalar"))
            for (item in others) {
                page.addView(text("${item.optString("child")}: ${item.optString("text")}", 15f))
                gap(4)
            }
        }
        // The day's menu: the parents pick from it what the child must not get.
        gap(10)
        val menu = Kinder.strings(today.optJSONArray("menu"))
        val box = group()
        val title = row(text(tr("Bugungi menyu"), 16f, weight = 700).apply { layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f) })
        title.addView(text(if (menu.isEmpty()) tr("Qoʻyish") else tr("Oʻzgartirish"), 14f, R.color.brand_text, 700).apply {
            minHeight = Ui.dp(this@TeacherActivity, 40)
            gravity = Gravity.CENTER_VERTICAL
            Ui.tap(this, 10) { editMenu(groupId, menu) }
        })
        box.addView(title)
        box.addView(text(if (menu.isEmpty()) tr("Menyuni ertalab qoʻysangiz, ota-onalar undan bolaga nima bermaslikni tanlaydi.") else menu.joinToString(" · "), 15f,
            if (menu.isEmpty()) R.color.text_second else R.color.text))
        page.addView(box)
    }

    private fun openThread(enrollment: String, child: String) {
        open(ThreadActivity::class.java, "enrollment" to enrollment, "title" to child, "role" to "teacher")
    }

    private fun act(path: String) {
        call("POST", path) { reply -> if (!failed(reply)) load() }
    }

    private fun shareCookList(food: List<JSONObject>, lasting: List<JSONObject>) {
        val group = day?.optJSONObject("group")
        val lines = ArrayList<String>()
        lines.add(tr("«{0}» guruhi, {1}: ovqat boʻyicha eslatmalar", group?.optString("name").orEmpty(), Texts.date(java.time.LocalDate.now())))
        for (note in food) lines.add("• ${note.optString("child")}: ${Kinder.noteLine(note)}")
        for (item in lasting) lines.add("• ${item.optString("child")}: ${item.optString("text")} (${tr("doim")})")
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, lines.joinToString("\n"))
        startActivity(Intent.createChooser(send, tr("Oshpazga roʻyxat")))
    }

    private fun editMenu(groupId: String, menu: List<String>) {
        ask(tr("Bugungi menyu"), tr("Har bir ovqat yangi qatorda yoki vergul bilan"), tr("Saqlash"), value = menu.joinToString(", ")) { value ->
            val items = value.split('\n', ',').map { it.trim().take(80) }.filter { it.isNotEmpty() }.take(20)
            call("PUT", "kinder/groups/$groupId/menu/", JSONObject().put("items", JSONArray(items))) { reply -> if (!failed(reply)) load() }
        }
    }

    // --- Attendance --------------------------------------------------------------------------------------

    private fun attendance(today: JSONObject, groupId: String) {
        section(tr("Davomat"))
        page.addView(text(tr("Kelganini, kelmaganini va olib ketilganini belgilang: ota-onaga darhol xabar boradi."), 14f, R.color.text_second))
        gap(10)
        val pickups = Kinder.list(today.optJSONArray("notes")).filter { it.optString("kind") == Kinder.PICKUP }
            .associate { it.optString("enrollment") to it.optString("person") }
        for (child in Kinder.list(today.optJSONArray("children"))) {
            val card = Ui.card(this)
            val name = child.optString("name")
            val attendance = child.optJSONObject("attendance")
            card.addView(text(name, 16f, weight = 700))
            card.addView(text(Kinder.attendanceLine(attendance), 13f, R.color.text_second))
            card.addView(Ui.gap(this, 8))
            val state = attendance?.optString("status").orEmpty()
            val buttons = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            val choices = listOf("present" to tr("Keldi"), "absent" to tr("Kelmadi"), "left" to tr("Ketdi"))
            for ((index, choice) in choices.withIndex()) {
                val (code, label) = choice
                val on = code == state
                buttons.addView(Ui.label(this, label, 14f, if (on) R.color.on_brand else R.color.brand_text, weight = 700).apply {
                    gravity = Gravity.CENTER
                    minHeight = Ui.dp(this@TeacherActivity, 44)
                    background = Ui.rounded(this@TeacherActivity, if (on) R.color.brand else R.color.brand_tint, 12)
                    Ui.tap(this, 12, onDark = on) {
                        if (code == "left") {
                            ask(tr("{0}ni kim olib ketdi?", name), tr("Masalan: onasi"), tr("Saqlash"), Kind.NAME, pickups[child.optString("enrollment")].orEmpty()) { who ->
                                mark(groupId, child.optString("child"), code, who)
                            }
                        } else {
                            mark(groupId, child.optString("child"), code, "")
                        }
                    }
                }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { if (index > 0) leftMargin = Ui.dp(this@TeacherActivity, 8) })
            }
            card.addView(buttons)
            page.addView(card)
            gap(8)
        }
    }

    private fun mark(groupId: String, child: String, state: String, who: String) {
        call("POST", "kinder/groups/$groupId/attendance/", JSONObject().put("child", child).put("status", state).put("picked_by", who.take(80))) { reply ->
            if (!failed(reply)) load()
        }
    }

    // --- No group yet ------------------------------------------------------------------------------------

    private fun setup() {
        clear()
        title(tr("Guruh yarating"), back = false)
        page.addView(text(tr("Ota-onalar bolalari haqida shu yerga yozadi: ovqat, dori, kim olib ketadi, kelmasligi. Siz koʻrganingizni belgilaysiz va javob berasiz."), 15f, R.color.text_second))
        gap(14)
        val card = Ui.card(this, radiusDp = 20)
        var kind = "kindergarten"
        val kinds = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        fun drawKinds() {
            kinds.removeAllViews()
            kinds.addView(Kinder.chips(this, listOf("kindergarten" to tr("Bogʻcha guruhi"), "school" to tr("Maktab sinfi")), setOf(kind)) {
                kind = it
                drawKinds()
            })
        }
        drawKinds()
        card.addView(kinds)
        card.addView(Ui.gap(this, 10))
        val name = field(tr("Guruh nomi, masalan: Quyoshcha yoki 3-«A»"), kind = Kind.TEXT, max = 80)
        card.addView(name)
        card.addView(Ui.gap(this, 8))
        val place = field(tr("Bogʻcha yoki maktab, masalan: 12-son bogʻcha"), kind = Kind.TEXT)
        card.addView(place)
        card.addView(Ui.gap(this, 12))
        card.addView(Ui.button(this, tr("Yaratish")) {
            val value = name.text.toString().trim()
            if (value.isEmpty()) {
                notice(tr("Guruh nomini yozing"), error = true)
                return@button
            }
            call("POST", "kinder/groups/", JSONObject().put("name", value.take(80)).put("place", place.text.toString().trim().take(120)).put("kind", kind)) { reply ->
                if (failed(reply)) return@call
                Teacher.setGroup(this, reply.obj?.optString("id").orEmpty())
                startActivity(Intent(this, GroupActivity::class.java))
            }
        })
        page.addView(card)
        gap(16)
        val join = Ui.card(this, radiusDp = 20)
        join.addView(text(tr("Ikkinchi tarbiyachimisiz?"), 17f, weight = 700))
        join.addView(text(tr("Tarbiyachilar kodini birinchi tarbiyachidan oling: 8 ta belgi. Ota-onalar kodi bu yerda ishlamaydi."), 14f, R.color.text_second))
        join.addView(Ui.gap(this, 10))
        val code = field(tr("Tarbiyachilar kodi"), kind = Kind.INVITE)
        join.addView(code)
        join.addView(Ui.gap(this, 10))
        join.addView(Ui.button(this, tr("Qoʻshilish"), primary = false) {
            val typed = code.text.toString().filter { it.isLetterOrDigit() }.uppercase()
            if (typed.length != 8) {
                notice(tr("Tarbiyachilar kodi 8 ta belgidan iborat. Ota-onalar kodi (6 ta belgi) bu yerda ishlamaydi."), error = true)
                return@button
            }
            call("POST", "kinder/groups/join/", JSONObject().put("code", typed)) { reply ->
                if (failed(reply)) return@call
                Teacher.setGroup(this, reply.obj?.optString("id").orEmpty())
                load()
            }
        })
        page.addView(join)
        gap(16)
        page.addView(text(tr("Ota-ona qismi kerakmi? Profil orqali oʻting."), 13f, R.color.text_second).apply { gravity = Gravity.CENTER })
        Teacher.menu(this, page, Teacher.Place.TODAY)
    }
}
