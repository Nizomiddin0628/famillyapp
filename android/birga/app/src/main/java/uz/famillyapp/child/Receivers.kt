package uz.famillyapp.child

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.SystemClock

/** Brings protection back after the phone restarts or the app is updated. */
class BootReceiver : BroadcastReceiver() {
    private val handled = setOf(
        Intent.ACTION_BOOT_COMPLETED,
        "android.intent.action.QUICKBOOT_POWERON",
        Intent.ACTION_MY_PACKAGE_REPLACED,
    )

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action !in handled) return
        // On a parent's phone (or a child's not connected yet) there is nothing to start.
        if (Store.status(context) != Store.ACTIVE) return
        Journal.add(context, "BOOT", action.substringAfterLast('.'))
        HeartbeatReceiver.schedule(context)
        if (Permissions.ready(context)) {
            GuardService.start(context, if (action == Intent.ACTION_MY_PACKAGE_REPLACED) "app updated" else "phone restarted")
        }
    }
}

/**
 * "I am alive" every ten minutes, also while the phone sleeps, with a location for the parents
 * (if the child allowed it) and whatever waits in the queues.
 *
 * A timer inside the service stops when the phone sleeps, and the parents would be told every
 * night that the phone "went silent". An alarm that is allowed while idle wakes the phone for a
 * few seconds instead. The same alarm starts the service again if the phone maker's battery
 * saver killed it.
 */
class HeartbeatReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (Store.status(context) != Store.ACTIVE) return
        schedule(context)
        if (!GuardService.isRunning && Permissions.ready(context)) {
            GuardService.start(context, "alarm found the service stopped")
        }
        val pending = goAsync()
        val app = context.applicationContext
        Thread {
            try {
                Sync.alarmNow(app)
            } catch (e: Exception) {
                Journal.add(app, "ERROR", "alarm work failed: ${e.javaClass.simpleName}")
            } finally {
                pending.finish()
            }
        }.start()
    }

    companion object {
        private fun intent(context: Context): PendingIntent = PendingIntent.getBroadcast(
            context,
            0,
            Intent(context, HeartbeatReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        fun schedule(context: Context) {
            val alarms = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            val at = SystemClock.elapsedRealtime() + Config.HEARTBEAT_EVERY_MS
            try {
                // Not an exact alarm (those need a permission Google Play gives to clocks and calendars only);
                // Android may move it by a few minutes, which is fine here.
                alarms.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, at, intent(context))
            } catch (e: Exception) {
                Journal.add(context, "ERROR", "could not set the heartbeat alarm: ${e.javaClass.simpleName}")
            }
        }

        fun cancel(context: Context) {
            val alarms = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            alarms.cancel(intent(context))
        }
    }
}
