package uz.famillyapp.lib

import uz.famillyapp.L
import uz.famillyapp.R
import uz.famillyapp.health.Route
import uz.famillyapp.health.RoutePoint
import uz.famillyapp.health.RouteSurface
import uz.famillyapp.health.RouteView

import android.content.Context
import android.os.Bundle
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import org.json.JSONArray
import org.json.JSONObject
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapLibreMapOptions
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.FillLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
import kotlin.math.cos
import kotlin.math.sin

/**
 * The only file that calls the map library (0.12.1): MapLibre (org.maplibre.gl:android-sdk-opengl
 * 13.0.2) showing OpenFreeMap's map of OpenStreetMap: streets, houses, parks and place names, as
 * in Google or Yandex maps, free, with no key, no sign-up and no limit on use. Place names come in
 * the app's language where the map has it. Tiles seen once stay in the library's cache, so a known
 * area shows without internet too; when the map cannot load at all, the app draws the route itself
 * (health/RouteView) in its place. Checked without the library against checks/libs/maplibre.
 */
object Maps {
    const val STYLE = "https://tiles.openfreemap.org/styles/liberty"

    @Volatile
    private var started = false

    /** False only if the library cannot start on this phone (then the route is drawn by the app). */
    fun ready(context: Context): Boolean = try {
        if (!started) {
            MapLibre.getInstance(context.applicationContext)
            started = true
        }
        true
    } catch (e: Throwable) {
        false
    }

    /** A map, or null when the library cannot make one here (its machine code failed to load). */
    fun surface(context: Context, lite: Boolean): RouteSurface? = try {
        LibreRoute(context, lite)
    } catch (e: Throwable) {
        null
    }
}

/** Where a map with nothing to show yet looks: Tashkent. */
private val HOME = LatLng(41.3111, 69.2797)

private class LibreRoute(private val context: Context, private val lite: Boolean) : RouteSurface {
    private val density = context.resources.displayMetrics.density
    private val map = MapView(
        context,
        MapLibreMapOptions.createFromAttributes(context)
            // Drawn in the page like any view: rounded corners and scrolling pages work.
            .textureMode(true)
            .foregroundLoadColor(context.getColor(R.color.map_ground))
            .logoEnabled(false)
            .attributionEnabled(false)
            .compassEnabled(false)
            .rotateGesturesEnabled(false)
            .tiltGesturesEnabled(false),
    )
    private val drawn = RouteView(context).apply { visibility = View.GONE }

    // A still map (cards, lists) lets the tap through to the card; a moving one keeps the finger
    // from scrolling the page while it pans the map.
    private val frame = object : FrameLayout(context) {
        override fun onInterceptTouchEvent(event: MotionEvent): Boolean = lite

        override fun dispatchTouchEvent(event: MotionEvent): Boolean {
            if (!lite) {
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> parent?.requestDisallowInterceptTouchEvent(true)
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> parent?.requestDisallowInterceptTouchEvent(false)
                }
            }
            return super.dispatchTouchEvent(event)
        }
    }

    private var libre: MapLibreMap? = null
    private var style: Style? = null
    private var failed = false
    private var started = false
    private var resumed = false
    private var destroyed = false

    // What the screen asked for, kept until the style is there (and drawn again after a redraw).
    private var routes: List<List<RoutePoint>> = emptyList()
    private var live = false
    private var spot: RoutePoint? = null
    private var spotAccuracy = 0.0
    private var marked: List<RoutePoint> = emptyList()
    private var followed = false
    private var placed = false

    override val view: View get() = frame

    init {
        frame.addView(map, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        frame.addView(drawn, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        // OpenStreetMap's data is free on one condition: its name stays on the map.
        val credit = TextView(context).apply {
            text = "© OpenStreetMap"
            textSize = 10f
            setTextColor(context.getColor(R.color.text_second))
            setBackgroundColor(0xB3FFFFFF.toInt())
            setPadding((5 * density).toInt(), (1 * density).toInt(), (5 * density).toInt(), (1 * density).toInt())
        }
        frame.addView(credit, FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.END))
        map.addOnDidFailLoadingMapListener { fallBack() }
        map.getMapAsync { ready ->
            if (destroyed) return@getMapAsync
            libre = ready
            val ui = ready.uiSettings
            ui.setAllGesturesEnabled(!lite)
            ui.setRotateGesturesEnabled(false)
            ui.setTiltGesturesEnabled(false)
            ui.setLogoEnabled(false)
            ui.setAttributionEnabled(false)
            ui.setCompassEnabled(false)
            ready.moveCamera(CameraUpdateFactory.newLatLngZoom(HOME, 11.0))
            ready.setStyle(Style.Builder().fromUri(Maps.STYLE)) { loaded ->
                if (destroyed) return@setStyle
                try {
                    labels(loaded)
                    layers(loaded)
                    style = loaded
                    draw(camera = true)
                } catch (e: Exception) {
                    fallBack()
                }
            }
        }
    }

    // --- The screen's life, passed on to the map ------------------------------------------------

    override fun create(state: Bundle?) = map.onCreate(state)

    override fun resume() {
        if (destroyed) return
        if (!started) {
            map.onStart()
            started = true
        }
        if (!resumed) {
            map.onResume()
            resumed = true
        }
    }

    override fun pause() {
        if (resumed) {
            map.onPause()
            resumed = false
        }
        if (started) {
            map.onStop()
            started = false
        }
    }

    override fun destroy() {
        if (destroyed) return
        pause()
        destroyed = true
        map.onDestroy()
    }

    override fun lowMemory() = map.onLowMemory()

    // --- What the screens show -----------------------------------------------------------------

    override fun show(routes: List<List<RoutePoint>>, live: Boolean) {
        this.routes = routes.filter { it.isNotEmpty() }
        this.live = live
        spot = null
        if (failed) drawn.show(this.routes, live) else draw(camera = true)
    }

    override fun place(point: RoutePoint, accuracyM: Double) {
        spot = point
        spotAccuracy = accuracyM
        routes = emptyList()
        live = false
        if (failed) drawn.show(listOf(listOf(point)), false) else draw(camera = true)
    }

    override fun marks(points: List<RoutePoint>) {
        marked = points
        if (!failed) draw(camera = false)
    }

    override fun focus(point: RoutePoint) {
        libre?.animateCamera(CameraUpdateFactory.newLatLngZoom(LatLng(point.lat, point.lng), 17.0), 600)
    }

    override fun center(): RoutePoint? {
        if (failed) return null
        val target = libre?.cameraPosition?.target ?: return null
        return RoutePoint(target.latitude, target.longitude, 0)
    }

    /** The map could not load (no internet the first time, a blocked server): the drawn route instead. */
    private fun fallBack() {
        if (failed || destroyed) return
        failed = true
        map.visibility = View.GONE
        drawn.visibility = View.VISIBLE
        val point = spot
        drawn.show(if (point != null) listOf(listOf(point)) else routes, live)
    }

    // --- Inside the map ------------------------------------------------------------------------

    /** Place and street names in the app's language where the map has one, else the local name. */
    private fun labels(loaded: Style) {
        val name = when (L.lang) {
            L.RU -> Expression.coalesce(Expression.get("name:ru"), Expression.get("name"))
            L.EN -> Expression.coalesce(Expression.get("name:en"), Expression.get("name_en"), Expression.get("name:latin"), Expression.get("name"))
            else -> Expression.coalesce(Expression.get("name:uz"), Expression.get("name:latin"), Expression.get("name"))
        }
        for (layer in loaded.layers) {
            if (layer !is SymbolLayer) continue
            try {
                // Road numbers (shields) stay as they are: only the layers that show a name change.
                val now = layer.textField.expression?.toString() ?: continue
                if ("name" in now) layer.setProperties(PropertyFactory.textField(name))
            } catch (e: Exception) {
                // One odd layer keeps its own labels; the others still change.
            }
        }
    }

    private fun layers(loaded: Style) {
        val empty = collection(JSONArray())
        for (id in listOf(AREA, ROUTE, MARKS, START, END)) loaded.addSource(GeoJsonSource(id, empty))
        loaded.addLayer(
            FillLayer(AREA, AREA).withProperties(
                PropertyFactory.fillColor(context.getColor(R.color.brand)),
                PropertyFactory.fillOpacity(0.15f),
                PropertyFactory.fillOutlineColor(context.getColor(R.color.brand)),
            ),
        )
        // A white edge under the line keeps it readable over streets of any colour.
        loaded.addLayer(
            LineLayer("$ROUTE-edge", ROUTE).withProperties(
                PropertyFactory.lineColor(0xFFFFFFFF.toInt()),
                PropertyFactory.lineWidth(8f),
                PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
                PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
            ),
        )
        loaded.addLayer(
            LineLayer(ROUTE, ROUTE).withProperties(
                PropertyFactory.lineColor(context.getColor(R.color.brand)),
                PropertyFactory.lineWidth(5f),
                PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
                PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
            ),
        )
        loaded.addLayer(dot(MARKS, R.color.danger, 7f))
        loaded.addLayer(dot(START, R.color.teal, 7f))
        loaded.addLayer(dot(END, R.color.saffron, 8f))
    }

    private fun dot(id: String, color: Int, radius: Float) = CircleLayer(id, id).withProperties(
        PropertyFactory.circleColor(context.getColor(color)),
        PropertyFactory.circleRadius(radius),
        PropertyFactory.circleStrokeColor(0xFFFFFFFF.toInt()),
        PropertyFactory.circleStrokeWidth(3f),
    )

    private fun draw(camera: Boolean) {
        val loaded = style ?: return
        val map = libre ?: return
        val point = spot
        val lines = routes.filter { it.size >= 2 }
        source(loaded, ROUTE, collection(JSONArray().apply { lines.forEach { put(feature(lineString(it))) } }))
        source(loaded, MARKS, collection(JSONArray().apply { marked.forEach { put(feature(pointOf(it))) } }))
        val first = point ?: routes.firstOrNull()?.firstOrNull()
        val last = point ?: routes.lastOrNull()?.lastOrNull()
        source(loaded, START, collection(JSONArray().apply { if (point == null && first != null && routes.flatten().size > 1) put(feature(pointOf(first))) }))
        source(loaded, END, collection(JSONArray().apply { if (last != null) put(feature(pointOf(last))) }))
        source(loaded, AREA, collection(JSONArray().apply { if (point != null && spotAccuracy > 0) put(feature(circle(point, spotAccuracy))) }))
        recolourEnd(loaded)
        if (last == null) return
        when {
            // A place: the first one brings it close; a newer one (the phone moved) is followed.
            point != null -> if (!placed) {
                placed = true
                map.moveCamera(CameraUpdateFactory.newLatLngZoom(LatLng(point.lat, point.lng), zoomFor(spotAccuracy)))
            } else if (camera) {
                map.animateCamera(CameraUpdateFactory.newLatLng(LatLng(point.lat, point.lng)), 500)
            }
            // A live walk or run: the first point brings the street close, then the map follows
            // (the zoom the person chose stays).
            live -> if (!followed) {
                followed = true
                map.moveCamera(CameraUpdateFactory.newLatLngZoom(LatLng(last.lat, last.lng), 16.0))
            } else {
                map.animateCamera(CameraUpdateFactory.newLatLng(LatLng(last.lat, last.lng)), 500)
            }
            camera -> frameAll(map, last)
        }
    }

    /** "You are here" in a live run and a single place in the brand colour; a route's end in saffron. */
    private fun recolourEnd(loaded: Style) {
        val here = live || spot != null
        loaded.getLayer(END)?.setProperties(
            PropertyFactory.circleColor(context.getColor(if (here) R.color.brand else R.color.saffron)),
            PropertyFactory.circleRadius(if (here) 9f else 8f),
        )
    }

    /** The whole of a finished route (or a day's) in view; a route that hardly moved: the street. */
    private fun frameAll(map: MapLibreMap, last: RoutePoint) {
        val all = routes.flatten() + marked
        val box = Route.bounds(all)
        if (box == null || (box[2] - box[0] < 0.0005 && box[3] - box[1] < 0.0007)) {
            map.moveCamera(CameraUpdateFactory.newLatLngZoom(LatLng(last.lat, last.lng), 16.0))
            return
        }
        val bounds = LatLngBounds.Builder().include(LatLng(box[0], box[1])).include(LatLng(box[2], box[3])).build()
        val pad = (28 * density).toInt()
        // The bounds need the map's size: a card just added to the page is not laid out yet.
        if (this.map.width > 0 && this.map.height > 0) {
            map.moveCamera(CameraUpdateFactory.newLatLngBounds(bounds, pad))
        } else {
            this.map.post { if (!destroyed) map.moveCamera(CameraUpdateFactory.newLatLngBounds(bounds, pad)) }
        }
    }

    /** How close to look at a place: nearer when the phone knew it well. */
    private fun zoomFor(accuracyM: Double): Double = when {
        accuracyM <= 0 -> 16.0
        accuracyM <= 60 -> 16.5
        accuracyM <= 250 -> 15.0
        accuracyM <= 1000 -> 13.5
        else -> 12.0
    }

    private fun source(loaded: Style, id: String, json: String) {
        (loaded.getSourceAs<GeoJsonSource>(id))?.setGeoJson(json)
    }

    companion object {
        private const val AREA = "birga-area"
        private const val ROUTE = "birga-route"
        private const val MARKS = "birga-marks"
        private const val START = "birga-start"
        private const val END = "birga-end"

        private fun position(p: RoutePoint) = JSONArray().put(p.lng).put(p.lat)

        private fun pointOf(p: RoutePoint) = JSONObject().put("type", "Point").put("coordinates", position(p))

        private fun lineString(points: List<RoutePoint>) =
            JSONObject().put("type", "LineString").put("coordinates", JSONArray().apply { points.forEach { put(position(it)) } })

        /** How far off the phone may be: a ring of 48 points [metres] around [p]. */
        private fun circle(p: RoutePoint, metres: Double): JSONObject {
            val ring = JSONArray()
            val perLat = 111_320.0
            val perLng = perLat * cos(Math.toRadians(p.lat))
            for (i in 0..48) {
                val a = 2 * Math.PI * i / 48
                ring.put(JSONArray().put(p.lng + metres * sin(a) / perLng).put(p.lat + metres * cos(a) / perLat))
            }
            return JSONObject().put("type", "Polygon").put("coordinates", JSONArray().put(ring))
        }

        private fun feature(geometry: JSONObject) = JSONObject().put("type", "Feature").put("geometry", geometry).put("properties", JSONObject())

        private fun collection(features: JSONArray) = JSONObject().put("type", "FeatureCollection").put("features", features).toString()
    }
}
