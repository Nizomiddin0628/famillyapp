package uz.famillyapp.probe

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Brings protection back after the phone restarts or the probe is updated. */
class BootReceiver : BroadcastReceiver() {
    private val handled = setOf(
        Intent.ACTION_BOOT_COMPLETED,
        "android.intent.action.QUICKBOOT_POWERON",
        Intent.ACTION_MY_PACKAGE_REPLACED,
    )

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action !in handled) return
        ProbeLog.add(context, "BOOT", action.substringAfterLast('.'))
        if (Prefs.enabled(context)) {
            BlockService.start(context, if (action == Intent.ACTION_MY_PACKAGE_REPLACED) "app updated" else "phone restarted")
        }
    }
}
