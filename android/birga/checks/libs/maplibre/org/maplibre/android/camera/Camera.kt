// Stand-in for org.maplibre.gl:android-sdk-opengl 13.0.2 (see checks/libs/README.md): the library's
// own Kotlin classes CameraUpdate, CameraUpdateFactory and CameraPosition. Not part of the app.
package org.maplibre.android.camera

import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap

interface CameraUpdate {
    fun getCameraPosition(maplibreMap: MapLibreMap): CameraPosition?
}

class CameraPosition(val target: LatLng?, val zoom: Double)

object CameraUpdateFactory {
    @JvmStatic
    fun newLatLng(latLng: LatLng): CameraUpdate = TODO()

    @JvmStatic
    fun newLatLngBounds(bounds: LatLngBounds, padding: Int): CameraUpdate = TODO()

    @JvmStatic
    fun newLatLngZoom(latLng: LatLng, zoom: Double): CameraUpdate = TODO()
}
