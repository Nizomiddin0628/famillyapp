package uz.famillyapp.parent

import uz.famillyapp.tr

import uz.famillyapp.R
import uz.famillyapp.Ui

import android.os.Bundle
import org.json.JSONObject

/**
 * Telegram hisobot: linking the adult's Telegram, the weekly report on Sunday evening, unlinking.
 * Linking happens in Telegram itself (the bot's Start button), so the screen looks again every
 * time it comes back to the front.
 */
class TelegramActivity : Screen() {
    private var drawn = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        loading(tr("Telegram hisobot"))
    }

    override fun onResume() {
        super.onResume()
        load()
    }

    private fun load() {
        call("GET", "me/telegram/") { reply ->
            val state = reply.obj
            if (!reply.ok || state == null) {
                if (drawn) notice(Texts.problem(reply), error = true) else trouble(tr("Telegram hisobot"), reply) { load() }
                return@call
            }
            draw(state)
        }
    }

    private fun draw(state: JSONObject) {
        clear()
        drawn = true
        title(tr("Telegram hisobot"))
        page.addView(text(tr("Har yakshanba kechqurun oila haqida qisqa hisobot Telegramga keladi: vazifalar, ball, ekran vaqti va SOS."), 15f, R.color.text_second))
        gap(14)
        if (state.optBoolean("linked")) {
            val who = state.optString("username")
            val card = group()
            card.addView(line(R.drawable.ic_send, R.color.teal_tint, tr("Ulangan"), if (who.isNotEmpty()) "@$who" else tr("Telegram hisobingiz")))
            val weekly = switch(state.optBoolean("weekly_report"))
            card.addView(line(R.drawable.ic_time, R.color.brand_tint, tr("Haftalik hisobot"), tr("Yakshanba, 20:00"), last = true, end = weekly) {
                val wanted = !weekly.isChecked
                weekly.isChecked = wanted
                work({ Api.call(this, "PATCH", "me/telegram/", JSONObject().put("weekly_report", wanted)) }) { reply ->
                    if (!reply.ok) {
                        weekly.isChecked = !wanted
                        failed(reply)
                    }
                }
            })
            page.addView(card)
            gap(16)
            page.addView(Ui.button(this, tr("Telegramni uzish"), primary = false) {
                confirm(tr("Telegram uzilsinmi? Haftalik hisobot kelmay qoladi."), tr("Uzish")) {
                    call("DELETE", "me/telegram/") { reply -> if (!failed(reply)) load() }
                }
            })
        } else {
            val card = Ui.card(this)
            card.addView(text(tr("Qanday ulanadi"), 16f, weight = 700))
            card.addView(Ui.gap(this, 6))
            card.addView(text(tr("1. «Telegramga ulash» ni bosing: Telegram ochiladi.\n2. Botda «Start» ni bosing.\n3. Shu sahifaga qayting: «Ulangan» deb chiqadi."), 14f, R.color.text_second))
            page.addView(card)
            gap(16)
            page.addView(Ui.button(this, tr("Telegramga ulash")) {
                call("POST", "me/telegram/") { reply ->
                    if (failed(reply)) return@call
                    browse(reply.obj?.optString("link").orEmpty())
                }
            })
        }
    }
}
