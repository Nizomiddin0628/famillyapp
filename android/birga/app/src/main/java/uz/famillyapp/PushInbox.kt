package uz.famillyapp

import uz.famillyapp.child.Store
import uz.famillyapp.child.Sync
import uz.famillyapp.parent.Api
import uz.famillyapp.parent.Session

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import org.json.JSONObject
import java.util.concurrent.Executors

/**
 * What a push means, without Firebase itself (lib/Push.kt hands everything here).
 *
 * A parent's phone gets notifications with a title (SOS, a task handed in, a phone that went
 * silent): Android shows them by itself when the app is closed, and this shows them while it is
 * open. A child's phone gets silent messages ("sync", "locate_now", "unpaired") that make it ask
 * the server at once instead of at the next round.
 *
 * The phone's push token goes to the server: a parent's with PUT me/push-token/ after every
 * sign-in, a child's with every heartbeat.
 */
object PushInbox {
    const val CHANNEL_SOS = "sos"
    const val CHANNEL_TASKS = "tasks"
    const val CHANNEL_ALERTS = "alerts"
    const val CHANNEL_KINDER = "kinder"
    const val CHANNEL_HEALTH = "health"

    private val worker = Executors.newSingleThreadExecutor()
    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences("push", Context.MODE_PRIVATE)

    /** This phone's token, or "" before Firebase gave one (or when push is not set up). */
    fun saved(context: Context): String = prefs(context).getString("token", "") ?: ""

    /** The channels the server names (push/services.py, CHANNELS). Made once; Android keeps them (the names follow the language). */
    fun channels(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        manager.createNotificationChannel(NotificationChannel(CHANNEL_SOS, "SOS", NotificationManager.IMPORTANCE_HIGH).apply {
            description = tr("Bola SOS tugmasini bosganda")
        })
        manager.createNotificationChannel(NotificationChannel(CHANNEL_TASKS, tr("Vazifalar va sovgʻalar"), NotificationManager.IMPORTANCE_DEFAULT).apply {
            description = tr("Topshirilgan vazifa, sovgʻaga yetilgani")
        })
        manager.createNotificationChannel(NotificationChannel(CHANNEL_ALERTS, tr("Ogohlantirishlar"), NotificationManager.IMPORTANCE_DEFAULT).apply {
            description = tr("Telefon jim qoldi, himoya oʻchirildi, yangi telefon ulanmoqchi")
        })
        manager.createNotificationChannel(NotificationChannel(CHANNEL_KINDER, tr("Bogʻcha va maktab"), NotificationManager.IMPORTANCE_DEFAULT).apply {
            description = tr("Tarbiyachining javobi, keldi va olib ketildi, eʼlonlar")
        })
        manager.createNotificationChannel(NotificationChannel(CHANNEL_HEALTH, tr("Dori va shifokor"), NotificationManager.IMPORTANCE_HIGH).apply {
            description = tr("Bola dorini ichmadi, shifokor qabuli yoki emlash yaqinlashdi")
        })
    }

    /**
     * Android 13 and newer show a notification only with the person's yes: asked once, on the
     * parent's home screen. A "no" is respected; Bildirishnomalar then says where to switch it on.
     */
    fun askOnce(activity: android.app.Activity) {
        if (android.os.Build.VERSION.SDK_INT < 33 || !uz.famillyapp.lib.Push.ready(activity)) return
        if (activity.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) == android.content.pm.PackageManager.PERMISSION_GRANTED) return
        if (prefs(activity).getBoolean("asked", false)) return
        prefs(activity).edit().putBoolean("asked", true).apply()
        activity.requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 41)
    }

    /** Whether Android lets this app show notifications at all (the person can switch them off in the phone's settings). */
    fun allowed(context: Context): Boolean =
        context.getSystemService(NotificationManager::class.java)?.areNotificationsEnabled() ?: false

    /** A new token from Firebase: kept, and sent where this phone is known. */
    fun token(context: Context, token: String) {
        if (token.isEmpty()) return
        val app = context.applicationContext
        prefs(app).edit().putString("token", token).apply()
        worker.execute {
            sendForParent(app)
            if (Store.status(app) == Store.ACTIVE) Sync.heartbeatNow(app) // the heartbeat carries the token
        }
    }

    /** After a sign-in, and whenever the parent's home screen opens: the token, if this sign-in does not have it yet. */
    fun parentCheck(context: Context) {
        val app = context.applicationContext
        worker.execute { sendForParent(app) }
    }

    private fun sendForParent(context: Context) {
        if (!Session.signedIn(context)) return
        val token = saved(context)
        if (token.isEmpty() || token == Session.pushSent(context)) return
        val reply = Api.call(context, "PUT", "me/push-token/", JSONObject().put("fcm_token", token))
        if (reply.ok) Session.setPushSent(context, token)
    }

    /** One message. With a title it is a notification for a parent; without one, a signal for a child's phone. */
    fun message(context: Context, data: Map<String, String>, title: String?, body: String?, channel: String?) {
        if (!title.isNullOrEmpty()) {
            show(context, data, title, body.orEmpty(), channel ?: CHANNEL_ALERTS)
            return
        }
        if (Store.status(context) != Store.ACTIVE) return
        when (data["kind"]) {
            "sync" -> {
                val what = data["what"].orEmpty().split(',')
                if ("rules" in what) Sync.rules(context)
                if ("tasks" in what || "rewards" in what) Sync.lists(context)
                if ("care" in what) Sync.care(context)
                if ("games" in what) Sync.games(context)
                if ("words" in what) Sync.words(context)
                if ("languages" in what) Sync.languages(context)
                if ("diary" in what) Sync.diary(context)
                if ("zones" in what) Sync.zones(context)
            }
            "locate_now" -> Sync.locate(context)
            // The server's own answer decides: a phone it no longer knows goes back to pairing.
            "unpaired" -> Sync.check(context)
        }
    }

    /** A notification while the app is open (when it is closed, Android shows it by itself). */
    private fun show(context: Context, data: Map<String, String>, title: String, body: String, channel: String) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (!manager.areNotificationsEnabled()) return
        channels(context)
        val open = Intent(context, StartActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        for ((key, value) in data) open.putExtra("push_$key", value)
        val id = (data["kind"].orEmpty() + title + System.currentTimeMillis() / 1000).hashCode()
        val tap = PendingIntent.getActivity(context, id, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val notification = Notification.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_notify)
            .setColor(context.getColor(R.color.brand))
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(Notification.BigTextStyle().bigText(body))
            .setAutoCancel(true)
            .setContentIntent(tap)
            .setCategory(if (channel == CHANNEL_SOS) Notification.CATEGORY_ALARM else Notification.CATEGORY_MESSAGE)
            .build()
        manager.notify(id, notification)
    }
}
