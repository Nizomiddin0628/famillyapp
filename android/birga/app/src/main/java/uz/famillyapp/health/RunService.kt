package uz.famillyapp.health

import uz.famillyapp.tr

import uz.famillyapp.R

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Location
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import uz.famillyapp.lib.Gps
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.util.UUID

/**
 * A walk or a run (0.11: either), kept going while the phone is in a pocket with the screen off: a
 * foreground service of the "location" kind with its own notification. Distance from location
 * fixes (lib/Gps: Google's fused location, or the phone's own GPS), steps from the step counter.
 * Every fix that counts is kept as a point of the route: the map shows it live, and it goes to the
 * server with the walk or run. The screen (RunActivity) reads the numbers from here.
 */
class RunService : Service() {

    companion object {
        const val ACTION_START = "start"
        const val ACTION_PAUSE = "pause"
        const val ACTION_RESUME = "resume"
        const val ACTION_STOP = "stop"
        const val EXTRA_WHO = "who"
        const val EXTRA_KIND = "kind"
        const val RUN = "run"
        const val WALK = "walk"

        private const val CHANNEL = "run"
        private const val NOTIFICATION = 3

        /** A fix worse than this (metres) is not used: in a city it is often 50 m off. */
        private const val WORST_ACCURACY_M = 25f

        /** Faster than this between two fixes (m/s, 43 km/h) is GPS jumping, not running. */
        private const val FASTEST_MPS = 12f

        /** Longer than this (seconds) between two good fixes: GPS was lost, the steps tell the distance. */
        private const val GAP_S = 20f

        @Volatile
        var running = false
            private set

        /** [WALK] or [RUN]: the one going on, or the last one. */
        @Volatile
        var kind = RUN
            private set

        @Volatile
        var paused = false
            private set

        @Volatile
        var distanceM = 0.0
            private set

        @Volatile
        var steps = 0
            private set

        /** The run's route so far: a new list at every point, so the screen reads it safely. */
        @Volatile
        var route: List<RoutePoint> = emptyList()
            private set

        /** Whether GPS has given a usable fix yet. */
        @Volatile
        var located = false
            private set

        /** The last fix's accuracy in metres (any fix, also one too rough to count); -1 before the first. */
        @Volatile
        var accuracyM = -1f
            private set

        /** When the last fix came (elapsedRealtime); 0 before the first. */
        @Volatile
        var lastFixAt = 0L
            private set

        @Volatile
        private var activeMs = 0L

        @Volatile
        private var resumedAt = 0L

        /** The run that ended last, as sent to the server; the run screen shows it until a new run starts. */
        @Volatile
        var finished: JSONObject? = null
            private set

        /** What the server said about [finished]: null = not sent yet (no internet). */
        @Volatile
        var finishedProblem: String? = null
            private set

        @Volatile
        var finishedSent = false
            private set

        /** When [finished] ended (elapsedRealtime): the run screen shows it for a while only. */
        @Volatile
        var finishedAt = 0L
            private set

        fun seconds(): Int {
            val now = if (running && !paused) SystemClock.elapsedRealtime() - resumedAt else 0L
            return ((activeMs + now) / 1000L).toInt()
        }

        /** False when Android refused to start the service (the reason is in the journal). */
        fun command(context: Context, action: String, who: String = HealthSync.CHILD, kind: String = RUN): Boolean {
            val intent = Intent(context, RunService::class.java).setAction(action).putExtra(EXTRA_WHO, who).putExtra(EXTRA_KIND, kind)
            return try {
                if (action == ACTION_START) context.startForegroundService(intent) else context.startService(intent)
                true
            } catch (e: Exception) {
                uz.famillyapp.child.Journal.add(context, "ERROR", "run service did not start: ${e.javaClass.simpleName}")
                false
            }
        }

        fun canStart(context: Context): Boolean =
            context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

        /** Only the approximate location is allowed (Android 12 and newer let people choose it): too rough for a route. */
        fun onlyApproximate(context: Context): Boolean =
            !canStart(context) && context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

        fun gpsOn(context: Context): Boolean = Gps.switchedOn(context)

        fun title(kind: String): String = if (kind == WALK) tr("Yurish") else tr("Yugurish")
    }

    private val handler = Handler(Looper.getMainLooper())
    private var who = HealthSync.CHILD
    private var startedAt = ""
    private var last: Location? = null

    /** The calmed position of [last], where the line goes on from; the steps counted by then. */
    private var lastPoint: RoutePoint? = null
    private var stepsAtLast = 0
    private var smoother = Smoother(4.0)
    private var lastCounter = -1L
    private var kilometres = 0
    private var tones: ToneGenerator? = null
    private var feed: Gps.Feed? = null

    private val stepCounter = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent) {
            val value = event.values[0].toLong()
            if (lastCounter >= 0 && value >= lastCounter && !paused) steps += (value - lastCounter).toInt()
            lastCounter = value
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
    }

    private val ticker = object : Runnable {
        override fun run() {
            if (!running) return
            notifyNow()
            handler.postDelayed(this, 5_000L)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> start(intent.getStringExtra(EXTRA_WHO) ?: HealthSync.CHILD, intent.getStringExtra(EXTRA_KIND) ?: RUN)
            ACTION_PAUSE -> if (running && !paused) {
                activeMs += SystemClock.elapsedRealtime() - resumedAt
                paused = true
                last = null // the walk back from a break is not part of the run
                notifyNow()
            }
            ACTION_RESUME -> if (running && paused) {
                resumedAt = SystemClock.elapsedRealtime()
                paused = false
                notifyNow()
            }
            ACTION_STOP -> stop()
            // Restarted by Android after it had to stop the app: that run is gone.
            else -> if (!running) stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun start(forWho: String, what: String) {
        if (running) return
        who = forWho
        kind = if (what == WALK) WALK else RUN
        // Android wants the notification within seconds of the start, and refuses a "location"
        // service without the location permission (the run screen asks for it first).
        try {
            startForegroundNow(notification())
        } catch (e: Exception) {
            stopSelf()
            return
        }
        if (!canStart(this)) {
            stopSelfNow()
            return
        }
        running = true
        paused = false
        distanceM = 0.0
        steps = 0
        located = false
        accuracyM = -1f
        lastFixAt = 0L
        activeMs = 0L
        resumedAt = SystemClock.elapsedRealtime()
        startedAt = Instant.now().toString()
        finished = null
        finishedProblem = null
        finishedSent = false
        last = null
        lastPoint = null
        stepsAtLast = 0
        smoother = Smoother(if (kind == WALK) 2.0 else 4.0)
        route = emptyList()
        lastCounter = -1L
        kilometres = 0
        tones = try {
            ToneGenerator(AudioManager.STREAM_NOTIFICATION, 90)
        } catch (e: Exception) {
            null
        }
        val fixes = Gps.Feed(this) { moved(it) }
        feed = fixes
        if (!fixes.start()) {
            running = false
            stopSelfNow()
            return
        }
        if (Steps.allowed(this)) {
            val sensors = getSystemService(SensorManager::class.java)
            sensors?.getDefaultSensor(Sensor.TYPE_STEP_COUNTER)?.let { sensors.registerListener(stepCounter, it, SensorManager.SENSOR_DELAY_NORMAL) }
        }
        handler.post(ticker)
    }

    private fun moved(fix: Location) {
        if (!running) return
        lastFixAt = SystemClock.elapsedRealtime()
        accuracyM = if (fix.hasAccuracy()) fix.accuracy else 0f
        if (paused) return
        if (fix.hasAccuracy() && fix.accuracy > WORST_ACCURACY_M) return
        located = true
        val before = last
        if (before == null) {
            // The first fix, or the first after a pause: where the line (re)starts.
            smoother.reset()
            last = fix
            keep(fix)
            stepsAtLast = steps
            return
        }
        val metres = before.distanceTo(fix)
        val seconds = (fix.time - before.time) / 1000f
        if (seconds <= 0f || metres / seconds > FASTEST_MPS) return
        // Small moves are mostly GPS noise while standing: they add up only once they are real,
        // the rougher the fix the more is needed.
        if (metres < maxOf(3f, accuracyM * 0.4f)) return
        val from = lastPoint
        last = fix
        val point = keep(fix)
        // The distance is measured along the calmed line, not between the raw jumps. Where GPS was
        // lost for a while and the steps say more was walked than the straight line, the steps win.
        val alongLine = if (from == null) metres.toDouble() else Route.metres(from, point)
        val bySteps = Stride.metres(steps - stepsAtLast, kind == WALK, who == HealthSync.CHILD)
        distanceM += if (seconds > GAP_S && bySteps > alongLine * 1.3) bySteps else alongLine
        stepsAtLast = steps
        val km = (distanceM / 1000).toInt()
        if (km > kilometres) {
            kilometres = km
            tones?.startTone(ToneGenerator.TONE_PROP_ACK, 400) // every kilometre, heard from the pocket
        }
    }

    /** The fix through the filter, kept as the route's next point. */
    private fun keep(fix: Location): RoutePoint {
        val calm = smoother.add(fix.latitude, fix.longitude, if (fix.hasAccuracy()) fix.accuracy.toDouble() else 10.0, fix.time)
        val point = RoutePoint(calm[0], calm[1], seconds())
        if (route.size >= Route.MAX_POINTS * 2) route = Route.thin(route, Route.MAX_POINTS)
        route = route + point
        lastPoint = point
        return point
    }

    private fun stop() {
        if (!running) {
            stopSelfNow()
            return
        }
        if (!paused) activeMs += SystemClock.elapsedRealtime() - resumedAt
        running = false
        paused = false
        val body = JSONObject()
            .put("client_id", UUID.randomUUID().toString())
            .put("kind", kind)
            .put("method", "gps")
            .put("date", Steps.day())
            .put("started_at", startedAt)
            .put("seconds", (activeMs / 1000L).toInt())
            .put("distance_m", distanceM.toInt())
            .put("steps", steps)
        val points = JSONArray()
        for (p in Route.thin(route)) points.put(JSONArray().put(p.lat).put(p.lng).put(p.seconds))
        if (points.length() > 0) body.put("route", points)
        finished = body
        finishedAt = SystemClock.elapsedRealtime()
        HealthSync.saveWorkout(this, who, body) { problem ->
            finishedProblem = problem
            finishedSent = problem != null
        }
        stopSelfNow()
    }

    private fun stopSelfNow() {
        handler.removeCallbacks(ticker)
        feed?.stop()
        feed = null
        getSystemService(SensorManager::class.java)?.unregisterListener(stepCounter)
        tones?.release()
        tones = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        handler.removeCallbacks(ticker)
        super.onDestroy()
    }

    private fun notifyNow() {
        getSystemService(NotificationManager::class.java)?.notify(NOTIFICATION, notification())
    }

    private fun notification(): Notification {
        val manager = getSystemService(NotificationManager::class.java)
        manager?.createNotificationChannel(NotificationChannel(CHANNEL, tr("Yurish va yugurish"), NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(
            this,
            3,
            Intent(this, RunActivity::class.java).putExtra(RunActivity.EXTRA_WHO, who).putExtra(RunActivity.EXTRA_KIND, kind).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val line = tr("{0} km · {1}", Format.km(distanceM), Format.clock(seconds())) + if (paused) tr(" · pauza") else ""
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_notify)
            .setContentTitle(title(kind))
            .setContentText(line)
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()
    }

    private fun startForegroundNow(notification: Notification) {
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(NOTIFICATION, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
        } else {
            startForeground(NOTIFICATION, notification)
        }
    }
}

/** Numbers the way Uzbek screens write them. */
object Format {
    /** 1240.0 → "1,24" ("1.24" in English). */
    fun km(metres: Double): String {
        val hundredths = (metres / 10).toInt()
        val point = if (uz.famillyapp.L.lang == uz.famillyapp.L.EN) "." else ","
        return "${hundredths / 100}$point${"%02d".format(hundredths % 100)}"
    }

    /** 511 → "08:31"; an hour or more → "1:02:05". */
    fun clock(seconds: Int): String {
        val s = seconds.coerceAtLeast(0)
        return if (s >= 3600) "${s / 3600}:${"%02d".format(s / 60 % 60)}:${"%02d".format(s % 60)}" else "${"%02d".format(s / 60)}:${"%02d".format(s % 60)}"
    }

    /** Minutes a kilometre: 511 s for 1240 m → "6:52"; "–" before there is a distance. */
    fun pace(seconds: Int, metres: Double): String {
        if (metres < 50) return "–"
        val perKm = (seconds / (metres / 1000)).toInt()
        return "${perKm / 60}:${"%02d".format(perKm % 60)}"
    }

    /** 12430 → "12 430", with a space that never breaks the number over two lines. */
    fun number(value: Int): String {
        val text = value.toString()
        val out = StringBuilder()
        for ((i, c) in text.withIndex()) {
            if (i > 0 && (text.length - i) % 3 == 0) out.append('\u00A0')
            out.append(c)
        }
        return out.toString()
    }
}
