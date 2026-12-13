package uz.famillyapp.child

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.location.LocationListener
import android.os.Build
import android.os.Looper
import android.os.Bundle
import android.os.CancellationSignal
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit
import java.util.function.Consumer

/**
 * Where the phone is, from Android's own location service (no Google libraries).
 * Call [current] only from a background thread: it waits for a fix.
 */
object Places {
    /** A fix older than this is not sent: the child may be somewhere else by now. */
    private const val MAX_AGE_MS = 30 * 60_000L

    fun allowed(context: Context): Boolean =
        context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    /** Also while the app is not on screen (Android 10 and newer ask for this separately). */
    fun allowedAlways(context: Context): Boolean =
        allowed(context) && (
            Build.VERSION.SDK_INT < 29 ||
                context.checkSelfPermission(Manifest.permission.ACCESS_BACKGROUND_LOCATION) == PackageManager.PERMISSION_GRANTED
            )

    /** Whether the phone's location switch is on at all. */
    fun switchedOn(context: Context): Boolean = try {
        val manager = context.getSystemService(LocationManager::class.java)
        Build.VERSION.SDK_INT < 28 || manager.isLocationEnabled
    } catch (e: Exception) {
        false
    }

    /**
     * A fresh fix within [timeoutMs], or the newest one the phone already has (taken for any app)
     * if it is not older than half an hour. null when there is none or location is not allowed.
     */
    @SuppressLint("MissingPermission")
    fun current(context: Context, timeoutMs: Long): Location? {
        if (!allowed(context)) return null
        val manager = context.getSystemService(LocationManager::class.java) ?: return null
        val providers = ArrayList<String>()
        if (Build.VERSION.SDK_INT >= 31) providers.add(LocationManager.FUSED_PROVIDER)
        providers.add(LocationManager.NETWORK_PROVIDER)
        providers.add(LocationManager.GPS_PROVIDER)
        val enabled = providers.filter {
            try {
                manager.isProviderEnabled(it)
            } catch (e: Exception) {
                false
            }
        }
        var fresh: Location? = null
        if (Build.VERSION.SDK_INT >= 30 && enabled.isNotEmpty()) {
            val latch = CountDownLatch(1)
            val cancel = CancellationSignal()
            try {
                manager.getCurrentLocation(enabled.first(), cancel, Executor { it.run() }, Consumer { location ->
                    fresh = location
                    latch.countDown()
                })
                if (!latch.await(timeoutMs, TimeUnit.MILLISECONDS)) cancel.cancel()
            } catch (e: Exception) {
                cancel.cancel()
            }
        }
        val found = fresh
        if (found != null) return found
        val known = (enabled + LocationManager.PASSIVE_PROVIDER).mapNotNull {
            try {
                manager.getLastKnownLocation(it)
            } catch (e: Exception) {
                null
            }
        }.maxByOrNull { it.time } ?: return null
        return if (System.currentTimeMillis() - known.time <= MAX_AGE_MS) known else null
    }

    /** A moving phone tells its place about this often, and only after it has gone this far. */
    private const val MOVE_EVERY_MS = 60_000L
    private const val MOVE_METRES = 40f

    /**
     * The phone's place whenever it has moved: about once a minute on the way, nothing while it
     * lies still (so the battery is spared where the child spends the day). Until 0.12.1 the
     * parents had one place every 10 minutes, and a child on the way to school was a dot two
     * streets behind. Android's own location service again: its fused provider from Android 12,
     * the network (Wi-Fi and mobile masts) before that, and any fix another app has just taken.
     * The 10-minute alarm stays for a phone that lies still or does not give these.
     */
    class Watch(context: Context, private val onMove: (Location) -> Unit) {
        private val context = context.applicationContext
        private var manager: LocationManager? = null
        private val listener = object : LocationListener {
            override fun onLocationChanged(location: Location) = onMove(location)
            // Before Android 11 these are not optional: a phone turning location off would crash the app.
            override fun onProviderEnabled(provider: String) {}
            override fun onProviderDisabled(provider: String) {}
            @Deprecated("Called by Android 10 and older only.")
            override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
        }

        val running: Boolean get() = manager != null

        /** False when location is not allowed "all the time" or the phone has no provider for it. */
        @SuppressLint("MissingPermission")
        fun start(): Boolean {
            stop()
            if (!allowedAlways(context)) return false
            val phone = context.getSystemService(LocationManager::class.java) ?: return false
            val wanted = ArrayList<String>()
            if (Build.VERSION.SDK_INT >= 31) wanted.add(LocationManager.FUSED_PROVIDER)
            wanted.add(LocationManager.NETWORK_PROVIDER)
            var started = false
            try {
                val main = wanted.firstOrNull {
                    try {
                        phone.isProviderEnabled(it)
                    } catch (e: Exception) {
                        false
                    }
                }
                if (main != null) {
                    phone.requestLocationUpdates(main, MOVE_EVERY_MS, MOVE_METRES, listener, Looper.getMainLooper())
                    started = true
                }
                // Free of charge: fixes other apps ask for (a map, a taxi app).
                phone.requestLocationUpdates(LocationManager.PASSIVE_PROVIDER, MOVE_EVERY_MS, MOVE_METRES, listener, Looper.getMainLooper())
                started = true
            } catch (e: SecurityException) {
                return false
            } catch (e: Exception) {
                // A phone without that provider.
            }
            if (started) manager = phone
            return started
        }

        fun stop() {
            try {
                manager?.removeUpdates(listener)
            } catch (e: Exception) {
                // Never started.
            }
            manager = null
        }
    }
}
