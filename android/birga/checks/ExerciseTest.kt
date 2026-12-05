// The exercise counters of Sog'lom hayot, on made-up sensor readings. Not part of the app:
//   kotlinc app/src/main/java/uz/famillyapp/L.kt app/src/main/java/uz/famillyapp/health/Exercises.kt checks/ExerciseTest.kt -d out && kotlin -cp out ExerciseTestKt

import uz.famillyapp.health.Exercises
import uz.famillyapp.health.MotionCounter
import uz.famillyapp.health.ProximityCounter
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

private var failures = 0

private fun check(what: String, ok: Boolean) {
    println((if (ok) "ok: " else "FAIL: ") + what)
    if (!ok) failures++
}

private const val G = 9.81f
private const val HZ = 50 // the accelerometer at SENSOR_DELAY_GAME

/** A phone in a pocket going up and down [reps] times, [period] seconds each, [amplitude] metres. */
private fun moves(counter: MotionCounter, reps: Int, period: Double, amplitude: Double, noise: Float, seed: Int): Int {
    val random = Random(seed)
    val samples = (reps * period * HZ).toInt()
    var time = 0L
    // Standing still first: the counter learns gravity.
    repeat(HZ * 2) {
        counter.feed(0f, G + (random.nextFloat() - 0.5f) * noise, 0f, time)
        time += 1000L / HZ
    }
    val omega = 2 * PI / period
    for (i in 0 until samples) {
        val t = i.toDouble() / HZ
        val vertical = (-amplitude * omega * omega * sin(omega * t)).toFloat()
        counter.feed((random.nextFloat() - 0.5f) * noise, G + vertical + (random.nextFloat() - 0.5f) * noise, (random.nextFloat() - 0.5f) * noise, time)
        time += 1000L / HZ
    }
    repeat(HZ) {
        counter.feed(0f, G, 0f, time)
        time += 1000L / HZ
    }
    return counter.count
}

/** Jumps: a short hard landing every [gap] seconds. */
private fun jumps(counter: MotionCounter, landings: Int, gap: Double, seed: Int): Int {
    val random = Random(seed)
    var time = 0L
    repeat(HZ * 2) {
        counter.feed(0f, G, 0f, time)
        time += 1000L / HZ
    }
    val step = (gap * HZ).toInt()
    for (i in 0 until landings * step) {
        val inStep = i % step
        val hit = if (inStep < 4) 14f else if (inStep in 10..20) -6f else 0f // landing, then the next take-off
        counter.feed((random.nextFloat() - 0.5f), G + hit + (random.nextFloat() - 0.5f), 0f, time)
        time += 1000L / HZ
    }
    repeat(HZ) {
        counter.feed(0f, G, 0f, time)
        time += 1000L / HZ
    }
    return counter.count
}

private fun counterFor(code: String): MotionCounter {
    val exercise = Exercises.byCode(code)!!
    return MotionCounter(exercise.high, exercise.low, exercise.minGapMs, exercise.peaksPerRep)
}

fun main() {
    // --- The catalogue ---
    check(
        "thirteen exercises with the server's codes",
        Exercises.all.map { it.code } == listOf(
            "pushup", "squat", "jumping_jack", "pullup", "plank",
            "lunge", "high_knees", "situp", "glute_bridge", "toe_touch", "wall_sit", "jump_rope", "one_leg",
        ),
    )
    check("every exercise can be counted by the camera", Exercises.all.all { it.camera.isNotEmpty() })
    check("sit-ups, bridges and toe touches are counted by a tap without the camera", Exercises.all.filter { it.sensing == uz.famillyapp.health.Sensing.TAP }.map { it.code } == listOf("situp", "glute_bridge", "toe_touch"))
    check("every exercise says how it is done and where the phone goes", Exercises.all.all { it.steps.size >= 3 && it.phone.isNotEmpty() && it.mistake.isNotEmpty() })
    check("the plank, the wall sit and one leg are timed", Exercises.all.filter { it.timed }.map { it.code } == listOf("plank", "wall_sit", "one_leg"))
    check("no plain apostrophes in the texts", Exercises.all.none { e -> (e.steps + e.phone + e.mistake + e.name + e.camera).any { it.contains('\'') || it.contains('’') } })

    // --- Push-ups (proximity) ---
    val push = ProximityCounter()
    var time = 0L
    repeat(10) {
        push.feed(true, time)
        time += 120
        push.feed(false, time) // a flicker at the bottom
        time += 40
        push.feed(true, time)
        time += 700
        push.feed(false, time)
        time += 900
    }
    check("10 push-ups with a flicker at each bottom count 10", push.count == 10)
    val fast = ProximityCounter()
    fast.feed(true, 0)
    fast.feed(false, 100)
    fast.feed(true, 300)
    check("two touches 0.3 s apart are one push-up", fast.count == 1)
    val lying = ProximityCounter()
    lying.feed(false, 0)
    check("the phone uncovered counts nothing", lying.count == 0)

    // --- Squats (pocket) ---
    check("10 squats, 2 s each, count 10", moves(counterFor("squat"), 10, 2.0, 0.22, 0.4f, 1) == 10)
    check("10 quick squats, 1.2 s each, count 10", moves(counterFor("squat"), 10, 1.2, 0.18, 0.4f, 2) == 10)
    check("walking about slowly is not a squat", moves(counterFor("squat"), 10, 2.0, 0.02, 0.4f, 3) == 0)

    // --- Pull-ups (pocket) ---
    check("5 pull-ups, 2.5 s each, count 5", moves(counterFor("pullup"), 5, 2.5, 0.35, 0.3f, 4) == 5)

    // --- Jumping jacks (pocket): two landings each ---
    check("20 jumping jacks (40 landings) count 20", jumps(counterFor("jumping_jack"), 40, 0.6, 5) == 20)

    // --- 0.11: lunges, high knees and the rope (pocket) ---
    check("10 lunges, 2 s each, count 10", moves(counterFor("lunge"), 10, 2.0, 0.22, 0.4f, 7) == 10)
    check("walking about slowly is not a lunge", moves(counterFor("lunge"), 10, 2.0, 0.02, 0.4f, 8) == 0)
    check("30 knee lifts (a landing each) count 30", jumps(counterFor("high_knees"), 30, 0.5, 9) == 30)
    check("50 rope jumps count 50", jumps(counterFor("jump_rope"), 50, 0.5, 10) == 50)

    // --- Standing still ---
    val still = counterFor("squat")
    val random = Random(6)
    for (i in 0 until HZ * 30) still.feed((random.nextFloat() - 0.5f) * 0.6f, G + (random.nextFloat() - 0.5f) * 0.6f, 0f, i * 20L)
    check("half a minute standing still counts nothing", still.count == 0)

    println(if (failures == 0) "ALL OK" else "$failures FAILED")
    if (failures > 0) kotlin.system.exitProcess(1)
}
