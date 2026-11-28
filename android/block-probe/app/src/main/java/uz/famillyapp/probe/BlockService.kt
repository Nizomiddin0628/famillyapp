package uz.famillyapp.probe

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import java.util.UUID

/**
 * Watches which app is on screen and covers the blocked ones.
 *
 * It runs as a foreground service (the notification "Himoya yoqilgan" keeps it alive), asks
 * UsageStatsManager every half second while the screen is on, and writes ALIVE to the journal
 * once a minute. Each run of the service has its own session id, so the journal shows whether
 * Android or the phone maker killed it (a new START with a new session) or the phone only slept.
 */
class BlockService : Service() {

    companion object {
        private const val POLL_MS = 500L
        private const val ALIVE_MS = 60_000L
        private const val CHANNEL_ID = "protection"
        private const val NOTIFICATION_ID = 1
        private const val EXTRA_REASON = "reason"

        // UsageEvents.Event.ACTIVITY_RESUMED; the same value was MOVE_TO_FOREGROUND before Android 10.
        private const val EVENT_TO_FOREGROUND = 1

        @Volatile
        var isRunning = false
            private set

        fun start(context: Context, reason: String) {
            val intent = Intent(context, BlockService::class.java).putExtra(EXTRA_REASON, reason)
            try {
                context.startForegroundService(intent)
            } catch (e: Exception) {
                ProbeLog.add(context, "ERROR", "could not start the service ($reason): ${e.javaClass.simpleName}")
            }
        }

        fun stop(context: Context) {
            ProbeLog.add(context, "USER_STOP", "")
            context.stopService(Intent(context, BlockService::class.java))
        }
    }

    private val session = UUID.randomUUID().toString().take(8)
    private val mainHandler = Handler(Looper.getMainLooper())
    private lateinit var worker: HandlerThread
    private lateinit var workHandler: Handler
    private lateinit var usage: UsageStatsManager
    private lateinit var overlay: BlockOverlay

    @Volatile
    private var screenOn = true
    private var started = false
    private var lastQuery = 0L
    private var foreground: String? = null
    private var foregroundSince = 0L

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            screenOn = intent.action == Intent.ACTION_SCREEN_ON
            if (screenOn) workHandler.post(poll)
        }
    }

    private val poll = object : Runnable {
        override fun run() {
            workHandler.removeCallbacks(this)
            if (!screenOn) return // nothing to watch while the screen is off; saves battery
            try {
                check()
            } catch (e: Exception) {
                ProbeLog.add(this@BlockService, "ERROR", "check failed: ${e.javaClass.simpleName} ${e.message}")
            }
            workHandler.postDelayed(this, POLL_MS)
        }
    }

    private val alive = object : Runnable {
        override fun run() {
            ProbeLog.add(this@BlockService, "ALIVE", "session=$session")
            workHandler.postDelayed(this, ALIVE_MS)
        }
    }

    override fun onCreate() {
        super.onCreate()
        usage = getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        overlay = BlockOverlay(this)
        worker = HandlerThread("block-probe").apply { start() }
        workHandler = Handler(worker.looper)
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
        }
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(screenReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(screenReceiver, filter)
        }
        screenOn = (getSystemService(Context.POWER_SERVICE) as PowerManager).isInteractive
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startInForeground()
        if (!started) {
            started = true
            isRunning = true
            // No intent means Android brought the service back by itself after killing it.
            val reason = intent?.getStringExtra(EXTRA_REASON) ?: "restarted by Android"
            ProbeLog.add(this, "START", "session=$session reason=$reason")
            workHandler.post(alive)
            workHandler.post(poll)
        }
        return START_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        ProbeLog.add(this, "TASK_REMOVED", "session=$session")
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        isRunning = false
        ProbeLog.add(this, "STOP", "session=$session")
        workHandler.removeCallbacksAndMessages(null)
        worker.quitSafely()
        try {
            unregisterReceiver(screenReceiver)
        } catch (e: Exception) {
            // not registered
        }
        overlay.hide()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    /** Runs on the worker thread. */
    private fun check() {
        val now = System.currentTimeMillis()
        // The first look goes back an hour so an app already open gets noticed; later looks overlap by 1 s.
        val from = if (lastQuery == 0L) now - 60 * 60_000L else lastQuery - 1_000L
        val events = usage.queryEvents(from, now)
        lastQuery = now
        val event = UsageEvents.Event()
        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            if (event.eventType == EVENT_TO_FOREGROUND && event.timeStamp >= foregroundSince) {
                foreground = event.packageName
                foregroundSince = event.timeStamp
            }
        }
        val onScreen = foreground ?: return
        val block = onScreen != packageName && onScreen in Prefs.blocked(this)
        val since = foregroundSince
        mainHandler.post {
            if (block) overlay.show(onScreen, since) else if (overlay.isShowing) overlay.hide()
        }
    }

    private fun startInForeground() {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Himoya", NotificationManager.IMPORTANCE_LOW),
        )
        val openApp = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_lock)
            .setContentTitle("Himoya yoqilgan")
            .setContentText("Tanlangan ilovalar bloklanadi")
            .setOngoing(true)
            .setContentIntent(openApp)
            .build()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }
}
