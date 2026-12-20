package uz.famillyapp.kinder

import uz.famillyapp.R
import uz.famillyapp.Ui
import uz.famillyapp.parent.Api
import uz.famillyapp.parent.Config
import uz.famillyapp.parent.QrPicture
import uz.famillyapp.parent.Screen
import uz.famillyapp.tr

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.widget.ImageView
import android.widget.LinearLayout
import org.json.JSONObject

/**
 * The teacher's «Guruh»: the code for the parents (to share, or to change if it got to someone it
 * should not), the requests to join (approve or decline), the children with their parents' names
 * and numbers (a tap calls) and standing notes, announcements (with yes/no answers) and homework
 * for the whole class, and the group
 * itself: its name, a new group, closing it.
 */
class GroupActivity : Screen() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        loading(tr("Guruh"), back = false)
    }

    override fun onResume() {
        super.onResume()
        load()
    }

    private fun load() {
        work({
            val groups = Api.call(this, "GET", "kinder/groups/")
            val all = if (groups.ok) Kinder.list(groups.arr) else emptyList()
            val group = all.firstOrNull { it.optString("id") == Teacher.group(this) } ?: all.firstOrNull()
            Triple(groups, group, group?.let { Api.call(this, "GET", "kinder/groups/${it.optString("id")}/children/") })
        }) { (groups, group, children) ->
            if (!groups.ok) {
                trouble(tr("Guruh"), groups, back = false) { load() }
                return@work
            }
            if (group == null) {
                finish() // no group yet: «Bugun» makes one
                return@work
            }
            if (children == null || !children.ok) {
                trouble(tr("Guruh"), children ?: groups, back = false) { load() }
                return@work
            }
            draw(group, Kinder.list(children.arr))
        }
    }

    private fun draw(group: JSONObject, children: List<JSONObject>) {
        val id = group.optString("id")
        clear()
        title("«${group.optString("name")}»", back = false)
        page.addView(text(listOf(group.optString("place"), tr("{0} ta bola", children.count { it.optString("status") == "active" })).filter { it.isNotBlank() }.joinToString(" · "), 15f, R.color.text_second))
        gap(14)

        // The code.
        val code = group.optString("code")
        val card = Ui.card(this, R.color.brand, 20)
        card.addView(Ui.label(this, tr("Ota-onalar uchun guruh kodi"), 14f, R.color.on_brand_soft, weight = 600))
        card.addView(Ui.label(this, code.chunked(3).joinToString(" "), 36f, R.color.on_brand, heading = true).apply { letterSpacing = 0.1f })
        card.addView(Ui.label(this, tr("Ota-ona: Birga → bola → «Bogʻcha va maktab» → «Guruh kodi bilan». Soʻrovni siz tasdiqlaysiz."), 13f, R.color.on_brand_soft))
        // The same code as a link in a QR code: the parent's phone camera reads it and the app opens
        // with the code already in it (LinkActivity). The parent still picks the child, and you approve.
        QrPicture.make(this, Config.GROUP_LINK + code)?.let { picture ->
            card.addView(Ui.gap(this, 14))
            card.addView(ImageView(this).apply {
                setImageBitmap(picture)
                scaleType = ImageView.ScaleType.CENTER
                background = Ui.rounded(this@GroupActivity, R.color.on_brand, 16)
                clipToOutline = true
                contentDescription = tr("Guruh kodining QR kodi")
            }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { gravity = Gravity.CENTER_HORIZONTAL })
            card.addView(Ui.label(this, tr("Yoki ota-ona telefon kamerasi bilan shu QR kodni oʻqisin"), 14f, R.color.on_brand_soft, weight = 600).apply {
                gravity = Gravity.CENTER
                setPadding(0, Ui.dp(this@GroupActivity, 10), 0, 0)
            })
        }
        card.addView(Ui.gap(this, 12))
        val buttons = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        buttons.addView(Ui.label(this, tr("Ulashish"), 15f, R.color.brand_text, weight = 700).apply {
            gravity = Gravity.CENTER
            minHeight = Ui.dp(this@GroupActivity, 48)
            background = Ui.rounded(this@GroupActivity, R.color.card, 14)
            Ui.tap(this, 14) { share(group) }
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        buttons.addView(Ui.label(this, tr("Yangi kod"), 15f, R.color.on_teal, weight = 700).apply {
            gravity = Gravity.CENTER
            minHeight = Ui.dp(this@GroupActivity, 48)
            background = Ui.rounded(this@GroupActivity, R.color.teal, 14)
            Ui.tap(this, 14, onDark = true) {
                confirm(tr("Yangi kod olinsinmi? Eski kod ishlamay qoladi; qoʻshilganlar guruhda qoladi."), tr("Yangi kod")) {
                    call("POST", "kinder/groups/$id/code/") { reply -> if (!failed(reply)) load() }
                }
            }
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { leftMargin = Ui.dp(this@GroupActivity, 8) })
        card.addView(buttons)
        page.addView(card)

        // Requests.
        val waiting = children.filter { it.optString("status") == "pending" }
        if (waiting.isNotEmpty()) {
            section(tr("Qoʻshilish soʻrovlari"))
            for (child in waiting) {
                val box = Ui.card(this, R.color.saffron_tint)
                box.addView(text(child.optString("name"), 17f, weight = 700))
                box.addView(text(parents(child), 14f, R.color.text_second))
                box.addView(Ui.gap(this, 10))
                val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                row.addView(Ui.button(this, tr("Tasdiqlash")) {
                    call("POST", "kinder/enrollments/${child.optString("enrollment")}/approve/") { reply -> if (!failed(reply)) load() }
                }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                row.addView(Ui.button(this, tr("Rad etish"), primary = false) {
                    call("POST", "kinder/enrollments/${child.optString("enrollment")}/decline/") { reply -> if (!failed(reply)) load() }
                }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { leftMargin = Ui.dp(this@GroupActivity, 8) })
                box.addView(row)
                page.addView(box)
                gap(8)
            }
        }

        // Announcements (with yes/no answers) and homework for the whole class.
        section(tr("Ota-onalar bilan"))
        val reach = group()
        reach.addView(line(R.drawable.ic_bell, R.color.saffron_tint, tr("Eʼlonlar"), tr("Hamma ota-onaga, «Ha / Yoʻq» javobi bilan")) {
            open(NewsActivity::class.java, "group" to id)
        })
        reach.addView(line(R.drawable.ic_book, R.color.teal_tint, tr("Sinf vazifasi"), tr("Har bir bolaning Kundaligiga tushadi"), last = true) {
            open(ClassHomeworkActivity::class.java, "group" to id)
        })
        page.addView(reach)

        // The children.
        section(tr("Bolalar"))
        val active = children.filter { it.optString("status") == "active" }
        if (active.isEmpty()) page.addView(text(tr("Hali hech kim qoʻshilmagan. Kodni ota-onalarga yuboring."), 15f, R.color.text_second))
        for (child in active) {
            val box = Ui.card(this)
            box.addView(text(child.optString("name"), 16f, weight = 700))
            box.addView(text(Kinder.attendanceLine(child.optJSONObject("attendance")), 13f, R.color.text_second))
            for (note in Kinder.list(child.optJSONArray("standing"))) box.addView(text("• " + note.optString("text"), 14f, R.color.saffron_text))
            for (parent in Kinder.list(child.optJSONArray("parents"))) {
                val phone = parent.optString("phone")
                box.addView(text(listOf(parent.optString("name"), phone).filter { it.isNotBlank() }.joinToString(" · "), 14f, R.color.brand_text, 600).apply {
                    minHeight = Ui.dp(this@GroupActivity, 40)
                    gravity = Gravity.CENTER_VERTICAL
                    contentDescription = tr("Qoʻngʻiroq qilish: {0}", phone)
                    Ui.tap(this, 10) { dial(phone) }
                })
            }
            val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            actions.addView(Ui.button(this, tr("Yozishma"), primary = false) {
                open(ThreadActivity::class.java, "enrollment" to child.optString("enrollment"), "title" to child.optString("name"), "role" to "teacher")
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            actions.addView(text(tr("Chiqarish"), 14f, R.color.danger, 600).apply {
                gravity = Gravity.CENTER
                minHeight = Ui.dp(this@GroupActivity, 48)
                setPadding(Ui.dp(this@GroupActivity, 16), 0, Ui.dp(this@GroupActivity, 8), 0)
                Ui.tap(this, 12) {
                    confirm(tr("{0} guruhdan chiqarilsinmi?", child.optString("name")), tr("Chiqarish")) {
                        call("DELETE", "kinder/enrollments/${child.optString("enrollment")}/") { reply -> if (!failed(reply)) load() }
                    }
                }
            })
            box.addView(Ui.gap(this, 8))
            box.addView(actions)
            page.addView(box)
            gap(8)
        }

        // The group itself.
        section(tr("Guruh"))
        val settings = group()
        settings.addView(line(R.drawable.ic_edit, R.color.brand_tint, tr("Nomini oʻzgartirish"), group.optString("name")) {
            ask(tr("Guruh nomi"), tr("Masalan: Quyoshcha"), tr("Saqlash"), value = group.optString("name"), max = 80) { value ->
                call("PATCH", "kinder/groups/$id/", JSONObject().put("name", value.take(80))) { reply -> if (!failed(reply)) load() }
            }
        })
        settings.addView(line(R.drawable.ic_school, R.color.brand_tint, tr("Yana bir guruh ochish"), tr("Bir nechta guruhingiz boʻlsa")) {
            ask(tr("Yangi guruh nomi"), tr("Masalan: Quyoshcha"), tr("Yaratish"), max = 80) { value ->
                call("POST", "kinder/groups/", JSONObject().put("name", value.take(80)).put("place", group.optString("place")).put("kind", group.optString("kind"))) { reply ->
                    if (failed(reply)) return@call
                    Teacher.setGroup(this, reply.obj?.optString("id").orEmpty())
                    load()
                }
            }
        })
        // A second teacher joins with the teachers' own code, never with the parents' one: whoever
        // is a teacher here sees every child, the parents' phone numbers and who takes a child home.
        val staff = group.optString("staff_code")
        if (staff.isNotEmpty()) {
            val shown = staff.chunked(4).joinToString(" ")
            settings.addView(line(R.drawable.ic_family, R.color.bg, tr("Ikkinchi tarbiyachi"),
                tr("Tarbiyachilar kodi: {0}. Faqat hamkasbingizga bering, ota-onalarga emas: bu kod bilan kirgan odam hamma bolani koʻradi.", shown)) {
                val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT,
                    tr("«{0}» guruhining tarbiyachilar kodi: {1}. Birga ilovasida «Tarbiyachi yoki oʻqituvchiniki» → «Ikkinchi tarbiyachimisiz?» ga yozing. Kodni ota-onalarga bermang.", group.optString("name"), shown))
                startActivity(Intent.createChooser(send, tr("Tarbiyachilar kodi")))
            })
            settings.addView(line(R.drawable.ic_lock, R.color.bg, tr("Tarbiyachilar kodini almashtirish"), tr("Kod begona odamga oʻtib qolgan boʻlsa")) {
                confirm(tr("Tarbiyachilar kodi almashtirilsinmi? Eski kod ishlamay qoladi; qoʻshilgan tarbiyachilar guruhda qoladi."), tr("Yangi kod")) {
                    call("POST", "kinder/groups/$id/code/", JSONObject().put("staff", true)) { reply -> if (!failed(reply)) load() }
                }
            })
        }
        settings.addView(line(R.drawable.ic_lock, R.color.bg, tr("Guruhni yopish"), tr("Ota-onalar endi yoza olmaydi"), last = true) {
            confirm(tr("«{0}» yopilsinmi? Bu qaytarilmaydi.", group.optString("name")), tr("Yopish")) {
                call("DELETE", "kinder/groups/$id/") { reply ->
                    if (failed(reply)) return@call
                    Teacher.setGroup(this, "")
                    finish()
                }
            }
        })
        page.addView(settings)
        Teacher.menu(this, page, Teacher.Place.GROUP)
    }

    private fun parents(child: JSONObject): String =
        Kinder.list(child.optJSONArray("parents")).joinToString(", ") { listOf(it.optString("name"), it.optString("phone")).filter { p -> p.isNotBlank() }.joinToString(" · ") }

    private fun share(group: JSONObject) {
        val text = tr("Assalomu alaykum! «{0}» guruhi Birga ilovasida. Bolangiz haqida (ovqat, dori, kim olib ketadi) shu yerga yozing: ilovada bolani tanlab «Bogʻcha va maktab» → «Guruh kodi bilan» ga {1} kodini kiriting.", group.optString("name"), group.optString("code")) +
            "\n" + tr("Yoki shu havolani oching: {0}", Config.GROUP_LINK + group.optString("code"))
        startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), tr("Ulashish")))
    }

    private fun dial(phone: String) {
        try {
            startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$phone")))
        } catch (e: Exception) {
            notice(tr("Qoʻngʻiroq ilovasi topilmadi"), error = true)
        }
    }
}
