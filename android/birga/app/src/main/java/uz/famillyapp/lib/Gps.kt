package uz.famillyapp.lib

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.IntentSender
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Looper
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.android.gms.common.api.ResolvableApiException
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.LocationSettingsRequest
import com.google.android.gms.location.Priority

/**
 * The only file that calls Google's location library (play-services-location, 0.11): where the
 * phone is during a walk or a run, and Android's own "turn on location" window. Google's fused
 * location finds the first fix in seconds (GPS helped by Wi-Fi and the mobile network), where GPS
 * alone may search for minutes between buildings. A phone without Google Play services (some
 * Huawei) uses the phone's own LocationManager: GPS, and the network until GPS answers.
 * Checked without the library against checks/libs.
 */
object Gps {
    private const val EVERY_MS = 2_000L

    /** Google Play services are on the phone and work. */
    fun google(context: Context): Boolean = try {
        GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(context) == ConnectionResult.SUCCESS
    } catch (e: Throwable) {
        false
    }

    /** The phone's location switch, with GPS. */
    fun switchedOn(context: Context): Boolean = try {
        context.getSystemService(LocationManager::class.java)?.isProviderEnabled(LocationManager.GPS_PROVIDER) == true
    } catch (e: Exception) {
        false
    }

    private fun request(): LocationRequest = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, EVERY_MS)
        .setMinUpdateIntervalMillis(1_000L)
        .setWaitForAccurateLocation(false)
        .build()

    enum class Switch {
        /** Location is on: go ahead. */
        ON,

        /** Android's window asking to turn it on is on screen; its answer comes to onActivityResult. */
        ASKED,

        /** No such window on this phone: the location settings page has to be opened. */
        SETTINGS,
    }

    /**
     * Makes sure location is on. With Google Play services, Android's own window asks to turn it
     * on (one tap, "OK"), its answer arriving at [activity]'s onActivityResult with [requestCode].
     */
    fun switchOn(activity: Activity, requestCode: Int, then: (Switch) -> Unit) {
        val fallback = { if (switchedOn(activity)) Switch.ON else Switch.SETTINGS }
        if (!google(activity)) {
            then(fallback())
            return
        }
        val settings = LocationSettingsRequest.Builder().addLocationRequest(request()).setAlwaysShow(true).build()
        try {
            LocationServices.getSettingsClient(activity).checkLocationSettings(settings)
                .addOnSuccessListener { then(Switch.ON) }
                .addOnFailureListener { problem ->
                    if (problem is ResolvableApiException && !activity.isFinishing) {
                        try {
                            problem.startResolutionForResult(activity, requestCode)
                            then(Switch.ASKED)
                        } catch (e: IntentSender.SendIntentException) {
                            then(fallback())
                        }
                    } else {
                        // Not something a window can fix (flight mode, say): GPS may still work.
                        then(fallback())
                    }
                }
        } catch (e: Exception) {
            then(fallback())
        }
    }

    /**
     * Fixes about every 2 seconds, on the main thread, from [start] to [stop]. Every fix is
     * passed on with its accuracy: the caller decides which ones count.
     */
    class Feed(context: Context, private val onFix: (Location) -> Unit) {
        private val context = context.applicationContext
        private var fused: FusedLocationProviderClient? = null
        private var manager: LocationManager? = null

        private val callback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                for (fix in result.locations) onFix(fix)
            }
        }

        private val listener = object : LocationListener {
            override fun onLocationChanged(location: Location) = onFix(location)

            // Before Android 11 these are not optional: a phone turning GPS off would crash the app.
            override fun onProviderEnabled(provider: String) {}

            override fun onProviderDisabled(provider: String) {}

            @Deprecated("Called by Android 10 and older only.")
            override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
        }

        /** False when location is not allowed. */
        @SuppressLint("MissingPermission")
        fun start(): Boolean {
            stop()
            if (google(context)) {
                try {
                    val client = LocationServices.getFusedLocationProviderClient(context)
                    client.requestLocationUpdates(request(), callback, Looper.getMainLooper())
                    fused = client
                    return true
                } catch (e: SecurityException) {
                    return false
                } catch (e: Exception) {
                    // Google Play services too old or broken: the phone's own GPS below.
                }
            }
            val phone = context.getSystemService(LocationManager::class.java) ?: return false
            var started = false
            for (provider in listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)) {
                try {
                    if (phone.isProviderEnabled(provider)) {
                        phone.requestLocationUpdates(provider, EVERY_MS, 0f, listener, Looper.getMainLooper())
                        started = true
                    }
                } catch (e: SecurityException) {
                    return false
                } catch (e: Exception) {
                    // A phone without that provider.
                }
            }
            manager = phone
            return started
        }

        fun stop() {
            try {
                fused?.removeLocationUpdates(callback)
            } catch (e: Exception) {
                // Never started.
            }
            fused = null
            try {
                manager?.removeUpdates(listener)
            } catch (e: Exception) {
                // Never started.
            }
            manager = null
        }
    }
}
