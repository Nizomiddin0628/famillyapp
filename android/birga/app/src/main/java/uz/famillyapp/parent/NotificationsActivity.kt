package uz.famillyapp.parent

import uz.famillyapp.tr

import uz.famillyapp.R
import uz.famillyapp.Ui

import android.os.Bundle
import android.widget.LinearLayout
import android.widget.Switch
import org.json.JSONObject

/**
 * Bildirishnomalar: which notifications reach this adult. Each switch is saved the moment it is
 * turned. SOS has no switch: it always comes. The switches stop the notification only; the event
 * itself stays in the family's "Ogohlantirishlar" list and on the home screen.
 */
class NotificationsActivity : Screen() {
    private val switches = HashMap<String, Switch>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        loading(tr("Bildirishnomalar"))
    }

    override fun onResume() {
        super.onResume()
        // Also after the phone's notification settings: the notice above the switches may change.
        load()
    }

    private fun load() {
        call("GET", "me/") { reply ->
            val settings = reply.obj?.optJSONObject("notifications")
            if (!reply.ok || settings == null) return@call trouble(tr("Bildirishnomalar"), reply) { load() }
            draw(settings)
        }
    }

    private fun draw(settings: JSONObject) {
        clear()
        switches.clear()
        title(tr("Bildirishnomalar"))
        page.addView(text(tr("Qaysi xabarlar telefoningizga kelishini tanlang. Har bir katta oʻzi uchun sozlaydi."), 15f, R.color.text_second))
        gap(10)
        // What stands between a notification and this phone, if anything.
        when {
            !uz.famillyapp.lib.Push.ready(this) -> {
                val soon = Ui.card(this, R.color.saffron_tint)
                soon.addView(text(tr("Telefonga xabar yuborish xizmati ulanmoqda"), 15f, weight = 700))
                soon.addView(text(tr("Tanlovingiz saqlanadi va xizmat ulangach ishlaydi. Hozircha hamma ogohlantirish bosh ekranda va «Ogohlantirishlar» roʻyxatida koʻrinadi."), 13f, R.color.text_second))
                page.addView(soon)
            }
            !uz.famillyapp.PushInbox.allowed(this) -> {
                val off = Ui.card(this, R.color.saffron_tint)
                off.addView(text(tr("Telefonda Birga bildirishnomalari oʻchirilgan"), 15f, weight = 700))
                off.addView(text(tr("Shuning uchun SOS ham telefonga kelmaydi. Yoqish uchun pastdagi tugmani bosing."), 13f, R.color.text_second))
                off.addView(Ui.gap(this, 10))
                off.addView(Ui.button(this, tr("Telefon sozlamalarini ochish")) {
                    try {
                        startActivity(android.content.Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, packageName))
                    } catch (e: Exception) {
                        notice(tr("Sozlamalar ochilmadi: Telefon sozlamalari, Ilovalar, Birga, Bildirishnomalar."), error = true)
                    }
                })
                page.addView(off)
            }
        }

        groupTitle(tr("Shoshilinch"))
        val urgent = group()
        urgent.addView(line(R.drawable.ic_bell, R.color.rose_tint, "SOS", tr("Har doim keladi, oʻchirib boʻlmaydi"), end = switch(true, locked = true)))
        urgent.addView(toggle(settings, "protection", R.drawable.ic_shield, R.color.saffron_tint, tr("Himoya oʻchirildi"), tr("Ruxsat yoki joylashuv oʻchirildi, ilovani oʻchirishga urinish")))
        urgent.addView(toggle(settings, "silent", R.drawable.ic_time, R.color.saffron_tint, tr("Telefon jim qoldi"), tr("30 daqiqa aloqa boʻlmasa va qaytganda")))
        urgent.addView(toggle(settings, "health", R.drawable.ic_pill, R.color.rose_tint, tr("Dori va shifokor"), tr("Dori vaqtida ichilmadi, qabul yoki emlash yaqinlashdi"), last = true))
        page.addView(urgent)

        groupTitle(tr("Kundalik"))
        val daily = group()
        daily.addView(toggle(settings, "tasks", R.drawable.ic_tasks, R.color.brand_tint, tr("Vazifa topshirildi"), tr("Tekshirish kutmoqda")))
        daily.addView(toggle(settings, "rewards", R.drawable.ic_star, R.color.brand_tint, tr("Sovgʻaga yetildi"), tr("Bolaning bali sovgʻaga yetganda")))
        daily.addView(toggle(settings, "pairing", R.drawable.ic_family, R.color.brand_tint, tr("Yangi telefon ulanmoqchi"), tr("Tasdiqlashingiz kerak boʻlganda")))
        daily.addView(toggle(settings, "members", R.drawable.ic_person, R.color.brand_tint, tr("Oilaga katta qoʻshildi"), tr("Taklif kodi ishlatilganda")))
        daily.addView(toggle(settings, "kinder", R.drawable.ic_school, R.color.violet_tint, tr("Bogʻcha va maktab"), tr("Tarbiyachi javobi, dori berildi, keldi va olib ketildi, eʼlonlar"), last = true))
        page.addView(daily)

        groupTitle(tr("Vaqt"))
        val time = group()
        time.addView(toggle(settings, "quiet_hours", R.drawable.ic_dark, R.color.teal_tint, tr("Tinch vaqt"), tr("22:00 dan 07:00 gacha faqat SOS keladi"), last = true))
        page.addView(time)
        gap(8)
        page.addView(text(tr("Haftalik hisobot Telegram orqali keladi: Profil, «Telegram hisobot»."), 13f, R.color.text_second))
    }

    private fun toggle(settings: JSONObject, key: String, icon: Int, tint: Int, name: String, hint: String, last: Boolean = false): LinearLayout {
        val view = switch(settings.optBoolean(key))
        switches[key] = view
        return line(icon, tint, name, hint, last = last, end = view) { turn(key) }
    }

    /** Turns one switch and saves it. Refused: the switch goes back and the reason is shown. */
    private fun turn(key: String) {
        val view = switches[key] ?: return
        val wanted = !view.isChecked
        view.isChecked = wanted
        val body = JSONObject().put("notifications", JSONObject().put(key, wanted))
        // Not call(): that drops a second change while one is on its way, and two switches may be
        // turned one after another. The requests go one by one, in the order of the taps.
        work({ Api.call(this, "PATCH", "me/", body) }) { reply ->
            val saved = reply.obj?.optJSONObject("notifications")
            if (!reply.ok || saved == null) {
                view.isChecked = !wanted
                failed(reply)
                return@work
            }
            view.isChecked = saved.optBoolean(key)
        }
    }
}
