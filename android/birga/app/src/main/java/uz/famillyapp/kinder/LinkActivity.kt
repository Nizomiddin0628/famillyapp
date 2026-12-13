package uz.famillyapp.kinder

import uz.famillyapp.R
import uz.famillyapp.Role
import uz.famillyapp.Ui
import uz.famillyapp.parent.Api
import uz.famillyapp.parent.Screen
import uz.famillyapp.tr

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import org.json.JSONObject

/**
 * The door for a teacher's group QR code (GroupActivity). The phone's camera reads it and opens
 * https://<server>/k/ABC234: either Android brings that address straight here, or the browser shows
 * the server's page, whose button opens famillyapp://kinder/ABC234.
 *
 * A link alone joins nothing: any web page or app can send one. A parent picks the child and taps
 * «Ulash», and the teacher approves the request as with a typed code. On a teacher's phone the same
 * code makes them a second teacher of the group, again only after a tap.
 */
class LinkActivity : Screen() {
    private val code by lazy { codeOf(intent?.data?.lastPathSegment.orEmpty()).orEmpty() }

    companion object {
        /** The letters of a group code (backend kinder.services.CODE_LETTERS). */
        private const val LETTERS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"

        /** The group code in a QR code's text: the link https://<host>/k/ABC234, or the six letters alone. */
        fun codeOf(text: String): String? {
            val value = text.trim().trimEnd('/').substringAfterLast('/').uppercase()
            return value.takeIf { it.length == 6 && it.all { letter -> letter in LETTERS } }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val connectedChild = uz.famillyapp.child.Store.status(this) != uz.famillyapp.child.Store.NONE &&
            Role.screen(this) == uz.famillyapp.child.MainActivity::class.java
        when {
            code.isEmpty() -> leave(tr("Bu QR kod guruh kodi emas"))
            connectedChild -> leave(tr("Bu bola telefoni. Guruhga ota-onaning telefonidan ulang."))
            !uz.famillyapp.parent.Session.signedIn(this) -> leave(tr("Avval Birga ilovasiga kiring, keyin QR kodni qayta oʻqing"))
            else -> {
                loading(tr("Guruhga ulash"))
                load()
            }
        }
    }

    private fun leave(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
        startActivity(Intent(this, uz.famillyapp.StartActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))
        finish()
    }

    private fun load() {
        if (Role.get(this) == Role.TEACHER) {
            drawTeacher()
            return
        }
        // The children of every family where this adult is a parent: only a parent adds a child to a group.
        work({
            val families = Api.call(this, "GET", "families/")
            if (!families.ok) return@work Pair(families, emptyList<JSONObject>())
            val children = ArrayList<JSONObject>()
            for (family in Kinder.list(families.arr)) {
                if (family.optString("role") != "parent") continue
                val reply = Api.call(this, "GET", "families/${family.optString("id")}/children/")
                if (!reply.ok) return@work Pair(reply, emptyList<JSONObject>())
                children.addAll(Kinder.list(reply.arr))
            }
            Pair(families, children.toList())
        }) { (reply, children) ->
            if (!reply.ok) {
                trouble(tr("Guruhga ulash"), reply) { load() }
                return@work
            }
            drawParent(children)
        }
    }

    private fun head() {
        clear()
        title(tr("Guruhga ulash"))
        val card = Ui.card(this, R.color.brand, 20)
        card.addView(Ui.label(this, tr("Guruh kodi"), 14f, R.color.on_brand_soft, weight = 600))
        card.addView(Ui.label(this, code.chunked(3).joinToString(" "), 36f, R.color.on_brand, heading = true).apply { letterSpacing = 0.1f })
        page.addView(card)
        gap(14)
    }

    private fun drawParent(children: List<JSONObject>) {
        head()
        if (children.isEmpty()) {
            page.addView(text(tr("Bolani guruhga faqat ota-ona ulaydi. Avval oilangizga bola qoʻshing."), 15f, R.color.text_second))
            return
        }
        page.addView(text(tr("Qaysi bolani shu guruhga ulaysiz?"), 17f, weight = 700))
        gap(10)
        for (child in children) {
            val id = child.optString("id")
            val name = child.optString("name")
            lateinit var go: android.widget.TextView
            go = Ui.button(this, name) {
                Ui.busy(go, true, tr("Ulanmoqda…"))
                call("POST", "children/$id/kinder/join/", JSONObject().put("code", code)) { reply ->
                    Ui.busy(go, false, name)
                    if (failed(reply)) return@call
                    openWith(tr("Soʻrov yuborildi: tarbiyachi tasdiqlashi kerak"), KinderActivity::class.java, "child" to id, "name" to name)
                    finish()
                }
            }
            page.addView(go)
            gap(8)
        }
        gap(4)
        page.addView(text(tr("Tarbiyachi tasdiqlagach, xabar yozish ochiladi."), 13f, R.color.text_second))
    }

    private fun drawTeacher() {
        head()
        page.addView(text(tr("Shu guruhga ikkinchi tarbiyachi boʻlib qoʻshilasizmi?"), 17f, weight = 700))
        gap(10)
        page.addView(Ui.button(this, tr("Qoʻshilish")) {
            call("POST", "kinder/groups/join/", JSONObject().put("code", code)) { reply ->
                if (failed(reply)) return@call
                Teacher.setGroup(this, reply.obj?.optString("id").orEmpty())
                startActivity(Intent(this, TeacherActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
                finish()
            }
        })
    }
}
