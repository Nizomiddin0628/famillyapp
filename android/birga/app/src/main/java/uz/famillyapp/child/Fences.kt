package uz.famillyapp.child

import android.Manifest
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofencingEvent
import com.google.android.gms.location.GeofencingRequest
import com.google.android.gms.location.LocationServices
import org.json.JSONArray
import uz.famillyapp.lib.Gps

/**
 * Xavfsiz zonalar on the child's phone: the family's places are handed to Android (Google's
 * geofencing), which watches their edges itself, with the location the phone keeps anyway and
 * almost no battery. When the child comes into a place or goes out of it, Android wakes this app
 * ([FenceReceiver]) and the place goes to the server at once; the server decides who came or left
 * and tells the adults. Without this the news could be up to 10 minutes late (the place is taken
 * every 10 minutes). A phone without Google Play services, or without location "all the time",
 * keeps the 10-minute way.
 *
 * Two edges per place: coming in at its radius, going out a little farther (exit_m from the
 * server, the same margin as the server's), so the phone wakes where the server decides.
 */
object Fences {
    /** Android wakes the app about this soon after an edge is crossed (lower costs more battery). */
    private const val RESPONSIVENESS_MS = 60_000

    private fun intent(context: Context): PendingIntent {
        // Android fills in the event, so the PendingIntent must be mutable from Android 12.
        val mutable = if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
        return PendingIntent.getBroadcast(
            context, 0, Intent(context, FenceReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or mutable,
        )
    }

    private fun allowed(context: Context): Boolean =
        context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED &&
            Places.allowedAlways(context) && Gps.google(context)

    /**
     * The places from device/zones/ ([zones]: id, latitude, longitude, radius_m, exit_m). The old
     * ones are replaced. Returns false when this phone cannot watch them (then nothing changes).
     */
    @SuppressLint("MissingPermission")
    fun apply(context: Context, zones: JSONArray): Boolean {
        val app = context.applicationContext
        if (!allowed(app)) return false
        return try {
            val client = LocationServices.getGeofencingClient(app)
            val pending = intent(app)
            val fences = ArrayList<Geofence>()
            for (i in 0 until minOf(zones.length(), 40)) {
                val zone = zones.optJSONObject(i) ?: continue
                val id = zone.optString("id")
                val lat = zone.optDouble("latitude")
                val lng = zone.optDouble("longitude")
                fences.add(fence("in:$id", lat, lng, zone.optInt("radius_m", 200), Geofence.GEOFENCE_TRANSITION_ENTER))
                fences.add(fence("out:$id", lat, lng, zone.optInt("exit_m", 260), Geofence.GEOFENCE_TRANSITION_EXIT))
            }
            client.removeGeofences(pending).addOnCompleteListener {
                if (fences.isEmpty()) return@addOnCompleteListener
                // No first event for where the phone already is: the 10-minute place says that.
                val request = GeofencingRequest.Builder().setInitialTrigger(0).addGeofences(fences).build()
                try {
                    client.addGeofences(request, pending)
                        .addOnSuccessListener { Journal.add(app, "PLACE", "watching ${fences.size / 2} zones") }
                        .addOnFailureListener { e -> Journal.add(app, "ERROR", "zones not watched: ${e.javaClass.simpleName}") }
                } catch (e: SecurityException) {
                    Journal.add(app, "ERROR", "zones not watched: no permission")
                }
            }
            true
        } catch (e: Exception) {
            Journal.add(app, "ERROR", "zones not watched: ${e.javaClass.simpleName}")
            false
        }
    }

    private fun fence(id: String, lat: Double, lng: Double, radius: Int, transition: Int): Geofence =
        Geofence.Builder()
            .setRequestId(id)
            .setCircularRegion(lat, lng, radius.coerceIn(50, 6000).toFloat())
            .setExpirationDuration(Geofence.NEVER_EXPIRE)
            .setTransitionTypes(transition)
            .setNotificationResponsiveness(RESPONSIVENESS_MS)
            .build()

    /** The phone left the family (Sync.unpair): Android stops watching the places. */
    fun clear(context: Context) {
        val app = context.applicationContext
        if (!Gps.google(app)) return
        try {
            LocationServices.getGeofencingClient(app).removeGeofences(intent(app))
        } catch (e: Exception) {
            // Never watched.
        }
    }
}

/** Android says the phone crossed a place's edge: its place goes to the server now (Sync.fenced). */
class FenceReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val event = GeofencingEvent.fromIntent(intent) ?: return
        if (event.hasError()) {
            Journal.add(context, "ERROR", "zone event error ${event.errorCode}")
            return
        }
        val crossed = event.triggeringGeofences?.joinToString(",") { it.requestId }.orEmpty()
        Journal.add(context, "PLACE", "zone edge $crossed")
        val pending = goAsync()
        Sync.fenced(context, event.triggeringLocation) { pending.finish() }
    }
}
