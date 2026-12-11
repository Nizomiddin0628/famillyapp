package uz.famillyapp.child

import uz.famillyapp.tr

import uz.famillyapp.BaseActivity
import uz.famillyapp.R
import uz.famillyapp.Ui

import android.os.Bundle
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView

/** The child's points and the rewards the parents promised, each with how much is left to collect. */
class RewardsActivity : BaseActivity() {

    private lateinit var balance: TextView
    private lateinit var list: LinearLayout
    private var shown = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val page = Ui.page(this)
        page.addView(Ui.label(this, tr("Ballar va sovgʻalar"), 24f, heading = true))
        page.addView(Ui.gap(this, 16))

        val card = Ui.card(this, R.color.saffron_tint, radiusDp = 20)
        card.addView(Ui.label(this, tr("Ballaring"), 14f, R.color.text_second, weight = 500))
        balance = Ui.label(this, "0", 44f, heading = true)
        card.addView(balance)
        card.addView(Ui.label(this, tr("Vazifani bajarsang, ota-onang tasdiqlagach ball qoʻshiladi. Ball yetganda sovgʻani ota-onang beradi."), 14f, R.color.text_second))
        page.addView(card)
        page.addView(Ui.gap(this, 16))

        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        page.addView(list)
        ChildMenu.show(this, page, ChildMenu.REWARDS)
    }

    override fun onResume() {
        super.onResume()
        show()
        Sync.lists(this) { runOnUiThread { if (!isFinishing) show() } }
    }

    private fun show() {
        val text = Store.getString(this, Store.REWARDS)
        if (text == shown) return
        shown = text
        val json = Queues.parse(text)
        val points = json?.optInt("points_balance") ?: 0
        balance.text = points.toString()
        list.removeAllViews()
        val rewards = Lists.rewards(json)
        if (rewards.isEmpty()) {
            val empty = Ui.card(this)
            empty.addView(Ui.label(this, tr("Ota-onang hali sovgʻa qoʻshmagan"), 15f, R.color.text_second))
            list.addView(empty)
            return
        }
        // Reached first, then the ones still collecting (nearest first), the ones already given last.
        val order = rewards.sortedWith(compareBy({ rank(it.status) }, { it.needed }, { it.cost }))
        for (reward in order) {
            list.addView(rewardCard(reward, points))
            list.addView(Ui.gap(this, 10))
        }
    }

    private fun rank(status: String) = when (status) {
        "reached" -> 0
        "active" -> 1
        else -> 2
    }

    private fun rewardCard(reward: RewardItem, points: Int): LinearLayout {
        val given = reward.status == "given"
        val card = Ui.card(this, if (given) R.color.bg else R.color.card)
        card.addView(Ui.label(this, reward.title, 17f, if (given) R.color.text_second else R.color.text, weight = 600))
        card.addView(Ui.label(this, tr("{0} ball", reward.cost), 14f, R.color.text_second))
        if (!given) {
            val bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
                max = 1000
                progress = if (reward.cost <= 0) 1000 else (points.toLong() * 1000 / reward.cost).toInt().coerceIn(0, 1000)
                progressTintList = getColorStateList(R.color.saffron)
                progressBackgroundTintList = getColorStateList(R.color.saffron_tint)
            }
            card.addView(
                bar,
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 10)).apply {
                    topMargin = Ui.dp(this@RewardsActivity, 10)
                    bottomMargin = Ui.dp(this@RewardsActivity, 8)
                },
            )
        }
        val (line, color) = when (reward.status) {
            "reached" -> tr("Yetding! Ota-onangga ayt") to R.color.teal
            "given" -> tr("Olingan") to R.color.text_second
            else -> tr("Yana {0} ball kerak", reward.needed) to R.color.text
        }
        card.addView(Ui.label(this, line, 15f, color, weight = 600))
        return card
    }
}
