// A run's route (health/Route.kt): length, the kilometres' times, bounds, thinning, calories. Not part of the app:
//   kotlinc app/src/main/java/uz/famillyapp/health/Route.kt checks/RouteTest.kt -d out && kotlin -cp out RouteTestKt

import uz.famillyapp.health.Burn
import uz.famillyapp.health.Route
import uz.famillyapp.health.RoutePoint
import kotlin.math.abs

private var failures = 0

private fun check(what: String, ok: Boolean) {
    println((if (ok) "ok: " else "FAIL: ") + what)
    if (!ok) failures++
}

/** Due north along a meridian from Tashkent: a degree of latitude is 111.2 km. */
private fun north(metres: Double, seconds: Int) = RoutePoint(41.3 + metres / 111_195.0, 69.28, seconds)

fun main() {
    val one = Route.metres(north(0.0, 0), north(1000.0, 0))
    check("1 km north measures 1000 m ($one)", abs(one - 1000) < 1)
    val east = Route.metres(RoutePoint(41.3, 69.28, 0), RoutePoint(41.3, 69.29, 0))
    check("0.01 degree east at Tashkent is about 835 m ($east)", abs(east - 835) < 3)

    // A steady run: a point every 10 m, 6 minutes a kilometre (3.6 s a point), 2.5 km.
    val steady = (0..250).map { north(it * 10.0, (it * 3.6).toInt()) }
    check("the run is 2500 m long", abs(Route.length(steady) - 2500) < 2)
    val splits = Route.splits(steady)
    check("two whole kilometres ($splits)", splits.size == 2)
    check("each took 6 minutes", splits.all { abs(it - 360) <= 1 })

    // A kilometre passed between two far points: the time is shared out by the distance.
    val sparse = listOf(north(0.0, 0), north(900.0, 300), north(1100.0, 400))
    check("a kilometre passed between points: 350 s (${Route.splits(sparse)})", Route.splits(sparse) == listOf(350))
    check("no kilometre yet: no splits", Route.splits(steady.take(50)).isEmpty())
    check("one point or none: no length", Route.length(steady.take(1)) == 0.0 && Route.length(emptyList()) == 0.0)

    val box = Route.bounds(listOf(RoutePoint(41.30, 69.30, 0), RoutePoint(41.32, 69.27, 5), RoutePoint(41.31, 69.31, 9)))!!
    check("bounds are south, west, north, east", box.toList() == listOf(41.30, 69.27, 41.32, 69.31))
    check("no points: no bounds", Route.bounds(emptyList()) == null)

    val long = (0 until 12_000).map { north(it.toDouble(), it) }
    val thin = Route.thin(long, 5000)
    check("a long run is thinned to 5000 points", thin.size == 5000)
    check("... keeping the first and the last", thin.first() === long.first() && thin.last() === long.last())
    check("a short run is left as it is", Route.thin(steady) === steady)

    check("2.5 km at 32 kg: 80 kcal", Burn.run(2500.0, 32) == 80)
    check("a 2 km walk at 40 kg: 40 kcal, half a run's", Burn.of("walk", 2000.0, 40) == 40 && Burn.of("run", 2000.0, 40) == 80)
    check("the usual weights: a child 32, an adult 70", Burn.usualWeight(true) == 32 && Burn.usualWeight(false) == 70)

    println(if (failures == 0) "ALL OK" else "$failures FAILED")
    if (failures > 0) kotlin.system.exitProcess(1)
}
