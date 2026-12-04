package uz.famillyapp.parent

import uz.famillyapp.R
import uz.famillyapp.Ui

import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.widget.ImageView
import android.widget.LinearLayout

/** Ilova haqida: what the app is, its version, the two legal pages and the fonts' licence. */
class AppInfoActivity : Screen() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        title("Ilova haqida")

        val top = Ui.card(this, radiusDp = 28)
        top.gravity = Gravity.CENTER_HORIZONTAL
        top.addView(ImageView(this).apply { setImageResource(R.drawable.ic_logo) }, LinearLayout.LayoutParams(Ui.dp(this, 72), Ui.dp(this, 72)))
        top.addView(Ui.gap(this, 10))
        top.addView(Ui.label(this, "Birga", 22f, heading = true).apply { gravity = Gravity.CENTER })
        top.addView(text("Versiya ${Config.APP_VERSION}", 14f, R.color.text_second).apply { gravity = Gravity.CENTER })
        top.addView(Ui.gap(this, 10))
        top.addView(text("Oila uchun ilova: vazifa, ragʻbat va ishonch orqali bolaning telefondagi vaqtini tartibga soladi. Yashirin ishlamaydi.", 14f, R.color.text_second).apply {
            gravity = Gravity.CENTER
        })
        page.addView(top)
        gap(12)

        val pages = group()
        pages.addView(line(R.drawable.ic_shield, R.color.teal_tint, "Maxfiylik siyosati", "Qanday maʼlumot yigʻiladi va saqlanadi") { browse(Config.HOST + "/privacy/") })
        pages.addView(line(R.drawable.ic_doc, R.color.teal_tint, "Foydalanish shartlari", last = true) { browse(Config.HOST + "/terms/") })
        page.addView(pages)
        gap(12)

        val details = group()
        details.addView(line(R.drawable.ic_info, R.color.bg, "Telefon", "${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE}"))
        details.addView(line(R.drawable.ic_doc, R.color.bg, "Shriftlar", "Unbounded va Onest: SIL Open Font License 1.1", last = true))
        page.addView(details)
        gap(8)
        page.addView(text("Muammo haqida yozganingizda versiya va telefon nomini aytsangiz, tezroq yordam beramiz.", 13f, R.color.text_second))
    }
}
