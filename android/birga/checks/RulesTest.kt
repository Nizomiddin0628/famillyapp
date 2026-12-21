// Checks of the rules and of the screen-time arithmetic (Rules.kt has no Android in it, so they run
// on any computer with the Kotlin compiler; they are not part of the app):
//   kotlinc app/src/main/java/uz/famillyapp/child/Rules.kt checks/RulesTest.kt -d out
//   kotlin -cp out RulesTestKt
import uz.famillyapp.child.*
import java.time.*

var failed = 0
fun check(name: String, ok: Boolean) { if (!ok) { failed++; println("FAIL: $name") } else println("ok: $name") }

fun at(text: String): Long = OffsetDateTime.parse(text).toInstant().toEpochMilli()

fun main() {
    val open = setOf("launcher", "uz.famillyapp.child", "com.android.settings")
    val noon = at("2026-12-01T12:00:00+05:00")
    val base = Rules(3, "2026-12-01", "Asia/Tashkent", 120, 30, null, setOf("yt"), setOf("school"))

    check("today in Tashkent just after local midnight", Decider.today("Asia/Tashkent", at("2026-11-30T19:30:00Z")) == "2026-12-01")
    check("day start", Decider.dayStart("Asia/Tashkent", noon) == at("2026-12-01T00:00:00+05:00"))
    check("unknown zone falls back", Decider.today("Mars/Olympus", noon) == "2026-12-01")
    check("parse Z", Decider.parseTime("2026-12-01T10:00:00Z") == at("2026-12-01T15:00:00+05:00"))
    check("parse fraction and offset", Decider.parseTime("2026-12-01T15:00:00.123456+05:00") == at("2026-12-01T10:00:00Z") + 123)
    check("parse garbage", Decider.parseTime("soon") == null && Decider.parseTime("") == null)

    check("limit with today's bonus", Decider.limitSeconds(base, noon) == 150 * 60)
    check("yesterday's bonus is not carried over", Decider.limitSeconds(base.copy(date = "2026-11-30"), noon) == 120 * 60)
    check("no limit", Decider.limitSeconds(base.copy(dailyLimitMinutes = null), noon) == null)

    check("location off closes an app", Decider.decide(base, "game", open, noon, 0, locationOk = false) == Block.LOCATION_OFF)
    check("location off closes it with no rules yet", Decider.decide(null, "game", open, noon, 0, locationOk = false) == Block.LOCATION_OFF)
    check("location off keeps settings open to switch it on", Decider.decide(base, "com.android.settings", open, noon, 0, locationOk = false) == Block.NONE)
    check("location off keeps Birga open", Decider.decide(base, "uz.famillyapp.child", open, noon, 0, locationOk = false) == Block.NONE)
    check("location never set up: nothing asked", LocationGuard.lost(false, false, false, false, false, false, false).isEmpty())
    check("all location on", LocationGuard.lost(true, true, true, true, true, true, true).isEmpty())
    check("switch off", LocationGuard.lost(false, true, true, true, true, true, true) == listOf("location"))
    check("permission taken away", LocationGuard.lost(true, false, false, false, true, true, true) == listOf("location_permission"))
    check("precise turned to approximate", LocationGuard.lost(true, true, false, true, true, true, true) == listOf("location_precise"))
    check("all the time turned to while open", LocationGuard.lost(true, true, true, false, true, true, true) == listOf("location_always"))
    check("never had all the time: not asked", LocationGuard.lost(true, true, true, false, true, true, false).isEmpty())
    check("no rules yet: nothing blocked", Decider.decide(null, "yt", open, noon, 99999) == Block.NONE)
    check("blocked app", Decider.decide(base, "yt", open, noon, 0) == Block.APP)
    check("home screen never blocked", Decider.decide(base.copy(blocked = setOf("launcher"), lockedUntil = noon + 1000), "launcher", open, noon, 99999) == Block.NONE)
    check("under the limit", Decider.decide(base, "game", open, noon, 150 * 60 - 1) == Block.NONE)
    check("limit reached", Decider.decide(base, "game", open, noon, 150 * 60) == Block.TIME_UP)
    check("always-allowed app ignores the limit", Decider.decide(base, "school", open, noon, 99999) == Block.NONE)
    check("lock closes an ordinary app", Decider.decide(base.copy(lockedUntil = noon + 60_000), "game", open, noon, 0) == Block.LOCKED)
    check("lock closes an always-allowed app too", Decider.decide(base.copy(lockedUntil = noon + 60_000), "school", open, noon, 0) == Block.LOCKED)
    check("lock over", Decider.decide(base.copy(lockedUntil = noon - 1), "game", open, noon, 0) == Block.NONE)
    check("limit 0 blocks at once", Decider.decide(base.copy(dailyLimitMinutes = 0, bonusMinutes = 0), "game", open, noon, 0) == Block.TIME_UP)
    check("blocked beats lock text", Decider.decide(base.copy(lockedUntil = noon + 60_000), "yt", open, noon, 0) == Block.APP)

    check("counts ordinary app", Decider.counts(base, "game", open))
    check("does not count always-allowed, blocked, open", !Decider.counts(base, "school", open) && !Decider.counts(base, "yt", open) && !Decider.counts(base, "launcher", open))
    check("counts before rules arrive", Decider.counts(null, "game", open) && !Decider.counts(null, "launcher", open))

    // --- Screen time from Android's record ---
    fun e(type: Int, app: String, activity: String, second: Int) = AppEvent(type, app, activity, second * 1000L)
    val R = UsageMath.RESUMED; val P = UsageMath.PAUSED; val S = UsageMath.STOPPED
    check("open and close", UsageMath.perApp(listOf(e(R, "yt", "Main", 10), e(P, "yt", "Main", 70)), null) == mapOf("yt" to 60_000L))
    check("still open now", UsageMath.perApp(listOf(e(R, "yt", "Main", 10)), 40_000) == mapOf("yt" to 30_000L))
    check("still open but the screen is off", UsageMath.perApp(listOf(e(R, "yt", "Main", 10)), null).isEmpty())
    check("another app comes up without a pause in between",
        UsageMath.perApp(listOf(e(R, "yt", "Main", 0), e(R, "game", "Play", 30), e(P, "yt", "Main", 31), e(P, "game", "Play", 50)), null)
            == mapOf("yt" to 30_000L, "game" to 20_000L))
    check("moving between two screens of one app does not stop the count (new one first)",
        UsageMath.perApp(listOf(e(R, "yt", "Main", 0), e(R, "yt", "Video", 20), e(P, "yt", "Main", 21), e(S, "yt", "Main", 22), e(P, "yt", "Video", 60)), null)
            == mapOf("yt" to 60_000L))
    check("moving between two screens of one app (old one leaves first)",
        UsageMath.perApp(listOf(e(R, "yt", "Main", 0), e(P, "yt", "Main", 20), e(R, "yt", "Video", 21), e(P, "yt", "Video", 60)), null)
            == mapOf("yt" to 59_000L))
    check("screen off ends the stretch",
        UsageMath.perApp(listOf(e(R, "yt", "Main", 0), e(UsageMath.SCREEN_OFF, "android", "", 15), e(P, "yt", "Main", 500)), null) == mapOf("yt" to 15_000L))
    check("phone switched off and on again",
        UsageMath.perApp(listOf(e(R, "yt", "Main", 0), e(UsageMath.SHUTDOWN, "android", "", 10), e(UsageMath.STARTUP, "android", "", 5000), e(R, "game", "Play", 5010)), 5_030_000)
            == mapOf("yt" to 10_000L, "game" to 20_000L))
    check("a missed end is cut at six hours",
        UsageMath.perApp(listOf(e(R, "yt", "Main", 0), e(P, "yt", "Main", 10 * 3600)), null) == mapOf("yt" to UsageMath.MAX_STRETCH_MS))
    check("pause of an app that is not on top changes nothing",
        UsageMath.perApp(listOf(e(R, "yt", "Main", 0), e(P, "game", "Play", 5), e(P, "yt", "Main", 9)), null) == mapOf("yt" to 9_000L))

    check("true time before any answer = phone clock", TrueTime.now(1000, 50) == 1000L)
    TrueTime.learn(5_000_000, 100)
    check("true time follows the server, not the phone clock", TrueTime.now(999, 160) == 5_000_060L)
    check("true time after a restart of the phone = phone clock", TrueTime.now(777, 10) == 777L)

    // Own app limits, the browser and YouTube filters, study time.
    val web = base.copy(alwaysAllowed = setOf("school", "chrome"), appLimits = mapOf("game" to 20), webFilter = true, youtubeFilter = true)
    check("own limit not used up", Decider.decide(web, "game", open, noon, 0, usedInApp = 19 * 60) == Block.NONE)
    check("own limit used up", Decider.decide(web, "game", open, noon, 0, usedInApp = 20 * 60) == Block.APP_TIME_UP)
    check("own limit does not touch other apps", Decider.decide(web, "chess", open, noon, 0, usedInApp = 9999) == Block.NONE)
    check("daily limit still closes an app with its own limit", Decider.decide(web, "game", open, noon, 150 * 60, usedInApp = 0) == Block.TIME_UP)
    check("YouTube closed by its filter", Decider.decide(web, "com.google.android.youtube", open, noon, 0) == Block.YOUTUBE)
    check("YouTube open without the filter", Decider.decide(web.copy(youtubeFilter = false), "com.google.android.youtube", open, noon, 0) == Block.NONE)
    check("browser closed by the site filter, even when always allowed", Decider.decide(web, "chrome", open, noon, 0, setOf("chrome")) == Block.WEB)
    check("browser open without the filter", Decider.decide(web.copy(webFilter = false), "chrome", open, noon, 0, setOf("chrome")) == Block.NONE)
    check("a blocked browser stays blocked", Decider.decide(web.copy(blocked = setOf("chrome")), "chrome", open, noon, 0, setOf("chrome")) == Block.APP)
    check("Birga's lessons count toward the daily limit", Decider.decide(web, Decider.WEB_APP, open, noon, 150 * 60) == Block.TIME_UP)
    check("lock closes Birga's lessons", Decider.decide(web.copy(lockedUntil = noon + 60_000), Decider.WEB_APP, open, noon, 0) == Block.LOCKED)
    val study = web.copy(studyUntil = noon + 45 * 60_000, studyApps = setOf("duolingo"))
    check("study: other apps closed", Decider.decide(study, "game", open, noon, 0) == Block.STUDY)
    check("study: study app open", Decider.decide(study, "duolingo", open, noon, 0) == Block.NONE)
    check("study: Birga's lessons open even after the daily limit", Decider.decide(study, Decider.WEB_APP, open, noon, 999 * 60) == Block.NONE)
    check("study: always-allowed app open", Decider.decide(study, "school", open, noon, 0) == Block.NONE)
    check("study: calls and home screen open", Decider.decide(study, "launcher", open, noon, 0) == Block.NONE)
    check("study: a blocked app stays blocked", Decider.decide(study.copy(blocked = setOf("duolingo")), "duolingo", open, noon, 0) == Block.APP)
    check("study over: back to the usual rules", Decider.decide(study, "game", open, noon + 46 * 60_000, 0) == Block.NONE)
    check("study time in a study app is not counted", !Decider.adds(study, "duolingo", open, noon))
    check("study time in Birga's lessons is not counted", !Decider.adds(study, Decider.WEB_APP, open, noon))
    check("Birga's lessons are counted outside study time", Decider.adds(web, Decider.WEB_APP, open, noon))
    check("Birga's games close in study time", Decider.decide(study, Decider.GAMES_APP, open, noon, 0) == Block.STUDY)
    check("lock closes Birga's games", Decider.decide(web.copy(lockedUntil = noon + 60_000), Decider.GAMES_APP, open, noon, 0) == Block.LOCKED)
    check("Birga's games count toward the daily limit", Decider.adds(web, Decider.GAMES_APP, open, noon) && Decider.decide(web, Decider.GAMES_APP, open, noon, 150 * 60) == Block.TIME_UP)
    check("Soʻz yodlash stays open in study time", Decider.decide(study, Decider.WORDS_APP, open, noon, 0) == Block.NONE)
    check("study time is not counted for words", !Decider.adds(study, Decider.WORDS_APP, open, noon))
    check("lock closes Soʻz yodlash", Decider.decide(web.copy(lockedUntil = noon + 60_000), Decider.WORDS_APP, open, noon, 0) == Block.LOCKED)
    check("Soʻz yodlash counts toward the daily limit", Decider.adds(web, Decider.WORDS_APP, open, noon) && Decider.decide(web, Decider.WORDS_APP, open, noon, 150 * 60) == Block.TIME_UP)
    check("Tillar stays open in study time", Decider.decide(study, Decider.LANGUAGES_APP, open, noon, 0) == Block.NONE)
    check("study time is not counted for lessons", !Decider.adds(study, Decider.LANGUAGES_APP, open, noon))
    check("lock closes Tillar", Decider.decide(web.copy(lockedUntil = noon + 60_000), Decider.LANGUAGES_APP, open, noon, 0) == Block.LOCKED)

    println(if (failed == 0) "ALL OK" else "FAILED: $failed")
    if (failed != 0) kotlin.system.exitProcess(1)
}
