// Checks of the child phone's medicine and visit reminders (Care.kt has no Android in it):
//   kotlinc app/src/main/java/uz/famillyapp/child/Care.kt checks/CareTest.kt -d out
//   kotlin -cp out CareTestKt
import uz.famillyapp.child.*
import java.time.ZoneId
import java.time.ZonedDateTime

var failed = 0
fun check(name: String, ok: Boolean) { if (!ok) { failed++; println("FAIL: $name") } else println("ok: $name") }

val zone: ZoneId = ZoneId.of("Asia/Tashkent")
fun at(day: String, time: String): Long = ZonedDateTime.parse("${day}T$time:00+05:00[Asia/Tashkent]").toInstant().toEpochMilli()

fun main() {
    val syrup = CareMedicine("m1", "Sirop", "5 ml", listOf("08:00", "20:00"), "2026-12-10", "2026-12-14")
    val vitamin = CareMedicine("m2", "Vitamin D", "", listOf("08:00"), "2026-12-01", null)
    val meds = listOf(syrup, vitamin)

    val day = Care.doses(meds, emptySet(), "2026-12-11", at("2026-12-11", "09:00"), zone)
    check("doses in time order, name order", day.map { it.medicine.name to it.time } == listOf("Sirop" to "08:00", "Vitamin D" to "08:00", "Sirop" to "20:00"))
    check("past and not taken is late", day[0].late && !day[2].late)
    check("before the first day nothing", Care.doses(meds, emptySet(), "2026-12-09", 0, zone).map { it.medicine.id } == listOf("m2"))
    check("after the last day nothing", Care.doses(meds, emptySet(), "2026-12-15", 0, zone).map { it.medicine.id } == listOf("m2"))

    fun due(time: String, taken: Set<String> = emptySet(), day: String = "2026-12-11") = Care.due(listOf(syrup), emptyList(), taken, at(day, time), zone)
    check("nothing before the time", due("07:59").isEmpty())
    check("at the time", due("08:00").map { it.id } == listOf("m1|2026-12-11|08:00#1"))
    check("again after 20 minutes", due("08:25").single().let { it.again && it.id.endsWith("#2") })
    check("left alone after three hours", due("11:05").isEmpty())
    check("a taken dose is not reminded", due("08:25", setOf(Care.key("m1", "2026-12-11", "08:00"))).isEmpty())
    val late = CareMedicine("m3", "Kechki", "", listOf("23:50"), "2026-12-01", null)
    check("a dose before midnight is reminded after it", Care.due(listOf(late), emptyList(), emptySet(), at("2026-12-12", "00:15"), zone).single().id == "m3|2026-12-11|23:50#2")

    val visit = CareVisit("v1", "vaccine", "Qizamiq", "3-poliklinika", at("2026-12-12", "10:00"))
    fun visits(day: String, time: String) = Care.due(emptyList(), listOf(visit), emptySet(), at(day, time), zone).map { it.id }
    check("not two days before", visits("2026-12-10", "20:00").isEmpty())
    check("not the afternoon before", visits("2026-12-11", "18:59").isEmpty())
    check("the evening before", visits("2026-12-11", "19:00") == listOf("v1|${visit.at}#day"))
    check("an hour before", visits("2026-12-12", "09:05") == listOf("v1|${visit.at}#hour"))
    check("not after it", visits("2026-12-12", "10:01").isEmpty())
    check("soon lists the week", Care.soon(listOf(visit), at("2026-12-11", "12:00")).size == 1 && Care.soon(listOf(visit), at("2026-12-01", "12:00")).isEmpty())

    if (failed > 0) { println("$failed failed"); kotlin.system.exitProcess(1) }
    println("all ok")
}
