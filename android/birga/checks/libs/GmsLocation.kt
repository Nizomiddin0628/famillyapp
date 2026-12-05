// Stand-in for com.google.android.gms:play-services-location (see README.md). Not part of the app.
package com.google.android.gms.location

import android.app.Activity
import android.content.Context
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

object LocationServices {
    @JvmStatic
    fun getFusedLocationProviderClient(context: Context): FusedLocationProviderClient = throw UnsupportedOperationException()

    @JvmStatic
    fun getSettingsClient(activity: Activity): SettingsClient = throw UnsupportedOperationException()
}
