package uz.famillyapp.kinder

import uz.famillyapp.Lang
import uz.famillyapp.R
import uz.famillyapp.Role
import uz.famillyapp.parent.Api
import uz.famillyapp.parent.Config
import uz.famillyapp.parent.LookActivity
import uz.famillyapp.parent.Screen
import uz.famillyapp.parent.Session
import uz.famillyapp.parent.SupportActivity
import uz.famillyapp.L
import uz.famillyapp.tr

import android.os.Bundle
import org.json.JSONObject

/** The teacher's «Profil»: the name parents see, language and look, help, the parent part, leaving. */
class TeacherProfileActivity : Screen() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        loading(tr("Profil"), back = false)
    }

    override fun onResume() {
        super.onResume()
        work({ Api.call(this, "GET", "me/") }) { reply -> draw(reply.obj ?: JSONObject()) }
    }

    private fun draw(me: JSONObject) {
        clear()
        title(tr("Profil"), back = false)
        val name = me.optString("full_name")
        val you = group()
        you.addView(line(R.drawable.ic_person, R.color.brand_tint, name.ifBlank { tr("Ismingizni yozing") }, tr("Ota-onalar shu ismni koʻradi"), last = true) {
            ask(tr("Ismingiz"), tr("Masalan: Dilnoza Karimova"), tr("Saqlash"), value = name) { value ->
                call("PATCH", "me/", JSONObject().put("full_name", value.take(120))) { reply ->
                    if (!failed(reply)) recreate()
                }
            }
        })
        page.addView(you)
        gap(12)
        val app = group()
        app.addView(line(R.drawable.ic_language, R.color.brand_tint, tr("Til va koʻrinish"), Lang.name(Lang.chosen(this))) { open(LookActivity::class.java) })
        app.addView(line(R.drawable.ic_help, R.color.teal_tint, tr("Yordam va fikr")) { open(SupportActivity::class.java) })
        app.addView(line(R.drawable.ic_shield, R.color.teal_tint, tr("Maxfiylik siyosati")) { browse(Config.HOST + "/privacy/?lang=" + L.lang) })
        app.addView(line(R.drawable.ic_family, R.color.bg, tr("Ota-ona qismiga oʻtish"), tr("Oʻz farzandlaringiz uchun"), last = true) {
            Role.switchTo(this, Role.PARENT)
        })
        page.addView(app)
        gap(12)
        val leave = group()
        leave.addView(line(R.drawable.ic_logout, R.color.bg, tr("Chiqish"), tr("Faqat shu telefondan"), last = true, chevron = false) {
            confirm(tr("Bu telefondan chiqilsinmi?"), tr("Chiqish")) {
                work({ Api.call(this, "POST", "auth/logout/") }) { _ ->
                    uz.famillyapp.parent.AppLock.clear(this)
                    Session.signOut(this)
                    toSignIn()
                }
            }
        })
        page.addView(leave)
        Teacher.menu(this, page, Teacher.Place.PROFILE)
    }
}
