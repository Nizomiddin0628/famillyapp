package uz.famillyapp.health

import uz.famillyapp.tr

import uz.famillyapp.R
import uz.famillyapp.lib.Maps

import android.app.Activity
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.os.Bundle
import android.view.View
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min

/**
 * Where a route or a place is shown: the map of streets (lib/Maps.kt, free, no key), or the route
 * drawn by the app itself (RouteView) on a plain ground when the map cannot start or load. Either
 * way the screens call the same things; the map needs the screen's life passed on to it, the
 * drawing does not.
 */
interface RouteSurface {
    val view: View

    /** [routes]: one line each (a day may have several runs). [live]: follow the last point. */
    fun show(routes: List<List<RoutePoint>>, live: Boolean)

    /** One place (0.12.1): where the phone is now or was last seen, [accuracyM] how far off it may be. */
    fun place(point: RoutePoint, accuracyM: Double) = show(listOf(listOf(point)), live = true)

    /** Points marked in red over the routes (where SOS was pressed). */
    fun marks(points: List<RoutePoint>) {}

    /** Bring one point of the routes close (a time picked in the list under the map). */
    fun focus(point: RoutePoint) {}

    /** The point in the middle of the map (the zone picker's pin), or null when the map cannot say. */
    fun center(): RoutePoint? = null

    fun create(state: Bundle?) {}
    fun resume() {}
    fun pause() {}
    fun destroy() {}
    fun lowMemory() {}
}

object RouteSurfaces {
    /** [lite]: a still map (cards, results: a tap goes to the card); else one that moves and zooms. */
    fun make(activity: Activity, lite: Boolean): RouteSurface =
        (if (Maps.ready(activity)) Maps.surface(activity, lite) else null) ?: Drawn(RouteView(activity))

    private class Drawn(override val view: RouteView) : RouteSurface {
        override fun show(routes: List<List<RoutePoint>>, live: Boolean) = view.show(routes, live)
    }
}

/**
 * One map on a screen, made anew when the screen redraws: the old one is let go, the new one gets
 * the screen's state (resumed or not). The screen calls resume, pause and destroy from its own.
 */
class MapSlot(private val activity: Activity) {
    private var surface: RouteSurface? = null
    private var resumed = false

    fun make(lite: Boolean): RouteSurface {
        surface?.destroy()
        val made = RouteSurfaces.make(activity, lite)
        made.create(null)
        if (resumed) made.resume()
        surface = made
        return made
    }

    fun resume() {
        resumed = true
        surface?.resume()
    }

    fun pause() {
        resumed = false
        surface?.pause()
    }

    fun destroy() {
        surface?.destroy()
        surface = null
    }

    fun lowMemory() {
        surface?.lowMemory()
    }
}

/**
 * The route drawn without a map: the line in the brand colour on a soft ground with a faint grid,
 * the start in turquoise, the end (or "you are here" in a live run) in saffron, and a scale. Used
 * when the map cannot start or load (no internet the first time).
 */
class RouteView(context: Context) : View(context) {
    private var routes: List<List<RoutePoint>> = emptyList()
    private var live = false

    private val density = context.resources.displayMetrics.density
    private val ground = Paint().apply { color = context.getColor(R.color.map_ground) }
    private val grid = Paint().apply {
        color = context.getColor(R.color.line)
        strokeWidth = density
    }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        strokeWidth = 5 * density
        color = context.getColor(R.color.brand)
    }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3 * density
        color = context.getColor(R.color.card)
    }
    private val label = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = context.getColor(R.color.text_second)
        textSize = 11 * density
    }
    private val path = Path()

    fun show(routes: List<List<RoutePoint>>, live: Boolean) {
        this.routes = routes.filter { it.isNotEmpty() }
        this.live = live
        contentDescription = if (this.routes.isEmpty()) tr("Yoʻl hali yoʻq") else tr("Yugurish yoʻli: {0} km", Format.km(this.routes.sumOf { Route.length(it) }))
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        canvas.drawRect(0f, 0f, w, h, ground)
        val cell = 32 * density
        var x = cell
        while (x < w) {
            canvas.drawLine(x, 0f, x, h, grid)
            x += cell
        }
        var y = cell
        while (y < h) {
            canvas.drawLine(0f, y, w, y, grid)
            y += cell
        }
        val all = routes.flatten()
        val box = Route.bounds(all) ?: return
        // Metres east and north from the south-west corner, fitted into the view with a margin.
        val south = box[0]
        val west = box[1]
        val perLng = 111_320.0 * cos(Math.toRadians((box[0] + box[2]) / 2))
        val perLat = 111_320.0
        val spanX = max((box[3] - west) * perLng, 60.0)
        val spanY = max((box[2] - south) * perLat, 60.0)
        val margin = 20 * density
        val scale = min((w - 2 * margin) / spanX, (h - 2 * margin) / spanY)
        val offsetX = (w - spanX * scale) / 2
        val offsetY = (h - spanY * scale) / 2
        fun px(p: RoutePoint) = (offsetX + (p.lng - west) * perLng * scale).toFloat()
        fun py(p: RoutePoint) = (h - offsetY - (p.lat - south) * perLat * scale).toFloat()

        for (route in routes) {
            path.reset()
            path.moveTo(px(route[0]), py(route[0]))
            for (i in 1 until route.size) path.lineTo(px(route[i]), py(route[i]))
            canvas.drawPath(path, line)
        }
        val first = routes.first().first()
        val last = routes.last().last()
        val radius = 7 * density
        dot.color = context.getColor(R.color.teal)
        canvas.drawCircle(px(first), py(first), radius, dot)
        canvas.drawCircle(px(first), py(first), radius, ring)
        dot.color = context.getColor(if (live) R.color.brand else R.color.saffron)
        canvas.drawCircle(px(last), py(last), radius * if (live) 1.3f else 1f, dot)
        canvas.drawCircle(px(last), py(last), radius * if (live) 1.3f else 1f, ring)

        // The scale: 100 m, 200 m, 500 m or 1 km, whichever is about a fifth of the width.
        val metres = listOf(100, 200, 500, 1000, 2000).firstOrNull { it * scale >= w / 6 } ?: 2000
        val bar = (metres * scale).toFloat()
        val base = h - 10 * density
        canvas.drawLine(margin, base, margin + bar, base, grid.apply { strokeWidth = 2 * density })
        grid.strokeWidth = density
        canvas.drawText(if (metres >= 1000) tr("{0} km", metres / 1000) else "$metres m", margin, base - 4 * density, label)
    }
}
