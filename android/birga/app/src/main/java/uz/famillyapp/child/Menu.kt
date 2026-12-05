package uz.famillyapp.child

import uz.famillyapp.tr

import uz.famillyapp.R
import uz.famillyapp.Ui

import android.app.Activity
import android.content.Intent
import android.widget.LinearLayout
import uz.famillyapp.health.HealthActivity
import uz.famillyapp.health.HealthSync

/**
 * The child's bottom menu: Bugun (the home screen), Sogʻlom hayot, Sovgʻalar. The home screen stays
 * underneath the other two, so Back from them comes home and the stack never grows.
 */
object ChildMenu {
    const val TODAY = 0
    const val HEALTH = 1
    const val REWARDS = 2

    fun show(activity: Activity, page: LinearLayout, current: Int) {
        Ui.menu(
            activity,
            page,
            listOf(
                Ui.Place(tr("Bugun"), R.drawable.ic_home, current == TODAY) { go(activity, current, TODAY) },
                Ui.Place(tr("Sogʻlom hayot"), R.drawable.ic_heart, current == HEALTH) { go(activity, current, HEALTH) },
                Ui.Place(tr("Sovgʻalar"), R.drawable.ic_gift, current == REWARDS) { go(activity, current, REWARDS) },
            ),
        )
    }

    private fun go(activity: Activity, from: Int, to: Int) {
        if (from == to) return
        if (to == TODAY) {
            activity.finish()
            return
        }
        val next = if (to == HEALTH) {
            Intent(activity, HealthActivity::class.java).putExtra(HealthActivity.EXTRA_WHO, HealthSync.CHILD)
        } else {
            Intent(activity, RewardsActivity::class.java)
        }
        activity.startActivity(next)
        if (from != TODAY) activity.finish()
    }
}
