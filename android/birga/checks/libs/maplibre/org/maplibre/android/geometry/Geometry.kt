// Stand-in for org.maplibre.gl:android-sdk-opengl 13.0.2 (see checks/libs/README.md): the library's
// own Kotlin classes LatLng and LatLngBounds. Not part of the app.
package org.maplibre.android.geometry

class LatLng(latitude: Double, longitude: Double) {
    var latitude = latitude
    var longitude = longitude
}

class LatLngBounds {
    class Builder {
        fun include(latLng: LatLng): Builder = this
        fun build(): LatLngBounds = LatLngBounds()
    }
}
