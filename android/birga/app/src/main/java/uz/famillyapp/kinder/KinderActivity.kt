package uz.famillyapp.kinder

import uz.famillyapp.R
import uz.famillyapp.Ui
import uz.famillyapp.parent.Api
import uz.famillyapp.parent.Kind
import uz.famillyapp.parent.Screen
import uz.famillyapp.tr

import android.os.Bundle
import android.text.InputFilter
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import org.json.JSONArray
import org.json.JSONObject

/**
 * The parent's Bogʻcha va maktab for one child (design: Kinder-Parent, Kinder-Join). Each group
 * or teacher by SMS is a card: the teacher, today's attendance, the four quick notes (Ovqat, Dori,
 * Olib ketish, Kelmaydi), «Tarbiyachiga yozish», the standing notes (allergies), today's notes with
 * what became of them and the teacher's answers, the menu and the group's announcements. With
 * none yet: joining with the teacher's code, or a teacher without the app by phone number.
 * A grandparent sees it all and writes nothing (the server refuses it anyway).
 */
class KinderActivity : Screen() {
    private val child by lazy { intent.getStringExtra("child").orEmpty() }
    private val name by lazy { intent.getStringExtra("name").orEmpty() }
    private val canWrite by lazy { intent.getStringExtra("parent") != "0" }
    private var adding = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        loading(tr("Bogʻcha va maktab"))
    }

    override fun onResume() {
        super.onResume()
        load()
    }

    private fun load() {
        work({ Api.call(this, "GET", "children/$child/kinder/") }) { reply ->
            if (!reply.ok) {
                trouble(tr("Bogʻcha va maktab"), reply) { load() }
                return@work
            }
            draw(Kinder.list(reply.arr))
        }
    }

    private fun draw(enrollments: List<JSONObject>) {
        clear()
        title(tr("Bogʻcha va maktab"))
        page.addView(text(tr("{0}: tarbiyachi yoki oʻqituvchi bilan aloqa", name), 15f, R.color.text_second))
        gap(14)
        for (enrollment in enrollments) {
            card(enrollment)
            gap(16)
        }
        if (enrollments.isEmpty() || adding) {
            join()
        } else if (canWrite) {
            page.addView(Ui.button(this, tr("Yana guruh yoki oʻqituvchi qoʻshish"), primary = false) {
                adding = true
                draw(enrollments)
            })
        }
    }

    // --- One group (or teacher by SMS) ------------------------------------------------------------

    private fun card(enrollment: JSONObject) {
        val id = enrollment.optString("id")
        val bySms = enrollment.optBoolean("by_sms")
        val group = enrollment.optJSONObject("group")
        val pending = enrollment.optString("status") == "pending"
        val head = Ui.card(this, R.color.brand_tint, 20)
        head.addView(text(if (group != null) "$name · ${Kinder.groupKind(group.optString("kind"))}" else name, 13f, R.color.brand_text, 700))
        head.addView(Ui.label(this, group?.let { listOf(it.optString("place"), "«${it.optString("name")}»").filter { p -> p.isNotBlank() && p != "«»" }.joinToString(", ") }
            ?: tr("Oʻqituvchi (SMS orqali)"), 18f, heading = true))
        head.addView(Ui.gap(this, 10))
        val teacher = row(avatar(enrollment.optString("teacher").ifBlank { "?" }, R.color.card, 40), View(this).apply {
            layoutParams = LinearLayout.LayoutParams(Ui.dp(this@KinderActivity, 12), 1)
        })
        val who = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        who.addView(text(enrollment.optString("teacher"), 16f, weight = 700))
        who.addView(text(when {
            pending -> tr("Tarbiyachi tasdiqlashi kutilmoqda")
            bySms -> tr("Ilovasi yoʻq: xabarlar SMS boʻlib boradi")
            else -> tr("Tarbiyachi · ilovada, xabarlar darhol boradi")
        }, 13f, R.color.text_second))
        teacher.addView(who, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        head.addView(teacher)
        if (!bySms && !pending) {
            head.addView(Ui.gap(this, 8))
            head.addView(text(tr("Bugun: {0}", Kinder.attendanceLine(enrollment.optJSONObject("attendance"))), 14f, weight = 600))
        }
        page.addView(head)
        if (pending) {
            gap(8)
            page.addView(text(tr("Tarbiyachi tasdiqlagach, xabar yozish ochiladi."), 14f, R.color.text_second))
            if (canWrite) leave(id, tr("Soʻrovni bekor qilish"))
            return
        }

        if (canWrite) {
            gap(12)
            val quick = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            for ((index, kind) in listOf(Kinder.FOOD, Kinder.MEDICINE, Kinder.PICKUP, Kinder.ABSENT).withIndex()) {
                val box = Ui.label(this, Kinder.kindName(kind), 13f, weight = 700).apply {
                    gravity = Gravity.CENTER
                    minHeight = Ui.dp(this@KinderActivity, 52)
                    setPadding(Ui.dp(this@KinderActivity, 4), 0, Ui.dp(this@KinderActivity, 4), 0)
                    background = Ui.rounded(this@KinderActivity, Kinder.kindTint(kind), 16)
                    Ui.tap(this, 16) { write(enrollment, kind) }
                }
                quick.addView(box, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { if (index > 0) leftMargin = Ui.dp(this@KinderActivity, 8) })
            }
            page.addView(quick)
            gap(10)
            page.addView(Ui.button(this, tr("Tarbiyachiga yozish")) { write(enrollment, Kinder.OTHER) })
        }

        // Standing notes: on the teacher's screen every day.
        gap(12)
        val standing = Ui.card(this, R.color.saffron_tint)
        val standingHead = row(text(tr("Doimiy eslatma"), 16f, weight = 700).apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        if (canWrite) standingHead.addView(text(tr("Qoʻshish"), 14f, R.color.saffron_text, 700).apply {
            minHeight = Ui.dp(this@KinderActivity, 40)
            gravity = Gravity.CENTER_VERTICAL
            Ui.tap(this, 10) { addStanding(id) }
        })
        standing.addView(standingHead)
        val notes = Kinder.list(enrollment.optJSONArray("standing"))
        if (notes.isEmpty()) standing.addView(text(tr("Allergiya yoki doim bermaslik kerak boʻlgan ovqat boʻlsa, shu yerga yozing."), 14f, R.color.text_second))
        for (note in notes) {
            standing.addView(text("• " + note.optString("text"), 15f).apply {
                if (canWrite) Ui.tap(this, 8) {
                    confirm(tr("«{0}» oʻchirilsinmi?", note.optString("text")), tr("Oʻchirish")) {
                        call("DELETE", "kinder/enrollments/$id/standing/${note.optString("id")}/") { reply -> if (!failed(reply)) load() }
                    }
                }
            })
        }
        standing.addView(Ui.gap(this, 4))
        standing.addView(text(tr("Tarbiyachining ekranida har kuni turadi, oshpaz roʻyxatiga ham tushadi."), 12f, R.color.text_second))
        page.addView(standing)

        // Today.
        gap(12)
        section(tr("Bugun"))
        val today = Kinder.list(enrollment.optJSONArray("today"))
        val answered = today.mapNotNull { it.optJSONObject("reply") }.filter { it.optBoolean("by_teacher") }.map { it.optString("note") }.toSet()
        if (today.isEmpty()) page.addView(text(tr("Bugun hali xabar yoʻq."), 15f, R.color.text_second))
        for (item in today) {
            val note = item.optJSONObject("note")
            val reply = item.optJSONObject("reply")
            if (note != null) {
                page.addView(Kinder.noteCard(this, note, Kinder.noteStatus(note, bySms, note.optString("id") in answered)))
            } else if (reply != null) {
                page.addView(Kinder.bubble(this, reply, mine = !reply.optBoolean("by_teacher")))
            }
            gap(8)
        }
        val unread = enrollment.optInt("unread")
        page.addView(Ui.button(this, if (unread > 0) tr("Yozishma · {0} ta yangi", unread) else tr("Yozishma va oldingi kunlar"), primary = false) {
            open(ThreadActivity::class.java, "enrollment" to id, "title" to enrollment.optString("teacher"), "role" to "parent",
                "sms" to if (bySms) "1" else "0", "write" to if (canWrite) "1" else "0")
        })

        val menu = Kinder.strings(enrollment.optJSONArray("menu"))
        if (menu.isNotEmpty()) {
            gap(12)
            val box = group()
            box.addView(text(tr("Bugungi menyu"), 15f, weight = 700))
            box.addView(text(menu.joinToString(" · "), 15f))
            page.addView(box)
        }
        val news = Kinder.list(enrollment.optJSONArray("announcements"))
        if (news.isNotEmpty()) {
            gap(12)
            val box = group()
            box.addView(text(tr("Eʼlonlar"), 15f, weight = 700))
            for (item in news) {
                box.addView(Ui.gap(this, 6))
                box.addView(text(item.optString("text"), 15f))
                box.addView(text(uz.famillyapp.parent.Texts.ago(item.optString("created_at")), 12f, R.color.text_second))
                if (item.optBoolean("ask")) box.addView(answer(id, item))
            }
            page.addView(box)
            // The teacher sees who has read it: opening this card is reading it.
            val unseen = news.filter { !it.optBoolean("seen") }.map { it.optString("id") }
            if (unseen.isNotEmpty() && !pending) {
                work({
                    for (item in unseen) Api.call(this, "POST", "kinder/announcements/$item/answer/", JSONObject().put("enrollment", id).put("answer", "seen"))
                }) { }
            }
        }
        if (canWrite) leave(id, if (bySms) tr("Oʻqituvchini olib tashlash") else tr("Guruhdan chiqish"))
    }

    /** The teacher's yes/no question: the answer given (it can be changed), or the two buttons. */
    private fun answer(id: String, item: JSONObject): View {
        val given = item.optString("answer")
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, Ui.dp(this@KinderActivity, 8), 0, 0)
        }
        if (given.isNotEmpty()) {
            box.addView(text(if (given == "yes") tr("Javobingiz: Ha") else tr("Javobingiz: Yoʻq"), 14f, R.color.brand_text, 700))
        }
        if (!canWrite) {
            if (given.isEmpty()) box.addView(text(tr("Tarbiyachi javob kutyapti: buni ota-ona belgilaydi."), 13f, R.color.text_second))
            return box
        }
        val buttons = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        for ((code, label) in listOf("yes" to tr("Ha"), "no" to tr("Yoʻq"))) {
            val chosen = given == code
            buttons.addView(Ui.button(this, label, primary = chosen) {
                if (chosen) return@button
                call("POST", "kinder/announcements/${item.optString("id")}/answer/", JSONObject().put("enrollment", id).put("answer", code)) { reply ->
                    if (failed(reply)) return@call
                    notice(tr("Javobingiz tarbiyachiga bordi"))
                    load()
                }
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                if (code == "no") leftMargin = Ui.dp(this@KinderActivity, 8)
            })
        }
        box.addView(Ui.gap(this, 6))
        box.addView(buttons)
        return box
    }

    private fun leave(id: String, label: String) {
        gap(8)
        page.addView(text(label, 14f, R.color.danger, 600).apply {
            gravity = Gravity.CENTER
            minHeight = Ui.dp(this@KinderActivity, 44)
            Ui.tap(this, 12) {
                confirm(tr("{0}?", label), label) {
                    call("DELETE", "kinder/enrollments/$id/") { reply -> if (!failed(reply)) load() }
                }
            }
        })
    }

    private fun write(enrollment: JSONObject, kind: String) {
        open(WriteActivity::class.java,
            "enrollment" to enrollment.optString("id"), "kind" to kind, "child" to name,
            "teacher" to enrollment.optString("teacher"), "sms" to if (enrollment.optBoolean("by_sms")) "1" else "0",
            "menu" to (enrollment.optJSONArray("menu") ?: JSONArray()).toString())
    }

    private fun addStanding(id: String) {
        ask(tr("Doimiy eslatma"), tr("Masalan: allergiya — yongʻoq, asal"), tr("Saqlash")) { value ->
            val kind = if (value.contains(tr("allergiya"), ignoreCase = true)) "allergy" else "other"
            call("POST", "kinder/enrollments/$id/standing/", JSONObject().put("kind", kind).put("text", value.take(300))) { reply ->
                if (!failed(reply)) load()
            }
        }
    }

    // --- Joining ---------------------------------------------------------------------------------------

    private fun join() {
        section(tr("Ulash"))
        page.addView(text(tr("{0} uchun tarbiyachi yoki oʻqituvchi", name), 14f, R.color.text_second))
        gap(10)
        val byCode = Ui.card(this, radiusDp = 20)
        byCode.addView(text(tr("Guruh kodi bilan"), 17f, weight = 700))
        byCode.addView(text(tr("Tarbiyachi ilovadan beradi: 6 belgi"), 14f, R.color.text_second))
        byCode.addView(Ui.gap(this, 10))
        val code = field(tr("Guruh kodi"), kind = Kind.INVITE).apply { filters = arrayOf(InputFilter.LengthFilter(6), InputFilter.AllCaps()) }
        byCode.addView(code)
        byCode.addView(Ui.gap(this, 10))
        lateinit var go: android.widget.TextView
        go = Ui.button(this, tr("Ulash")) {
            val value = code.text.toString().trim()
            if (value.length != 6) {
                notice(tr("Kod 6 ta belgidan iborat"), error = true)
                return@button
            }
            Ui.busy(go, true, tr("Ulanmoqda…"))
            call("POST", "children/$child/kinder/join/", JSONObject().put("code", value)) { reply ->
                Ui.busy(go, false, tr("Ulash"))
                if (failed(reply)) return@call
                adding = false
                notice(tr("Soʻrov yuborildi: tarbiyachi tasdiqlashi kerak"))
                load()
            }
        }
        byCode.addView(go)
        // Or the teacher's QR code (their «Guruh» screen), read here: the code is filled in and sent.
        byCode.addView(Ui.gap(this, 8))
        byCode.addView(Ui.button(this, tr("QR kodni skanerlash"), primary = false) {
            uz.famillyapp.lib.Scan.qr(this, done = { text ->
                val scanned = LinkActivity.codeOf(text)
                if (scanned == null) {
                    notice(tr("Bu QR kod guruh kodi emas"), error = true)
                } else {
                    code.setText(scanned)
                    go.performClick()
                }
            }, failed = { notice(tr("Skaner ochilmadi. Kodni qoʻlda yozing."), error = true) })
        })
        byCode.addView(Ui.gap(this, 6))
        byCode.addView(text(tr("Tarbiyachi tasdiqlagach, xabar yozish ochiladi."), 13f, R.color.text_second))
        page.addView(byCode)
        gap(10)
        page.addView(text(tr("yoki"), 14f, R.color.text_second).apply { gravity = Gravity.CENTER })
        gap(10)
        val bySms = Ui.card(this, radiusDp = 20)
        bySms.addView(text(tr("Tarbiyachida ilova yoʻq"), 17f, weight = 700))
        bySms.addView(text(tr("Raqamini yozing: xabarlaringiz unga SMS boʻlib boradi"), 14f, R.color.text_second))
        bySms.addView(Ui.gap(this, 10))
        val who = field(tr("Ismi"), kind = Kind.NAME, max = 80)
        bySms.addView(who)
        bySms.addView(Ui.gap(this, 8))
        val phone = field(tr("Telefon raqami"), kind = Kind.PHONE).apply { setText("+998 ") }
        bySms.addView(phone)
        bySms.addView(Ui.gap(this, 10))
        bySms.addView(Ui.button(this, tr("Qoʻshish"), primary = false) {
            val person = who.text.toString().trim()
            val number = phone.text.toString().filter { it.isDigit() }
            if (person.length < 2 || number.length < 9) {
                notice(tr("Ism va telefon raqamini yozing"), error = true)
                return@button
            }
            call("POST", "children/$child/kinder/contact/", JSONObject().put("name", person).put("phone", number)) { reply ->
                if (failed(reply)) return@call
                adding = false
                load()
            }
        })
        page.addView(bySms)
        gap(12)
        page.addView(text(tr("Tarbiyachi faqat siz yozgan xabarlar va doimiy eslatmalarni koʻradi. Joylashuv, ekran vaqti va boshqa maʼlumotlar unga koʻrinmaydi."), 13f, R.color.text_second))
    }
}
