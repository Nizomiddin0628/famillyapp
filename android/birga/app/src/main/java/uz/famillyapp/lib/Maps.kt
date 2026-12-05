package uz.famillyapp.lib

import uz.famillyapp.R
import uz.famillyapp.health.RoutePoint
import uz.famillyapp.health.RouteSurface

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.MotionEvent
import android.view.View
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.GoogleMap
import com.google.android.gms.maps.GoogleMapOptions
import com.google.android.gms.maps.MapView
import com.google.android.gms.maps.model.BitmapDescriptorFactory
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.LatLngBounds
import com.google.android.gms.maps.model.Marker
import com.google.android.gms.maps.model.MarkerOptions
import com.google.android.gms.maps.model.Polyline
import com.google.android.gms.maps.model.PolylineOptions

/**
 * The only file that calls Google's Maps SDK: a run's route on Google's map. Used only when the
 * build has a Maps key (MAPS_API_KEY in android/birga/local.properties, put there with
 * tools/set-maps-key.ps1; it goes into the manifest, never into git). Without one the app draws
 * the route itself (health/RouteView). Checked without the library against checks/libs.
 */
object Maps {
    private const val KEY = "com.google.android.geo.API_KEY"

    fun ready(context: Context): Boolean = try {
        val info = if (Build.VERSION.SDK_INT >= 33) {
            context.packageManager.getApplicationInfo(context.packageName, PackageManager.ApplicationInfoFlags.of(PackageManager.GET_META_DATA.toLong()))
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.getApplicationInfo(context.packageName, PackageManager.GET_META_DATA)
        }
        !info.metaData?.getString(KEY).isNullOrBlank()
    } catch (e: Exception) {
        false
    }

    fun surface(context: Context, lite: Boolean): RouteSurface = GoogleRoute(context, lite)
}

private class GoogleRoute(context: Context, private val lite: Boolean) : RouteSurface {
    private val map: MapView = if (lite) {
        MapView(context, GoogleMapOptions().liteMode(true).mapToolbarEnabled(false))
    } else {
        // The pages scroll: without this a finger moving the map would scroll the page instead.
        object : MapView(context, GoogleMapOptions().liteMode(false).mapToolbarEnabled(false)) {
            override fun dispatchTouchEvent(event: MotionEvent): Boolean {
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> parent?.requestDisallowInterceptTouchEvent(true)
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> parent?.requestDisallowInterceptTouchEvent(false)
                }
                return super.dispatchTouchEvent(event)
            }
        }
    }
    private var google: GoogleMap? = null
    private var wanted: Pair<List<List<RoutePoint>>, Boolean>? = null
    private val density = context.resources.displayMetrics.density
    private val brand = context.getColor(R.color.brand)

    // A live run moves one line and one marker; a finished route is drawn once.
    private var liveLine: Polyline? = null
    private var here: Marker? = null

    override val view: View get() = map

    init {
        map.getMapAsync { ready ->
            google = ready
            ready.getUiSettings().setMapToolbarEnabled(false)
            // A still map opens Google's own Maps app when tapped: here a tap does nothing.
            if (lite) ready.setOnMapClickListener { }
            wanted?.let { draw(ready, it.first, it.second) }
        }
    }

    override fun create(state: Bundle?) = map.onCreate(state)
    override fun resume() = map.onResume()
    override fun pause() = map.onPause()
    override fun destroy() = map.onDestroy()
    override fun lowMemory() = map.onLowMemory()

    override fun show(routes: List<List<RoutePoint>>, live: Boolean) {
        wanted = routes to live
        google?.let { draw(it, routes, live) }
    }

    private fun latLng(p: RoutePoint) = LatLng(p.lat, p.lng)

    private fun draw(g: GoogleMap, routes: List<List<RoutePoint>>, live: Boolean) {
        val lines = routes.filter { it.isNotEmpty() }
        if (lines.isEmpty()) return
        val last = lines.last().last()
        if (live && liveLine != null) {
            liveLine?.setPoints(lines.last().map(::latLng))
            here?.setPosition(latLng(last))
            g.moveCamera(CameraUpdateFactory.newLatLng(latLng(last)))
            return
        }
        g.clear()
        for (route in lines) {
            val line = g.addPolyline(PolylineOptions().addAll(route.map(::latLng)).width(6 * density).color(brand))
            if (live) liveLine = line
        }
        g.addMarker(MarkerOptions().position(latLng(lines.first().first())).icon(BitmapDescriptorFactory.defaultMarker(BitmapDescriptorFactory.HUE_GREEN)))
        val end = g.addMarker(
            MarkerOptions().position(latLng(last))
                .icon(BitmapDescriptorFactory.defaultMarker(if (live) BitmapDescriptorFactory.HUE_AZURE else BitmapDescriptorFactory.HUE_ORANGE)),
        )
        if (live) {
            here = end
            g.moveCamera(CameraUpdateFactory.newLatLngZoom(latLng(last), 16f))
            return
        }
        val all = lines.flatten()
        val box = uz.famillyapp.health.Route.bounds(all) ?: return
        // A route that hardly moved: zoom to the street, not to the doorstep.
        if (box[2] - box[0] < 0.0005 && box[3] - box[1] < 0.0007) {
            g.moveCamera(CameraUpdateFactory.newLatLngZoom(latLng(last), 16f))
            return
        }
        val bounds = LatLngBounds.Builder().include(LatLng(box[0], box[1])).include(LatLng(box[2], box[3])).build()
        val pad = (28 * density).toInt()
        // The size form works before the map is laid out (a card just added to the page).
        val w = if (map.width > 0) map.width else map.context.resources.displayMetrics.widthPixels
        val h = if (map.height > 0) map.height else (220 * density).toInt()
        g.moveCamera(CameraUpdateFactory.newLatLngBounds(bounds, w, h, pad))
    }
}
