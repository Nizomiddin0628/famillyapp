// Stand-in for com.google.android.gms:play-services-location (see README.md). Not part of the app.
package com.google.android.gms.location

import android.app.Activity
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.location.Location
import android.os.Looper
import com.google.android.gms.tasks.Task

object Priority {
    const val PRIORITY_HIGH_ACCURACY = 100
}

class LocationRequest private constructor() {
    class Builder(priority: Int, intervalMillis: Long) {
        fun setMinUpdateIntervalMillis(minUpdateIntervalMillis: Long): Builder = this
        fun setWaitForAccurateLocation(waitForAccurateLocation: Boolean): Builder = this
        fun build(): LocationRequest = LocationRequest()
    }
}

class LocationResult private constructor() {
    val locations: List<Location> = emptyList()
}

abstract class LocationCallback {
    open fun onLocationResult(result: LocationResult) {}
}

interface FusedLocationProviderClient {
    fun requestLocationUpdates(request: LocationRequest, callback: LocationCallback, looper: Looper): Task<Void>
    fun removeLocationUpdates(callback: LocationCallback): Task<Void>
}

class LocationSettingsRequest private constructor() {
    class Builder {
        fun addLocationRequest(request: LocationRequest): Builder = this
        fun setAlwaysShow(show: Boolean): Builder = this
        fun build(): LocationSettingsRequest = LocationSettingsRequest()
    }
}

class LocationSettingsResponse private constructor()

interface SettingsClient {
    fun checkLocationSettings(request: LocationSettingsRequest): Task<LocationSettingsResponse>
}

interface Geofence {
    val requestId: String

    class Builder {
        fun setRequestId(requestId: String): Builder = this
        fun setCircularRegion(latitude: Double, longitude: Double, radius: Float): Builder = this
        fun setExpirationDuration(durationMillis: Long): Builder = this
        fun setTransitionTypes(transitionTypes: Int): Builder = this
        fun setNotificationResponsiveness(notificationResponsivenessMs: Int): Builder = this
        fun build(): Geofence = throw UnsupportedOperationException()
    }

    companion object {
        const val GEOFENCE_TRANSITION_ENTER = 1
        const val GEOFENCE_TRANSITION_EXIT = 2
        const val NEVER_EXPIRE = -1L
    }
}

class GeofencingRequest private constructor() {
    class Builder {
        fun setInitialTrigger(initialTrigger: Int): Builder = this
        fun addGeofences(geofences: List<Geofence>): Builder = this
        fun build(): GeofencingRequest = GeofencingRequest()
    }
}

interface GeofencingClient {
    fun addGeofences(request: GeofencingRequest, pendingIntent: PendingIntent): Task<Void>
    fun removeGeofences(pendingIntent: PendingIntent): Task<Void>
}

class GeofencingEvent private constructor() {
    fun hasError(): Boolean = false
    val errorCode: Int = 0
    val geofenceTransition: Int = -1
    val triggeringGeofences: List<Geofence>? = null
    val triggeringLocation: Location? = null

    companion object {
        @JvmStatic
        fun fromIntent(intent: Intent): GeofencingEvent? = null
    }
}

object LocationServices {
    @JvmStatic
    fun getFusedLocationProviderClient(context: Context): FusedLocationProviderClient = throw UnsupportedOperationException()

    @JvmStatic
    fun getGeofencingClient(context: Context): GeofencingClient = throw UnsupportedOperationException()

    @JvmStatic
    fun getSettingsClient(activity: Activity): SettingsClient = throw UnsupportedOperationException()
}
