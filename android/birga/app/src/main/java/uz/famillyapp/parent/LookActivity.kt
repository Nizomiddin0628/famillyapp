package uz.famillyapp.parent

import uz.famillyapp.tr

import uz.famillyapp.L
import uz.famillyapp.Lang
import uz.famillyapp.Look
import uz.famillyapp.R
import uz.famillyapp.Ui

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout

/**
 * Koʻrinish va til: light or dark (or as the phone is set), kept on this phone, and the app's
 * language (0.12: Oʻzbekcha, Русский, English). A new language opens the app again from its first
 * screen, every screen in it; the account gets it too (pushes, Telegram, SMS).
 */
class LookActivity : Screen() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        title(tr("Koʻrinish va til"))

        groupTitle(tr("Koʻrinish"))
        val mode = Look.mode(this)
        val modes = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            isBaselineAligned = false
        }
        val choices = listOf(Look.SYSTEM to tr("Tizim"), Look.LIGHT to tr("Yorugʻ"), Look.DARK to tr("Qorongʻi"))
        for ((index, choice) in choices.withIndex()) {
            val params = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            if (index > 0) params.leftMargin = Ui.dp(this, 10)
            modes.addView(modeCard(choice.first, choice.second, choice.first == mode), params)
        }
        page.addView(modes)
        gap(8)
        page.addView(text(tr("«Tizim» tanlansa, ilova telefon sozlamasiga qarab oʻzi almashadi. Tanlov shu telefonda saqlanadi."), 13f, R.color.text_second))

        groupTitle(tr("Matn oʻlchami"))
        val sizes = group()
        val bigNow = Look.big(this)
        val sizeLines = listOf(false to tr("Oddiy"), true to tr("Katta"))
        for ((index, item) in sizeLines.withIndex()) {
            val (bigOne, name) = item
            val picked = bigOne == bigNow
            sizes.addView(line(
                R.drawable.ic_edit, if (picked) R.color.brand_tint else R.color.bg, name,
                if (bigOne) tr("Hamma yozuv va tugma kattaroq: koʻzga qulay") else tr("Telefon sozlamasidagi oʻlcham"),
                last = index == sizeLines.size - 1, end = if (picked) mark() else null, chevron = !picked,
                onTap = if (picked) null else ({
                    Look.setBig(this, bigOne)
                    recreate()
                }),
            ))
        }
        page.addView(sizes)
        gap(8)
        page.addView(text(tr("Matn oʻlchami shu telefonda saqlanadi."), 13f, R.color.text_second))

        groupTitle(tr("Til"))
        val languages = group()
        val now = Lang.chosen(this)
        val lines = listOf(L.UZ to tr("Lotin yozuvi"), L.RU to tr("Rus tili"), L.EN to tr("Ingliz tili"))
        for ((index, item) in lines.withIndex()) {
            val (code, note) = item
            val picked = code == now
            languages.addView(line(
                R.drawable.ic_language, if (picked) R.color.brand_tint else R.color.bg, Lang.name(code), note,
                last = index == lines.size - 1, end = if (picked) mark() else null, chevron = !picked,
                onTap = if (picked) null else ({ Lang.change(this, code) }),
            ))
        }
        page.addView(languages)
        gap(8)
        page.addView(text(tr("Til shu telefonda saqlanadi; bildirishnomalar va Telegram xabarlari ham shu tilda keladi."), 13f, R.color.text_second))
    }

    /** One of the three looks: a small picture of a screen in that look, its name and a radio mark. */
    private fun modeCard(code: String, name: String, picked: Boolean): LinearLayout {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            background = GradientDrawable().apply {
                cornerRadius = Ui.dp(this@LookActivity, 18).toFloat()
                setColor(getColor(R.color.card))
                setStroke(Ui.dp(this@LookActivity, if (picked) 2 else 1), getColor(if (picked) R.color.brand else R.color.line))
            }
            setPadding(Ui.dp(this@LookActivity, 10), Ui.dp(this@LookActivity, 10), Ui.dp(this@LookActivity, 10), Ui.dp(this@LookActivity, 12))
            contentDescription = name + if (picked) tr(", tanlangan") else ""
        }
        card.addView(preview(code), LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 84)))
        card.addView(text(name, 14f, weight = 600).apply {
            gravity = Gravity.CENTER
            maxLines = 1
            setPadding(0, Ui.dp(this@LookActivity, 10), 0, Ui.dp(this@LookActivity, 8))
        })
        card.addView(View(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                if (picked) {
                    setColor(getColor(R.color.card))
                    setStroke(Ui.dp(this@LookActivity, 6), getColor(R.color.brand))
                } else {
                    setColor(Color.TRANSPARENT)
                    setStroke(Ui.dp(this@LookActivity, 2), getColor(R.color.text_second))
                }
            }
        }, LinearLayout.LayoutParams(Ui.dp(this, 22), Ui.dp(this, 22)))
        Ui.tap(card, 14) {
            if (code != Look.mode(this)) {
                Look.set(this, code)
                // This screen draws itself again in the new look; the ones under it do so when they come back.
                recreate()
            }
        }
        return card
    }

    /**
     * A tiny screen in the colours of that look: a heading, a card and a button. The colours are
     * the palette's own values, not resources, because the picture must show the other look too.
     */
    private fun preview(code: String): View {
        fun half(night: Boolean): LinearLayout {
            val ground = if (night) NIGHT_BG else DAY_BG
            val card = if (night) NIGHT_CARD else DAY_CARD
            val ink = if (night) NIGHT_TEXT else DAY_TEXT
            val box = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundColor(ground)
                setPadding(Ui.dp(this@LookActivity, 8), Ui.dp(this@LookActivity, 9), Ui.dp(this@LookActivity, 8), Ui.dp(this@LookActivity, 8))
            }
            box.addView(View(this).apply { background = bar(ink, 3) }, LinearLayout.LayoutParams(Ui.dp(this, 26), Ui.dp(this, 6)))
            box.addView(View(this).apply { background = bar(card, 6) }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f).apply {
                topMargin = Ui.dp(this@LookActivity, 6)
                bottomMargin = Ui.dp(this@LookActivity, 6)
            })
            box.addView(View(this).apply { background = bar(BRAND, 5) }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 12)))
            return box
        }
        val frame = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            isBaselineAligned = false
            background = Ui.rounded(this@LookActivity, R.color.line, 12)
            clipToOutline = true
        }
        val tall = LinearLayout.LayoutParams.MATCH_PARENT
        when (code) {
            Look.LIGHT -> frame.addView(half(false), LinearLayout.LayoutParams(0, tall, 1f))
            Look.DARK -> frame.addView(half(true), LinearLayout.LayoutParams(0, tall, 1f))
            else -> {
                frame.addView(half(false), LinearLayout.LayoutParams(0, tall, 1f))
                frame.addView(half(true), LinearLayout.LayoutParams(0, tall, 1f))
            }
        }
        return frame
    }

    private fun bar(color: Int, radiusDp: Int) = GradientDrawable().apply {
        cornerRadius = Ui.dp(this@LookActivity, radiusDp).toFloat()
        setColor(color)
    }

    /** The mark of the language in use. */
    private fun mark(): ImageView = ImageView(this).apply {
        setImageResource(R.drawable.ic_check)
        imageTintList = android.content.res.ColorStateList.valueOf(getColor(R.color.on_brand))
        val inset = Ui.dp(this@LookActivity, 4)
        setPadding(inset, inset, inset, inset)
        background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(getColor(R.color.brand))
        }
        contentDescription = tr("Tanlangan")
        layoutParams = LinearLayout.LayoutParams(Ui.dp(this@LookActivity, 24), Ui.dp(this@LookActivity, 24))
    }

    private companion object {
        // Design v3: the same values as res/values/colors.xml and res/values-night/colors.xml.
        val DAY_BG = Color.parseColor("#F4F4F1")
        val DAY_CARD = Color.parseColor("#FFFFFF")
        val DAY_TEXT = Color.parseColor("#16181D")
        val NIGHT_BG = Color.parseColor("#101114")
        val NIGHT_CARD = Color.parseColor("#1A1C21")
        val NIGHT_TEXT = Color.parseColor("#EDEDEA")
        val BRAND = Color.parseColor("#22408A")
    }
}
