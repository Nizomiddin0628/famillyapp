// Stand-in for com.google.android.gms:play-services-maps, its model package (see README.md). Not part of the app.
package com.google.android.gms.maps.model

class LatLng(val latitude: Double, val longitude: Double)

class LatLngBounds private constructor() {
    class Builder {
        fun include(point: LatLng): Builder = this
        fun build(): LatLngBounds = LatLngBounds()
    }
}

class BitmapDescriptor private constructor()

object BitmapDescriptorFactory {
    const val HUE_GREEN = 120.0f
    const val HUE_AZURE = 210.0f
    const val HUE_ORANGE = 30.0f

    fun defaultMarker(hue: Float): BitmapDescriptor = throw UnsupportedOperationException("stand-in")
}

class MarkerOptions {
    fun position(latLng: LatLng): MarkerOptions = this
    fun icon(icon: BitmapDescriptor?): MarkerOptions = this
}

class Marker private constructor() {
    fun setPosition(latLng: LatLng) {}
}

class PolylineOptions {
    fun addAll(points: Iterable<LatLng>): PolylineOptions = this
    fun width(width: Float): PolylineOptions = this
    fun color(color: Int): PolylineOptions = this
}

class Polyline private constructor() {
    fun setPoints(points: List<LatLng>) {}
}
