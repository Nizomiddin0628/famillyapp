// The arithmetic of a row of choices that wraps (Rows.kt, used by Flow in Ui.kt). Not part of the app:
//   kotlinc app/src/main/java/uz/famillyapp/Rows.kt checks/RowsTest.kt -d out && kotlin -cp out RowsTestKt

import uz.famillyapp.Rows

private var failures = 0

private fun check(what: String, ok: Boolean) {
    println((if (ok) "ok: " else "FAIL: ") + what)
    if (!ok) failures++
}

fun main() {
    // The four repeat choices of "Vazifa berish" on a 360 dp phone: 280 dp inside the card.
    val repeat = listOf(90, 86, 70, 84)
    check("four choices that do not fit make two rows", Rows.split(repeat, 280, 6) == listOf(listOf(0, 1, 2), listOf(3)))
    check("on a wide screen they stay in one row", Rows.split(repeat, 400, 6) == listOf(listOf(0, 1, 2, 3)))
    check("a row that fits exactly is not broken", Rows.split(listOf(100, 100), 206, 6) == listOf(listOf(0, 1)))
    check("one unit too wide breaks the row", Rows.split(listOf(100, 101), 206, 6) == listOf(listOf(0), listOf(1)))
    check("a choice wider than the row gets its own row", Rows.split(listOf(50, 500, 50), 280, 6) == listOf(listOf(0), listOf(1), listOf(2)))
    check("no choices, no rows", Rows.split(emptyList(), 280, 6).isEmpty())

    val three = Rows.fill(listOf(60, 80, 70), 280, 6)
    check("three short choices get equal widths", three[0] == three[1] && three[1] in 88..90)
    check("a filled row ends at the edge", three.sum() + 6 * 2 == 280)
    val uneven = Rows.fill(listOf(90, 86, 70), 280, 6)
    check("uneven choices keep their order of width", uneven[0] > uneven[1] && uneven[1] > uneven[2])
    check("uneven choices also end at the edge", uneven.sum() + 6 * 2 == 280)
    check("no choice gets narrower than its text when there is room", uneven.zip(listOf(90, 86, 70)).all { it.first >= it.second })
    check("one choice fills the row", Rows.fill(listOf(120), 280, 6) == listOf(280))
    val squeezed = Rows.fill(listOf(200, 200), 280, 6)
    check("a row too wide is squeezed to fit", squeezed.sum() + 6 == 280 && squeezed.all { it > 0 })
    check("no room at all gives no negative width", Rows.fill(listOf(50, 50), 4, 6).all { it >= 0 })

    println(if (failures == 0) "ALL OK" else "$failures FAILED")
    if (failures > 0) kotlin.system.exitProcess(1)
}
