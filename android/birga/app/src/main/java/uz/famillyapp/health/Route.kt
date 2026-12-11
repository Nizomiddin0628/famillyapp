package uz.famillyapp.health

import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * A run's route and what is worked out from it, with no Android: checks/RouteTest.kt runs it on the
 * computer. The phone keeps a point at each GPS fix it counts; the server stores them as
 * [[latitude, longitude, seconds from the start], ...].
 */
class RoutePoint(val lat: Double, val lng: Double, val seconds: Int)

object Route {
    private const val EARTH_M = 6_371_000.0

    /** The most points sent for one run (the server takes 6000): a long run is thinned evenly. */
    const val MAX_POINTS = 5000

    /** Metres between two points (haversine: exact enough for a run). */
    fun metres(a: RoutePoint, b: RoutePoint): Double {
        val lat1 = Math.toRadians(a.lat)
        val lat2 = Math.toRadians(b.lat)
        val dLat = lat2 - lat1
        val dLng = Math.toRadians(b.lng - a.lng)
        val h = sin(dLat / 2) * sin(dLat / 2) + cos(lat1) * cos(lat2) * sin(dLng / 2) * sin(dLng / 2)
        return 2 * EARTH_M * asin(sqrt(min(1.0, h)))
    }

    fun length(points: List<RoutePoint>): Double {
        var total = 0.0
        for (i in 1 until points.size) total += metres(points[i - 1], points[i])
        return total
    }

    /**
     * The seconds each whole kilometre took, in order: [352, 365] for a 2.4 km run. The moment a
     * kilometre is passed is found between the two points on either side of it.
     */
    fun splits(points: List<RoutePoint>): List<Int> {
        val out = ArrayList<Int>()
        var walked = 0.0
        var lastMark = 0.0
        var next = 1000.0
        for (i in 1 until points.size) {
            val step = metres(points[i - 1], points[i])
            while (step > 0 && walked + step >= next) {
                val share = (next - walked) / step
                val at = points[i - 1].seconds + share * (points[i].seconds - points[i - 1].seconds)
                out.add((at - lastMark).roundToInt())
                lastMark = at
                next += 1000.0
            }
            walked += step
        }
        return out
    }

    /** [south, west, north, east], or null for no points. */
    fun bounds(points: List<RoutePoint>): DoubleArray? {
        if (points.isEmpty()) return null
        var south = points[0].lat
        var north = south
        var west = points[0].lng
        var east = west
        for (p in points) {
            south = min(south, p.lat)
            north = max(north, p.lat)
            west = min(west, p.lng)
            east = max(east, p.lng)
        }
        return doubleArrayOf(south, west, north, east)
    }

    /** At most [limit] points, the first and the last kept, the rest taken evenly. */
    fun thin(points: List<RoutePoint>, limit: Int = MAX_POINTS): List<RoutePoint> {
        if (points.size <= limit || limit < 2) return points
        val step = (points.size - 1).toDouble() / (limit - 1)
        return List(limit) { points[(it * step).roundToInt().coerceAtMost(points.size - 1)] }
    }
}

/**
 * GPS fixes made calm (a Kalman filter on latitude and longitude): each new fix moves the line
 * only as far as its accuracy deserves. In a city the raw fixes jump 10 to 30 m between buildings,
 * so a straight street came out as a zigzag drawn over the houses and every zigzag added metres.
 * [speedMps] is how fast the person may plausibly change pace: a walk less than a run.
 */
class Smoother(private val speedMps: Double) {
    private var lat = 0.0
    private var lng = 0.0
    private var timeMs = 0L

    /** The filter's own uncertainty in square metres; below 0: no fix yet. */
    private var variance = -1.0

    fun reset() {
        variance = -1.0
    }

    /** One fix (its accuracy in metres, its time in ms): the calmed position, [latitude, longitude]. */
    fun add(newLat: Double, newLng: Double, accuracyM: Double, newTimeMs: Long): DoubleArray {
        val accuracy = max(accuracyM, 1.0)
        if (variance < 0) {
            lat = newLat
            lng = newLng
            timeMs = newTimeMs
            variance = accuracy * accuracy
            return doubleArrayOf(lat, lng)
        }
        val passed = newTimeMs - timeMs
        if (passed > 0) {
            // The longer since the last fix, the less the old position is trusted.
            variance += passed * speedMps * speedMps / 1000.0
            timeMs = newTimeMs
        }
        val gain = variance / (variance + accuracy * accuracy)
        lat += gain * (newLat - lat)
        lng += gain * (newLng - lng)
        variance *= 1 - gain
        return doubleArrayOf(lat, lng)
    }
}

/**
 * Metres from steps, for the stretch where GPS was lost (a tunnel, between tall buildings,
 * indoors): average step lengths, a child's shorter, a running step longer.
 */
object Stride {
    fun metre(walk: Boolean, child: Boolean): Double = when {
        walk && child -> 0.55
        walk -> 0.72
        child -> 0.9
        else -> 1.15
    }

    fun metres(steps: Int, walk: Boolean, child: Boolean): Double = steps.coerceAtLeast(0) * metre(walk, child)
}

/**
 * The calories the phone shows at once, the same way the server works them out (health/calories.py):
 * a run is about 1 kcal per kg per km, a walk about half that. The server's number is the one kept.
 */
object Burn {
    fun run(metres: Double, weightKg: Int): Int = (weightKg * metres / 1000).roundToInt()

    fun walk(metres: Double, weightKg: Int): Int = (0.5 * weightKg * metres / 1000).roundToInt()

    /** [kind] "walk" or "run". */
    fun of(kind: String, metres: Double, weightKg: Int): Int = if (kind == "walk") walk(metres, weightKg) else run(metres, weightKg)

    /** The weight used until the family types it in: the usual for a child of about 10, or an adult. */
    fun usualWeight(child: Boolean): Int = if (child) 32 else 70
}
