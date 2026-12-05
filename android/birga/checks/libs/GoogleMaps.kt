// Stand-in for com.google.android.gms:play-services-maps (see README.md). Not part of the app.
package com.google.android.gms.maps

import android.content.Context
import android.os.Bundle
import android.widget.FrameLayout
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.LatLngBounds
import com.google.android.gms.maps.model.Marker
import com.google.android.gms.maps.model.MarkerOptions
import com.google.android.gms.maps.model.Polyline
import com.google.android.gms.maps.model.PolylineOptions

class GoogleMapOptions {
    fun liteMode(enabled: Boolean): GoogleMapOptions = this
    fun mapToolbarEnabled(enabled: Boolean): GoogleMapOptions = this
}

fun interface OnMapReadyCallback {
    fun onMapReady(googleMap: GoogleMap)
}

open class MapView(context: Context, options: GoogleMapOptions?) : FrameLayout(context) {
    fun getMapAsync(callback: OnMapReadyCallback) {}
    fun onCreate(savedInstanceState: Bundle?) {}
    fun onStart() {}
    fun onResume() {}
    fun onPause() {}
    fun onStop() {}
    fun onDestroy() {}
    fun onLowMemory() {}
    fun onSaveInstanceState(outState: Bundle) {}
}

class UiSettings private constructor() {
    fun setMapToolbarEnabled(enabled: Boolean) {}
}

class CameraUpdate private constructor()

object CameraUpdateFactory {
    fun newLatLng(latLng: LatLng): CameraUpdate = throw UnsupportedOperationException("stand-in")
    fun newLatLngZoom(latLng: LatLng, zoom: Float): CameraUpdate = throw UnsupportedOperationException("stand-in")
    fun newLatLngBounds(bounds: LatLngBounds, padding: Int): CameraUpdate = throw UnsupportedOperationException("stand-in")
    fun newLatLngBounds(bounds: LatLngBounds, width: Int, height: Int, padding: Int): CameraUpdate = throw UnsupportedOperationException("stand-in")
}

class GoogleMap private constructor() {
    fun getUiSettings(): UiSettings = throw UnsupportedOperationException("stand-in")
    fun clear() {}
    fun addPolyline(options: PolylineOptions): Polyline = throw UnsupportedOperationException("stand-in")
    fun addMarker(options: MarkerOptions): Marker? = null
    fun moveCamera(update: CameraUpdate) {}
    fun setOnMapClickListener(listener: OnMapClickListener?) {}

    fun interface OnMapClickListener {
        fun onMapClick(point: LatLng)
    }
}
