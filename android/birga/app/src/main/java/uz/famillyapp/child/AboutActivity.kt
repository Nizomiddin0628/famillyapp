package uz.famillyapp.child

import uz.famillyapp.tr

import uz.famillyapp.BaseActivity
import uz.famillyapp.R
import uz.famillyapp.Ui

import android.os.Bundle

/**
 * "What my parents see": the app is open about what it does. This page lists exactly what this
 * version sends to the parents, what they control, and what they never see. Keep it true: when a
 * version starts sending something new, it is added here in the same release. It is also the
 * "prominent disclosure" Google Play asks for before background location.
 */
class AboutActivity : BaseActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val page = Ui.page(this)
        page.addView(Ui.label(this, tr("Ota-onam nimani koʻradi"), 24f, heading = true))
        page.addView(Ui.gap(this, 10))
        page.addView(Ui.label(this, tr("Bu ilova yashirin ishlamaydi. Ota-onang nimani koʻrishi va nimani koʻrmasligi shu yerda yozilgan."), 16f, R.color.text_second))
        page.addView(Ui.gap(this, 16))

        section(
            page, tr("Koʻradi"), R.color.brand_tint,
            tr("Telefoning yoqiq va aloqada ekanini, batareya foizini"), tr("Telefoningga oʻrnatilgan ilovalar roʻyxatini"), tr("Har bir ilovada bugun qancha vaqt oʻtkazganingni"),
            tr("Qayerdaligingni, agar joylashuvga ruxsat bergan boʻlsang: har 10 daqiqada va SOS bosganingda"), tr("Vazifa uchun olgan rasmingni. U 7 kundan keyin oʻchiriladi"), tr("Himoya ruxsatlari oʻchirilsa, shu haqdagi xabarni"),
        )
        section(
            page, tr("Boshqaradi"), R.color.saffron_tint,
            tr("Kunlik ekran vaqtini"), tr("Qaysi ilovalar yopiq boʻlishini"), tr("Telefonni vaqtincha qulflashni"), tr("Vazifalarni, ular uchun ball va sovgʻalarni"),
        )
        section(
            page, tr("Koʻrmaydi"), R.color.teal_tint,
            tr("Xabarlaring va yozishmalaringni"), tr("Vazifa rasmidan boshqa rasm va videolaringni"), tr("Parollaringni"), tr("Brauzerda nimalarni ochganingni"), tr("Ekraningda nima boʻlayotganini"),
        )
        page.addView(Ui.label(this, tr("Ilovaga yangi imkoniyat qoʻshilsa, bu sahifa ham yangilanadi."), 13f, R.color.text_second))
    }

    private fun section(page: android.widget.LinearLayout, title: String, color: Int, vararg items: String) {
        val card = Ui.card(this, color)
        card.addView(Ui.label(this, title, 18f, heading = true))
        for (item in items) {
            card.addView(Ui.gap(this, 8))
            card.addView(Ui.label(this, "•  " + item, 15f))
        }
        page.addView(card)
        page.addView(Ui.gap(this, 12))
    }
}
