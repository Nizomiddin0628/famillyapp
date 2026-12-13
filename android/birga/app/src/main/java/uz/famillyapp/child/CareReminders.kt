package uz.famillyapp.child

import uz.famillyapp.R
import uz.famillyapp.tr
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

/**
 * The child's own reminders about medicines and doctor's visits (Care.kt decides when). They work
 * without internet: the schedule is kept on the phone (Store.CARE) and checked by the protection
 * service every half minute, and by an alarm while the phone sleeps. "Ichdim" marks the dose here
 * at once and sends it to the server from a queue, so the parents see it even if it goes later.
 */
object CareReminders {
    const val CHANNEL = "care"
    private const val FIRST_ID = 5000
    private const val KEEP_SHOWN = 300

    private val lock = Any()

    fun medicines(context: Context): List<CareMedicine> {
        val json = Queues.parse(Store.getString(context, Store.CARE)) ?: return emptyList()
        val array = json.optJSONArray("medicines") ?: return emptyList()
        return (0 until array.length()).mapNotNull { i ->
            val m = array.optJSONObject(i) ?: return@mapNotNull null
            val times = m.optJSONArray("times")?.let { t -> (0 until t.length()).map { t.optString(it) } } ?: emptyList()
            CareMedicine(
                m.optString("id"), m.optString("name"), m.optString("dose"), times,
                m.optString("start_date"), m.optString("end_date").takeIf { it.isNotEmpty() && it != "null" }, m.optString("note"),
            )
        }
    }

    fun visits(context: Context): List<CareVisit> {
        val json = Queues.parse(Store.getString(context, Store.CARE)) ?: return emptyList()
        val array = json.optJSONArray("appointments") ?: return emptyList()
        return (0 until array.length()).mapNotNull { i ->
            val v = array.optJSONObject(i) ?: return@mapNotNull null
            val at = Decider.parseTime(v.optString("at")) ?: return@mapNotNull null
            CareVisit(v.optString("id"), v.optString("kind"), v.optString("title"), v.optString("place"), at)
        }
    }

    /** Taken: what the server knows and what was pressed here. */
    fun taken(context: Context): Set<String> {
        val out = local(context).toMutableSet()
        val array = Queues.parse(Store.getString(context, Store.CARE))?.optJSONArray("taken")
        if (array != null) for (i in 0 until array.length()) {
            val t = array.optJSONObject(i) ?: continue
            out += Care.key(t.optString("medicine"), t.optString("date"), t.optString("time"))
        }
        return out
    }

    private fun local(context: Context): Set<String> =
        Store.getString(context, Store.CARE_TAKEN).split('\n').filter { it.isNotBlank() }.toSet()

    fun now(): Long = TrueTime.now(System.currentTimeMillis(), SystemClock.elapsedRealtime())

    fun zone(context: Context) = Decider.zoneOf(Store.zone(context))

    /** The doses of today, for the home screen. */
    fun today(context: Context): List<CareDose> {
        val now = now()
        val zone = zone(context)
        return Care.doses(medicines(context), taken(context), Care.day(now, zone), now, zone)
    }

    /** "Ichdim": marked here at once, sent to the server, its notification taken away. */
    fun take(context: Context, medicine: String, date: String, time: String) {
        val app = context.applicationContext
        val key = Care.key(medicine, date, time)
        synchronized(lock) {
            if (key in taken(app)) return
            val keep = local(app).filter { it.split('|').getOrNull(1).orEmpty() >= cutoff(app) }
            Store.setString(app, Store.CARE_TAKEN, (keep + key).joinToString("\n"))
        }
        val item = JSONObject()
            .put("id", UUID.randomUUID().toString())
            .put("medicine", medicine)
            .put("date", date)
            .put("time", time)
            .put("taken_at", iso(now()))
        Queues.add(app, Queues.DOSES, item)
        Journal.add(app, "CARE", "taken $date $time")
        app.getSystemService(NotificationManager::class.java)?.cancel(notificationId(key))
        Sync.flush(app)
    }

    /** Three days back: older presses are not kept (the server has them or will not take them). */
    private fun cutoff(context: Context): String =
        java.time.LocalDate.parse(Care.day(now(), zone(context))).minusDays(3).toString()

    /** Shows what is due and was not shown yet, and sets the alarm for the next look. */
    fun check(context: Context) {
        val app = context.applicationContext
        val medicines = medicines(app)
        val visits = visits(app)
        if (medicines.isEmpty() && visits.isEmpty()) return
        val now = now()
        val due = Care.due(medicines, visits, taken(app), now, zone(app))
        synchronized(lock) {
            val shown = Store.getString(app, Store.CARE_SHOWN).split('\n').filter { it.isNotBlank() }
            val fresh = due.filter { it.id !in shown }
            if (fresh.isNotEmpty()) {
                fresh.forEach { show(app, it) }
                Store.setString(app, Store.CARE_SHOWN, (shown + fresh.map { it.id }).takeLast(KEEP_SHOWN).joinToString("\n"))
            }
        }
        CareReceiver.schedule(app)
    }

    private fun notificationId(key: String) = FIRST_ID + (key.hashCode() and 0x0FFFFFFF) % 100_000

    fun channel(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, tr("Dori va shifokor"), NotificationManager.IMPORTANCE_HIGH).apply {
                description = tr("Dori ichish vaqti, shifokor qabuli va emlash")
            },
        )
    }

    private fun show(context: Context, reminder: CareReminder) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (!manager.areNotificationsEnabled()) return
        channel(context)
        val open = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val builder = Notification.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notify)
            .setContentIntent(open)
            .setAutoCancel(true)
            .setCategory(Notification.CATEGORY_REMINDER)
        val dose = reminder.dose
        val visit = reminder.visit
        val id: Int
        if (dose != null) {
            id = notificationId(dose.key)
            val what = listOf(dose.medicine.name, dose.medicine.dose).filter { it.isNotBlank() }.joinToString(", ")
            builder.setContentTitle(if (reminder.again) tr("Dorini ichishni unutmang") else tr("Dori ichish vaqti"))
                .setContentText(listOf(tr("{0}, soat {1}", what, dose.time), dose.medicine.note).filter { it.isNotBlank() }.joinToString(". "))
            val take = Intent(context, CareReceiver::class.java)
                .setAction(CareReceiver.TAKE)
                .putExtra("medicine", dose.medicine.id)
                .putExtra("date", dose.date)
                .putExtra("time", dose.time)
            val pending = PendingIntent.getBroadcast(context, id, take, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            builder.addAction(Notification.Action.Builder(null, tr("Ichdim"), pending).build())
        } else if (visit != null) {
            id = notificationId(visit.id)
            val clock = SimpleDateFormat("HH:mm", Locale.US).apply { timeZone = java.util.TimeZone.getTimeZone(zone(context)) }.format(Date(visit.at))
            val title = if (visit.kind == "vaccine") tr("Emlash: {0}", visit.title) else tr("Shifokor: {0}", visit.title)
            val text = if (reminder.hourBefore) tr("Bir soatdan keyin, soat {0}", clock) else tr("Ertaga soat {0}", clock)
            builder.setContentTitle(title).setContentText(listOf(text, visit.place).filter { it.isNotBlank() }.joinToString(". "))
        } else {
            return
        }
        try {
            manager.notify(id, builder.build())
            Journal.add(context, "CARE", "reminded ${reminder.id.substringAfterLast('#')}")
        } catch (e: SecurityException) {
            // Notifications were not allowed (Android 13+): the home screen still shows the doses.
        }
    }

    private fun iso(time: Long): String {
        val format = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
        format.timeZone = java.util.TimeZone.getTimeZone("UTC")
        return format.format(Date(time))
    }

    /** When to look again: the next dose, a repeat 20 minutes later, the evening before a visit, an hour before it. */
    fun next(context: Context): Long? {
        val now = now()
        val zone = zone(context)
        val today = java.time.LocalDate.parse(Care.day(now, zone))
        val moments = mutableListOf<Long>()
        val taken = taken(context)
        for (day in listOf(today, today.plusDays(1))) {
            for (dose in Care.doses(medicines(context), taken, day.toString(), now, zone)) {
                if (dose.taken) continue
                val at = java.time.ZonedDateTime.of(day, java.time.LocalTime.parse(dose.time), zone).toInstant().toEpochMilli()
                moments += at
                moments += at + Care.AGAIN_AFTER_MIN * 60_000L
            }
        }
        for (visit in visits(context)) {
            val visitDay = java.time.Instant.ofEpochMilli(visit.at).atZone(zone).toLocalDate()
            moments += java.time.ZonedDateTime.of(visitDay.minusDays(1), java.time.LocalTime.parse(Care.EVENING), zone).toInstant().toEpochMilli()
            moments += visit.at - Care.HOUR_MS
        }
        return moments.filter { it > now }.minOrNull()
    }
}

/** The alarm that wakes the phone for a reminder, and the "Ichdim" button on a notification. */
class CareReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (Store.status(context) != Store.ACTIVE) return
        val pending = goAsync()
        val app = context.applicationContext
        Thread {
            try {
                if (intent.action == TAKE) {
                    val medicine = intent.getStringExtra("medicine").orEmpty()
                    val date = intent.getStringExtra("date").orEmpty()
                    val time = intent.getStringExtra("time").orEmpty()
                    if (medicine.isNotEmpty() && date.isNotEmpty() && time.isNotEmpty()) CareReminders.take(app, medicine, date, time)
                } else {
                    CareReminders.check(app)
                }
            } catch (e: Exception) {
                Journal.add(app, "ERROR", "care reminder failed: ${e.javaClass.simpleName}")
            } finally {
                pending.finish()
            }
        }.start()
    }

    companion object {
        const val TAKE = "uz.famillyapp.care.TAKE"
        private const val CHECK = "uz.famillyapp.care.CHECK"

        private fun intent(context: Context): PendingIntent = PendingIntent.getBroadcast(
            context,
            1,
            Intent(context, CareReceiver::class.java).setAction(CHECK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        /** Not an exact alarm (that needs a permission Google Play keeps for clocks): Android may move it a few minutes. */
        fun schedule(context: Context) {
            val alarms = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            val next = CareReminders.next(context)
            if (next == null) {
                alarms.cancel(intent(context))
                return
            }
            // The phone's own clock may differ from the server's: wake it when the phone's clock reads that moment.
            val wall = next - (CareReminders.now() - System.currentTimeMillis())
            try {
                alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, wall, intent(context))
            } catch (e: Exception) {
                Journal.add(context, "ERROR", "could not set the care alarm: ${e.javaClass.simpleName}")
            }
        }

        fun cancel(context: Context) {
            val alarms = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            alarms.cancel(intent(context))
        }
    }
}
