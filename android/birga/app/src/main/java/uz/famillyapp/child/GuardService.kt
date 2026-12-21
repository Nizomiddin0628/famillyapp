package uz.famillyapp.child

import uz.famillyapp.tr

import uz.famillyapp.Dev
import uz.famillyapp.R

import android.app.KeyguardManager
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
import android.os.SystemClock
import android.telecom.TelecomManager
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

/**
 * The protection itself: a foreground service that watches which app is on screen, counts today's
 * screen time, and covers an app the rules do not allow right now (a blocked app, the daily limit
 * used up, or the parent's "lock now").
 *
 * It works from the copy of the rules kept on the phone, so it needs no internet to block.
 * The notification "Himoya yoqilgan" is always visible: the app never works hidden.
 */
class GuardService : Service() {

    companion object {
        private const val CHANNEL_GUARD = "guard"
        private const val CHANNEL_TIME = "time"
        private const val NOTIFICATION_GUARD = 1
        private const val NOTIFICATION_WARNING = 2
        private const val EXTRA_REASON = "reason"

        // UsageEvents.Event.ACTIVITY_RESUMED; the same value was MOVE_TO_FOREGROUND before Android 10.
        private const val EVENT_TO_FOREGROUND = 1

        @Volatile
        var isRunning = false
            private set

        /** Today's counted screen time, for the home screen of the app. */
        @Volatile
        var usedSeconds = 0
            private set

        @Volatile
        private var reloadRules = true

        fun start(context: Context, reason: String) {
            val intent = Intent(context, GuardService::class.java).putExtra(EXTRA_REASON, reason)
            try {
                context.startForegroundService(intent)
            } catch (e: Exception) {
                // Android may refuse a start from the background; opening the app or the next alarm tries again.
                Journal.add(context, "ERROR", "could not start the service ($reason): ${e.javaClass.simpleName}")
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, GuardService::class.java))
        }

        /** New rules were saved: the service takes them at its next look, within a fraction of a second. */
        fun rulesChanged() {
            reloadRules = true
        }

        @Volatile
        private var passApps: Set<String> = emptySet()

        @Volatile
        private var passUntil = 0L

        /**
         * This app opens the camera for a task photo. The camera is another app, which the daily limit
         * or a lock would close at once; it stays open for a few minutes instead.
         */
        fun allowForAWhile(apps: Set<String>) {
            passApps = apps
            passUntil = SystemClock.elapsedRealtime() + Config.CAMERA_PASS_MS
        }

        /** The photo is taken: the camera follows the rules again. */
        fun endPass() {
            passUntil = 0L
        }
    }

    private val session = UUID.randomUUID().toString().take(8)
    private val mainHandler = Handler(Looper.getMainLooper())
    private lateinit var worker: HandlerThread
    private lateinit var workHandler: Handler
    private lateinit var usage: UsageStatsManager
    private lateinit var keyguard: KeyguardManager
    private lateinit var overlay: BlockOverlay
    private lateinit var counter: UsageCounter

    @Volatile
    private var screenOn = true
    private var started = false

    // Everything below is used on the worker thread only.
    private var rules: Rules? = null
    private var alwaysOpen: Set<String> = Config.ALWAYS_OPEN
    private var homeScreens: Set<String> = emptySet()
    private var browsers: Set<String> = emptySet()
    private var lastQuery = 0L
    private var foreground: String? = null
    private var foregroundSince = 0L // by the phone's clock, as Android's record gives it
    private var foregroundChangedAt = 0L // by uptime
    private var lastLookAt = 0L
    private var blockedApp: String? = null
    private var blockedWhy = Block.NONE
    private var blockShownAt = 0L
    /** When YouTube was last swapped for the video lessons (see [block]). */
    private var youtubeSwappedAt = 0L
    private var protectionOk = true
    /** What of the location the parents set up is gone (see [LocationGuard]); empty = all there. */
    private var locationLost: List<String> = emptyList()
    private var locationCheckedAt = 0L
    private var usageAccessOk = true
    private var rulesAskedAt = 0L
    private var usageSavedAt = 0L
    private var usageRebuiltAt = 0L
    private var permissionsCheckedAt = 0L
    private var usageSentAt = 0L
    private var sosTriedAt = 0L

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_SCREEN_ON -> {
                    screenOn = true
                    workHandler.post(look)
                }
                Intent.ACTION_SCREEN_OFF -> {
                    screenOn = false
                    workHandler.post { counter.save() }
                }
                Intent.ACTION_SHUTDOWN -> {
                    // Tell the server the phone is being switched off, so nobody is alarmed by the silence.
                    val pending = goAsync()
                    val app = applicationContext
                    Thread {
                        try {
                            Sync.heartbeatNow(app, event = "shutdown", timeoutMs = 3_000)
                        } finally {
                            pending.finish()
                        }
                    }.start()
                }
            }
        }
    }

    private val look = object : Runnable {
        override fun run() {
            workHandler.removeCallbacks(this)
            if (!screenOn) return // nothing to watch while the screen is off; saves battery
            var fast = true
            try {
                fast = lookOnce()
            } catch (e: Exception) {
                Journal.add(this@GuardService, "ERROR", "look failed: ${e.javaClass.simpleName} ${e.message}")
            }
            workHandler.postDelayed(this, if (fast) Config.POLL_FAST_MS else Config.POLL_NORMAL_MS)
        }
    }

    /** Medicine and visit reminders: every half minute, screen on or off (the alarm covers deep sleep). */
    private val care = object : Runnable {
        override fun run() {
            try {
                CareReminders.check(this@GuardService)
            } catch (e: Exception) {
                Journal.add(this@GuardService, "ERROR", "care check failed: ${e.javaClass.simpleName}")
            }
            workHandler.postDelayed(this, Config.CARE_EVERY_MS)
        }
    }

    private val alive = object : Runnable {
        override fun run() {
            Journal.add(this@GuardService, "ALIVE", "session=$session")
            mainHandler.post { watchMoves() } // location may have been allowed since the start
            workHandler.postDelayed(this, Config.ALIVE_MS)
        }
    }

    override fun onCreate() {
        super.onCreate()
        usage = getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        keyguard = getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
        overlay = BlockOverlay(this)
        counter = UsageCounter(this)
        worker = HandlerThread("guard").apply { start() }
        workHandler = Handler(worker.looper)
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SHUTDOWN)
        }
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(screenReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(screenReceiver, filter)
        }
        screenOn = (getSystemService(Context.POWER_SERVICE) as PowerManager).isInteractive
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForegroundNow(notification(true))
        if (Store.status(this) != Store.ACTIVE) {
            stopSelf() // not connected to a family (any more): nothing to protect
            return START_NOT_STICKY
        }
        if (!started) {
            started = true
            isRunning = true
            // No intent means Android brought the service back by itself after killing it.
            val reason = intent?.getStringExtra(EXTRA_REASON) ?: "restarted by Android"
            Journal.add(this, "START", "session=$session reason=$reason")
            reloadRules = true
            workHandler.post { prepare() }
            workHandler.post(alive)
            workHandler.post(care)
            workHandler.post(look)
            HeartbeatReceiver.schedule(this)
            Sync.all(this)
            // Places other apps had the phone find, for free (no-op until location is allowed "all the time").
            mainHandler.post { watchMoves() }
        }
        return START_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        Journal.add(this, "TASK_REMOVED", "session=$session")
        super.onTaskRemoved(rootIntent)
    }

    /** The phone's place whenever it has moved (Places.Watch); started again when the permission comes later. */
    private val moves by lazy { Places.Watch(this) { Sync.moved(this, it) } }

    private fun watchMoves() {
        if (!isRunning || moves.running) return
        if (moves.start()) Journal.add(this, "PLACE", "watching moves")
    }

    override fun onDestroy() {
        isRunning = false
        moves.stop()
        if (started) Journal.add(this, "STOP", "session=$session")
        workHandler.removeCallbacksAndMessages(null)
        workHandler.post { counter.save() }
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

    // --- On the worker thread -------------------------------------------------------------------

    /** Once per start: which apps may never be closed, and today's time counted so far. */
    private fun prepare() {
        homeScreens = findHomeScreens()
        alwaysOpen = Config.ALWAYS_OPEN + homeScreens + setOfNotNull(packageName, defaultPhoneApp())
        browsers = findBrowsers() - alwaysOpen
        val zone = Store.zone(this)
        val today = Decider.today(zone, trueNow())
        // The phone was off (or the service was not running) when the day changed: the parents still get that day.
        val savedDay = Store.usageDay(this)
        if (savedDay.isNotEmpty() && savedDay != today) {
            Sync.usage(this, savedDay, UsageCounter.toSeconds(Store.usage(this), alwaysOpen))
        }
        // A phone connected before counting from the connection existed: today starts now.
        if (Store.countFrom(this) == 0L) Store.startCounting(this)
        counter.open(today)
        rebuildUsage(zone)
        Photos.deleteOld(this, Queues.items(this, Queues.SUBMISSIONS).map { it.optString("photo") }.toSet())
    }

    /**
     * One look at the screen. Returns true when the next look should come soon: on the home screen
     * and just after an app came up, which is when a blocked app is about to appear.
     */
    private fun lookOnce(): Boolean {
        val wall = System.currentTimeMillis()
        val uptime = SystemClock.elapsedRealtime()
        val now = trueNow()

        if (reloadRules) {
            reloadRules = false
            rules = Store.rules(this)
        }
        val current = rules
        val zone = current?.zone ?: Store.zone(this)
        val today = Decider.today(zone, now)
        if (counter.day != today) {
            counter.save()
            if (counter.day.isNotEmpty()) Sync.usage(this, counter.day, counter.perAppSeconds(alwaysOpen))
            counter.open(today)
            rebuildUsage(zone)
        }
        // The camera opened for a task photo stays open for a few minutes.
        val open = if (uptime < passUntil) alwaysOpen + passApps else alwaysOpen

        if (usageAccessOk) {
            readForeground(wall, uptime)
        } else {
            foreground = null // without usage access nothing is known; do not go on counting the last app seen
        }
        val elapsed = (uptime - lastLookAt).coerceIn(0L, 2_000L)
        lastLookAt = uptime

        if (uptime - locationCheckedAt >= Config.LOCATION_CHECK_MS) {
            locationCheckedAt = uptime
            checkLocation()
        }

        // A developer's phone moved to the parent part (Sinov rejimi): the child's rules wait, nothing
        // is blocked or counted until the phone is moved back to the child part.
        val app = if (Dev.parentOnTop(this)) null else foreground
        var why = Block.NONE
        val unlocked = !keyguard.isKeyguardLocked
        if (app != null && unlocked) {
            val used = counter.seconds { Decider.counts(current, it, alwaysOpen) }
            why = Decider.decide(current, app, open, now, used, browsers, counter.secondsOf(app), locationLost.isEmpty())
            if (why == Block.NONE && Decider.adds(current, app, alwaysOpen, now)) counter.add(app, elapsed)
        }
        val used = counter.seconds { Decider.counts(current, it, alwaysOpen) }
        usedSeconds = used

        if (why != Block.NONE && app != null) {
            block(app, why, current, wall, uptime)
        } else if (overlay.isShowing && uptime - blockShownAt >= Config.BLOCK_LINGER_MS) {
            // Back on the home screen (or in an allowed app) and the child had time to read the reason.
            blockedApp = null
            blockedWhy = Block.NONE
            mainHandler.post { overlay.hide() }
        }

        warnBeforeTheEnd(current, now, used, today)
        housekeeping(zone, uptime)

        if (!usageAccessOk) return false // nothing can be seen without usage access; no reason to look often
        return overlay.isShowing || app == null || app in homeScreens || uptime - foregroundChangedAt < Config.FAST_WINDOW_MS
    }

    /** Which app is on screen, from Android's record of app use (the same way the block probe did it). */
    private fun readForeground(wall: Long, uptime: Long) {
        // The first look goes back an hour so an app already open gets noticed; later looks overlap by 1 s.
        val from = if (lastQuery == 0L) wall - 60 * 60_000L else lastQuery - 1_000L
        val events = usage.queryEvents(from, wall)
        lastQuery = wall
        val event = UsageEvents.Event()
        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            if (event.eventType == EVENT_TO_FOREGROUND && event.timeStamp >= foregroundSince) {
                removalWindow(event.className, event.timeStamp)
                val app = UsageCounter.appOf(event.packageName, event.className, packageName)
                if (app != foreground) foregroundChangedAt = uptime
                foreground = app
                foregroundSince = event.timeStamp
            }
        }
    }

    /** When the last removal window was told to the parents (by the phone's clock). */
    private var removalToldAt = 0L

    /**
     * Android's window that removes an app (the package installer's UninstallerActivity and the
     * like) came to the front: Birga may be about to go, and once it is gone it cannot say so. The
     * parents hear it now (uninstall_attempt), at most once in five minutes. It is not blocked:
     * an app may not stop its own removal, and the server tells the parents when the app is gone
     * (app_removed). Which app the window removes cannot be seen from here.
     */
    private fun removalWindow(className: String?, at: Long) {
        val name = className ?: return
        if (!name.contains("Uninstall", ignoreCase = true)) return
        if (at - removalToldAt < 5 * 60_000L) return
        removalToldAt = at
        Journal.add(this, "UNINSTALL", name.substringAfterLast('.'))
        Sync.alert(this, "uninstall_attempt", name.substringAfterLast('.').take(60))
    }

    private fun block(app: String, why: Block, current: Rules?, wall: Long, uptime: Long) {
        // Already covered, or the window was asked for a moment ago and is on its way to the screen.
        val same = blockedApp == app && blockedWhy == why
        if (same && (overlay.isShowing || uptime - blockShownAt < 1_000L)) return
        // The child just pressed "home": the app is leaving the screen, no need to cover it again.
        if (uptime - overlay.leftAt < 1_500L) return
        // YouTube itself is swapped for Birga's video lessons on the child's subjects: what the child
        // came for is a video, and these are the ones the parents' marks chose. The block window only
        // comes when the lessons did not take YouTube's place (YouTube still in front a moment later).
        if (why == Block.YOUTUBE && uptime - youtubeSwappedAt > 4_000L) {
            youtubeSwappedAt = uptime
            blockedApp = app
            blockedWhy = why
            blockShownAt = uptime
            Journal.add(this, "BLOCK", "pkg=$app why=youtube, video lessons opened")
            mainHandler.post { openVideos() }
            return
        }
        blockedApp = app
        blockedWhy = why
        blockShownAt = uptime
        val title: String
        val body: String
        val lessons = tr("Ruxsat berilgan sayt va videolar") to { openLessons() }
        var extra: Pair<String, () -> Unit>? = null
        when (why) {
            Block.LOCKED -> {
                title = tr("Telefon dam olyapti")
                body = tr("Ota-onang telefonni {0} gacha qulflagan.", clock(current?.lockedUntil ?: 0L, current?.zone ?: ""))
            }
            Block.TIME_UP -> {
                title = tr("Bugungi vaqt tugadi")
                body = tr("Ekran vaqti ertaga yana ochiladi.")
            }
            Block.APP_TIME_UP -> {
                title = tr("Bu ilovaga bugungi vaqt tugadi")
                body = tr("Ota-onang bu ilovaga kuniga {0} daqiqa bergan. Ertaga yana ochiladi.", current?.appLimits?.get(app) ?: 0)
            }
            Block.WEB -> {
                title = tr("Brauzer yopiq")
                body = tr("Ota-onang ruxsat bergan saytlar Birga ichida ochiladi.")
                extra = lessons
            }
            Block.YOUTUBE -> {
                title = tr("YouTube yopiq")
                body = tr("Senga fanlaring boʻyicha tanlangan video darslar Birga ichida ochiladi.")
                extra = tr("Video darslar") to { openVideos() }
            }
            Block.LOCATION_OFF -> {
                if ("location" in locationLost) {
                    title = tr("Joylashuv oʻchirilgan")
                    body = tr("Ota-onang qayerdaligingni koʻrib turishi kerak. Joylashuvni (GPS) yoqsang, ilovalar yana ochiladi.")
                    extra = tr("Joylashuvni yoqish") to { openPage(Intent(android.provider.Settings.ACTION_LOCATION_SOURCE_SETTINGS)) }
                } else {
                    title = tr("Joylashuv ruxsati olib tashlangan")
                    body = tr("Birga'ga joylashuvni «Har doim» va «Aniq joylashuv» bilan qayta ruxsat bersang, ilovalar yana ochiladi.")
                    extra = tr("Ruxsatni qaytarish") to { openPage(Permissions.appDetailsScreen(this)) }
                }
            }
            Block.STUDY -> {
                title = tr("Hozir dars vaqti")
                body = tr("{0} gacha faqat dars ilovalari va darslar ochiq.", clock(current?.studyUntil ?: 0L, current?.zone ?: ""))
                extra = lessons
            }
            else -> {
                title = tr("Bu ilova yopiq")
                body = tr("Ota-onang bu ilovani yopib qoʻygan.")
            }
        }
        val delay = wall - foregroundSince
        mainHandler.post {
            if (overlay.show(title, body, extra)) {
                Journal.add(this, "BLOCK", "pkg=$app ms=$delay why=${why.name.lowercase(Locale.ROOT)}")
            } else {
                Journal.add(this, "ERROR", "no overlay permission, could not block $app")
            }
            // The window alone leaves the app running underneath; on the home screen it stops.
            overlay.goHome()
        }
    }

    /** One notification when five minutes of today's time are left. */
    private fun warnBeforeTheEnd(current: Rules?, now: Long, used: Int, today: String) {
        val limit = current?.let { Decider.limitSeconds(it, now) } ?: return
        val left = limit - used
        if (left <= 0 || left > Config.WARN_LEFT_SECONDS || limit <= Config.WARN_LEFT_SECONDS) return
        if (Store.getString(this, Store.WARNED_DAY) == today) return
        Store.setString(this, Store.WARNED_DAY, today)
        val warning = Notification.Builder(this, CHANNEL_TIME)
            .setSmallIcon(R.drawable.ic_notify)
            .setContentTitle(tr("5 daqiqa qoldi"))
            .setContentText(tr("Bugungi ekran vaqti tugayapti."))
            .setContentIntent(openApp())
            .setAutoCancel(true)
            .build()
        try {
            getSystemService(NotificationManager::class.java).notify(NOTIFICATION_WARNING, warning)
        } catch (e: Exception) {
            // Notifications are turned off: the block window will say it instead.
        }
    }

    /** The slower jobs, each on its own clock. */
    private fun housekeeping(zone: String, uptime: Long) {
        if (uptime - usageSavedAt >= Config.USAGE_SAVE_MS) {
            usageSavedAt = uptime
            counter.save()
        }
        if (uptime - usageRebuiltAt >= Config.USAGE_REBUILD_MS) rebuildUsage(zone)
        if (uptime - rulesAskedAt >= Config.RULES_EVERY_MS) {
            rulesAskedAt = uptime
            Sync.rules(this)
        }
        if (uptime - permissionsCheckedAt >= Config.PERMISSION_CHECK_MS) {
            permissionsCheckedAt = uptime
            checkProtection()
        }
        if (uptime - usageSentAt >= Config.USAGE_SEND_MS) {
            usageSentAt = uptime
            Sync.usage(this, counter.day, counter.perAppSeconds(alwaysOpen))
        }
        // An SOS that has not reached the server yet is tried again every few seconds.
        if (uptime - sosTriedAt >= Config.SOS_RETRY_MS && Sync.sosWaiting(this)) {
            sosTriedAt = uptime
            Sync.flush(this)
        }
    }

    private fun rebuildUsage(zone: String) {
        usageRebuiltAt = SystemClock.elapsedRealtime()
        val wall = System.currentTimeMillis()
        // The day starts by the server's clock; Android's record is kept by the phone's clock.
        val shift = trueNow() - wall
        // Only from when this phone became the child's: what came before is not the child's time.
        counter.rebuild(maxOf(Decider.dayStart(zone, trueNow()) - shift, Store.countFrom(this)), wall, screenOn)
        counter.save()
    }

    /**
     * A permission the blocking needs was turned off (or on again): the notification says so and
     * the parents get an alert. Told once per change, not on every look.
     */
    private fun checkProtection() {
        val usageOk = Permissions.hasUsageAccess(this)
        val overlayOk = Permissions.hasOverlay(this)
        usageAccessOk = usageOk
        val ok = usageOk && overlayOk
        if (ok == protectionOk) return
        protectionOk = ok
        val lost = when {
            !usageOk && !overlayOk -> "usage_access,overlay"
            !usageOk -> "usage_access"
            !overlayOk -> "overlay"
            else -> ""
        }
        Journal.add(this, "PERMISSION", if (ok) "all back" else "lost $lost")
        if (!ok && !Store.getFlag(this, Store.PROTECTION_LOST)) Sync.alert(this, "protection_off", lost)
        Store.setFlag(this, Store.PROTECTION_LOST, !ok)
        showGuardNotification()
    }

    /**
     * The phone's location, which the parents must always be able to see. Android does not let an
     * app switch it on again, so while it is off (or Birga's permission for it is taken away) the
     * apps close, the notification says so and the parents get an alert once per change.
     */
    private fun checkLocation() {
        val switchedOn = Places.switchedOn(this)
        val given = Places.allowed(this)
        val precise = Places.precise(this)
        val always = Places.allowedAlways(this)
        // Remember what was given: what the parents set up is what may not be taken away later.
        if (given && !Store.getFlag(this, Store.LOCATION_HAD)) Store.setFlag(this, Store.LOCATION_HAD, true)
        if (precise && !Store.getFlag(this, Store.LOCATION_HAD_PRECISE)) Store.setFlag(this, Store.LOCATION_HAD_PRECISE, true)
        if (always && !Store.getFlag(this, Store.LOCATION_HAD_ALWAYS)) Store.setFlag(this, Store.LOCATION_HAD_ALWAYS, true)
        val lost = LocationGuard.lost(
            switchedOn, given, precise, always,
            Store.getFlag(this, Store.LOCATION_HAD),
            Store.getFlag(this, Store.LOCATION_HAD_PRECISE),
            Store.getFlag(this, Store.LOCATION_HAD_ALWAYS),
        )
        if (lost == locationLost) return
        locationLost = lost
        val code = lost.joinToString(",")
        Journal.add(this, "LOCATION", if (lost.isEmpty()) "all back" else "lost $code")
        if (lost.isNotEmpty() && Store.getString(this, Store.LOCATION_LOST) != code) Sync.alert(this, "protection_off", code)
        Store.setString(this, Store.LOCATION_LOST, code)
        showGuardNotification()
    }

    private fun showGuardNotification() {
        try {
            getSystemService(NotificationManager::class.java).notify(NOTIFICATION_GUARD, notification(protectionOk))
        } catch (e: Exception) {
            // Notifications are turned off.
        }
    }

    private fun openPage(intent: Intent) {
        try {
            startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: Exception) {
            Journal.add(this, "ERROR", "could not open settings: ${e.javaClass.simpleName}")
        }
    }

    private fun trueNow(): Long = TrueTime.now(System.currentTimeMillis(), SystemClock.elapsedRealtime())

    /** The day's video lessons, from the window that closes YouTube. */
    private fun openVideos() {
        try {
            startActivity(Intent(this, VideosActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: Exception) {
            Journal.add(this, "ERROR", "could not open the video lessons: ${e.javaClass.simpleName}")
        }
    }

    /** Birga's own list of allowed sites and videos, from the block window. */
    private fun openLessons() {
        try {
            startActivity(Intent(this, WebActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: Exception) {
            Journal.add(this, "ERROR", "could not open the lessons: ${e.javaClass.simpleName}")
        }
    }

    /** Every app that opens web pages; they close when the parent allows only Birga's sites. */
    private fun findBrowsers(): Set<String> = try {
        val page = Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://example.com/"))
            .addCategory(Intent.CATEGORY_BROWSABLE)
        @Suppress("DEPRECATION")
        packageManager.queryIntentActivities(page, android.content.pm.PackageManager.MATCH_ALL)
            .map { it.activityInfo.packageName }.toSet() - packageName
    } catch (e: Exception) {
        emptySet()
    }

    private fun findHomeScreens(): Set<String> = try {
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        @Suppress("DEPRECATION")
        packageManager.queryIntentActivities(home, 0).map { it.activityInfo.packageName }.toSet()
    } catch (e: Exception) {
        emptySet()
    }

    private fun defaultPhoneApp(): String? = try {
        (getSystemService(Context.TELECOM_SERVICE) as TelecomManager).defaultDialerPackage
    } catch (e: Exception) {
        null
    }

    /** 21:30, in the family's time zone. */
    private fun clock(time: Long, zone: String): String {
        val format = SimpleDateFormat("HH:mm", Locale.US)
        format.timeZone = java.util.TimeZone.getTimeZone(Decider.zoneOf(zone))
        // The lock is set by the server's clock; show it as this phone's clock will read at that moment.
        return format.format(Date(time - (trueNow() - System.currentTimeMillis())))
    }

    // --- Notifications ---------------------------------------------------------------------------

    private fun openApp(): PendingIntent = PendingIntent.getActivity(
        this,
        0,
        Intent(this, MainActivity::class.java),
        PendingIntent.FLAG_IMMUTABLE,
    )

    private fun notification(ok: Boolean): Notification {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_GUARD, tr("Himoya"), NotificationManager.IMPORTANCE_LOW),
        )
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_TIME, tr("Ekran vaqti"), NotificationManager.IMPORTANCE_DEFAULT),
        )
        return Notification.Builder(this, CHANNEL_GUARD)
            .setSmallIcon(R.drawable.ic_notify)
            .setContentTitle(
                when {
                    !ok -> tr("Himoya toʻxtab qoldi")
                    locationLost.isNotEmpty() -> tr("Joylashuv oʻchirilgan")
                    else -> tr("Himoya yoqilgan")
                },
            )
            .setContentText(
                when {
                    !ok -> tr("Ruxsat oʻchirilgan. Ilovani ochib, qayta yoqing.")
                    locationLost.isNotEmpty() -> tr("Joylashuvni yoqmaguningcha ilovalar yopiq turadi.")
                    else -> tr("Ota-onang belgilagan qoidalar ishlayapti")
                },
            )
            .setOngoing(true)
            .setContentIntent(openApp())
            .build()
    }

    private fun startForegroundNow(notification: Notification) {
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIFICATION_GUARD, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIFICATION_GUARD, notification)
        }
    }
}
