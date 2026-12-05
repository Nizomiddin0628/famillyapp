package uz.famillyapp.kinder

import uz.famillyapp.R
import uz.famillyapp.Ui
import uz.famillyapp.parent.Api
import uz.famillyapp.parent.Screen
import uz.famillyapp.parent.Texts
import uz.famillyapp.tr

import android.os.Bundle
import android.view.Gravity
import android.widget.LinearLayout
import org.json.JSONObject

/** The teacher's «Xabarlar»: each child's last note or message, the unseen ones first. */
class InboxActivity : Screen() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        loading(tr("Xabarlar"), back = false)
    }

    override fun onResume() {
        super.onResume()
        load()
    }

    private fun load() {
        val group = Teacher.group(this)
        if (group.isEmpty()) {
            finish()
            return
        }
        work({ Api.call(this, "GET", "kinder/groups/$group/inbox/") }) { reply ->
            if (!reply.ok) {
                trouble(tr("Xabarlar"), reply, back = false) { load() }
                return@work
            }
            draw(Kinder.list(reply.arr))
        }
    }

    private fun draw(rows: List<JSONObject>) {
        clear()
        title(tr("Xabarlar"), back = false)
        if (rows.isEmpty()) page.addView(text(tr("Guruhda hali bola yoʻq."), 15f, R.color.text_second))
        val unread = rows.sumOf { it.optInt("unread") }
        for (row in rows) {
            val card = Ui.card(this)
            val line = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            line.addView(avatar(row.optString("child"), R.color.brand_tint, 44))
            val words = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(Ui.dp(this@InboxActivity, 12), 0, Ui.dp(this@InboxActivity, 8), 0)
            }
            words.addView(text(row.optString("child"), 16f, weight = 700))
            val last = row.optString("last")
            words.addView(text(last.ifBlank { tr("Hali xabar yoʻq") }, 14f, R.color.text_second).apply { maxLines = 2 })
            line.addView(words, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            val end = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.END
            }
            if (!row.isNull("last_at")) end.addView(text(Texts.clock(row.optString("last_at")), 12f, R.color.text_second))
            val count = row.optInt("unread")
            if (count > 0) end.addView(Kinder.pill(this, count.toString(), R.color.brand, R.color.on_brand))
            line.addView(end)
            card.addView(line)
            card.contentDescription = row.optString("child") + ". " + last + if (count > 0) tr(". {0} ta yangi", count) else ""
            Ui.tap(card, 22) {
                open(ThreadActivity::class.java, "enrollment" to row.optString("enrollment"), "title" to row.optString("child"), "role" to "teacher")
            }
            page.addView(card)
            gap(8)
        }
        Teacher.menu(this, page, Teacher.Place.INBOX, unread)
    }
}
