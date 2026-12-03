package uz.famillyapp.health

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

/**
 * Steps from the phone's own step counter (a chip that counts even while the app is closed and
 * the screen is off). It gives the steps since the phone was switched on; the app reads it now
 * and then (the child's phone every 10 minutes, an adult's every hour and when the app opens)
 * and adds what came since the last reading to today.
 *
 * Steps taken between the last reading of a day and midnight go to the next day: with a reading
 * every 10 minutes that is a few steps at most.
 */
object Steps {
    private const val NONE = -1L

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences("steps", Context.MODE_PRIVATE)

    fun day(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    fun available(context: Context): Boolean =
        context.getSystemService(SensorManager::class.java)?.getDefaultSensor(Sensor.TYPE_STEP_COUNTER) != null

    /** Android 10 and newer ask the person first ("Jismoniy faollik"). */
    fun allowed(context: Context): Boolean =
        Build.VERSION.SDK_INT < 29 || context.checkSelfPermission(Manifest.permission.ACTIVITY_RECOGNITION) == PackageManager.PERMISSION_GRANTED

    /** Today's steps as last read (0 on a new day before the first reading). */
    fun today(context: Context): Int {
        val prefs = prefs(context)
        return if (prefs.getString("day", "") == day()) prefs.getInt("today", 0) else 0
    }

    /** Reads the counter (blocking, at most [timeoutMs]) and returns today's steps, or null. Not on the main thread. */
    fun read(context: Context, timeoutMs: Long = 4_000L): Int? {
        if (!allowed(context)) return null
        val manager = context.getSystemService(SensorManager::class.java) ?: return null
        val sensor = manager.getDefaultSensor(Sensor.TYPE_STEP_COUNTER) ?: return null
        val value = AtomicLong(NONE)
        val latch = CountDownLatch(1)
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                value.set(event.values[0].toLong())
                latch.countDown()
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
        }
        // The sensor answers on a thread with a looper of its own; this one only waits.
        val thread = HandlerThread("steps").apply { start() }
        try {
            if (!manager.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_NORMAL, Handler(thread.looper))) return null
            latch.await(timeoutMs, TimeUnit.MILLISECONDS)
        } catch (e: Exception) {
            return null
        } finally {
            manager.unregisterListener(listener)
            thread.quitSafely()
        }
        val counter = value.get()
        return if (counter == NONE) null else record(context, counter)
    }

    /** One reading of the counter (steps since the phone was switched on): today's steps after it. */
    @Synchronized
    fun record(context: Context, counter: Long): Int {
        val prefs = prefs(context)
        val today = day()
        val last = prefs.getLong("counter", NONE)
        // The first reading ever starts from now: when the earlier steps were taken is not known.
        // A smaller value than last time: the phone was restarted and counts from 0 again.
        val delta = when {
            last == NONE -> 0L
            counter >= last -> counter - last
            else -> counter
        }.coerceIn(0L, 50_000L)
        val steps = (if (prefs.getString("day", "") == today) prefs.getInt("today", 0) else 0) + delta.toInt()
        val unsent = waiting(prefs.getString("unsent", null))
        for (who in listOf(HealthSync.CHILD, HealthSync.ADULT)) {
            val days = unsent.optJSONObject(who) ?: JSONObject()
            days.put(today, steps)
            unsent.put(who, keepLastDays(days))
        }
        prefs.edit()
            .putLong("counter", counter)
            .putString("day", today)
            .putInt("today", steps)
            .putString("unsent", unsent.toString())
            .apply()
        return steps
    }

    /** Days whose total the server has not had yet, for [who]: day → steps. */
    @Synchronized
    fun unsent(context: Context, who: String): Map<String, Int> {
        val days = waiting(prefs(context).getString("unsent", null)).optJSONObject(who) ?: return emptyMap()
        return days.keys().asSequence().associateWith { days.optInt(it) }
    }

    /** The server has [steps] for [day]: forget it, unless a newer count came meanwhile. */
    @Synchronized
    fun sent(context: Context, who: String, day: String, steps: Int) {
        val prefs = prefs(context)
        val unsent = waiting(prefs.getString("unsent", null))
        val days = unsent.optJSONObject(who) ?: return
        if (days.optInt(day, -1) == steps) days.remove(day)
        unsent.put(who, days)
        prefs.edit().putString("unsent", unsent.toString()).apply()
    }

    private fun waiting(text: String?): JSONObject = try {
        if (text.isNullOrEmpty()) JSONObject() else JSONObject(text)
    } catch (e: Exception) {
        JSONObject()
    }

    /** The server takes the last week only: older days are not kept. */
    private fun keepLastDays(days: JSONObject): JSONObject {
        val keep = days.keys().asSequence().toList().sorted().takeLast(8)
        val result = JSONObject()
        for (key in keep) result.put(key, days.get(key))
        return result
    }
}
