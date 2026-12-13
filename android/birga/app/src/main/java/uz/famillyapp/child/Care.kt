package uz.famillyapp.child

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * When the child's phone reminds about a medicine or a doctor's visit (no Android in here, so
 * checks/CareTest.kt runs it on any computer).
 *
 * A dose is reminded at its time and, if it is still not marked, 20 minutes later; after three
 * hours it is left alone (the parents were told by the server). A visit or a vaccine is reminded
 * the evening before (at 19:00) and an hour before.
 */
data class CareMedicine(val id: String, val name: String, val dose: String, val times: List<String>, val start: String, val end: String?, val note: String = "") {
    fun on(day: String): Boolean = start <= day && (end.isNullOrEmpty() || day <= end)
}

data class CareVisit(val id: String, val kind: String, val title: String, val place: String, val at: Long)

/** One dose of a day, for the child's home screen. */
data class CareDose(val medicine: CareMedicine, val date: String, val time: String, val taken: Boolean, val late: Boolean) {
    val key get() = Care.key(medicine.id, date, time)
}

/** A notification to show now. [id] says which one (shown once); [dose] or [visit] says what for. */
data class CareReminder(val id: String, val dose: CareDose? = null, val visit: CareVisit? = null, val again: Boolean = false, val hourBefore: Boolean = false)

object Care {
    const val AGAIN_AFTER_MIN = 20L
    const val GIVE_UP_AFTER_MIN = 180L
    const val EVENING = "19:00"
    const val HOUR_MS = 60 * 60_000L

    fun key(medicine: String, date: String, time: String) = "$medicine|$date|$time"

    private fun at(day: String, time: String, zone: ZoneId): Long =
        ZonedDateTime.of(LocalDate.parse(day), LocalTime.parse(time), zone).toInstant().toEpochMilli()

    fun day(now: Long, zone: ZoneId): String = Instant.ofEpochMilli(now).atZone(zone).toLocalDate().toString()

    /** The doses of [day], in time order. */
    fun doses(medicines: List<CareMedicine>, taken: Set<String>, day: String, now: Long, zone: ZoneId): List<CareDose> =
        medicines.filter { it.on(day) }
            .flatMap { m -> m.times.map { t -> CareDose(m, day, t, key(m.id, day, t) in taken, key(m.id, day, t) !in taken && at(day, t, zone) <= now) } }
            .sortedWith(compareBy({ it.time }, { it.medicine.name.lowercase() }))

    /** What to show now. Each reminder has its own id, so the caller shows it once. */
    fun due(medicines: List<CareMedicine>, visits: List<CareVisit>, taken: Set<String>, now: Long, zone: ZoneId): List<CareReminder> {
        val out = mutableListOf<CareReminder>()
        val today = day(now, zone)
        val yesterday = LocalDate.parse(today).minusDays(1).toString() // a dose at 23:30 is still reminded after midnight
        for (d in listOf(yesterday, today)) {
            for (dose in doses(medicines, taken, d, now, zone)) {
                if (dose.taken) continue
                val time = at(d, dose.time, zone)
                val minutes = (now - time) / 60_000L
                when {
                    now < time || minutes >= GIVE_UP_AFTER_MIN -> Unit
                    minutes >= AGAIN_AFTER_MIN -> out += CareReminder("${dose.key}#2", dose = dose, again = true)
                    else -> out += CareReminder("${dose.key}#1", dose = dose)
                }
            }
        }
        for (visit in visits) {
            if (visit.at <= now) continue
            val visitDay = Instant.ofEpochMilli(visit.at).atZone(zone).toLocalDate()
            val evening = at(visitDay.minusDays(1).toString(), EVENING, zone)
            when {
                visit.at - now <= HOUR_MS -> out += CareReminder("${visit.id}|${visit.at}#hour", visit = visit, hourBefore = true)
                now >= evening -> out += CareReminder("${visit.id}|${visit.at}#day", visit = visit)
            }
        }
        return out
    }

    /** The visits of the next [days] days that are not past, soonest first. */
    fun soon(visits: List<CareVisit>, now: Long, days: Int = 7): List<CareVisit> =
        visits.filter { it.at > now && it.at - now <= days * 24 * HOUR_MS }.sortedBy { it.at }
}
