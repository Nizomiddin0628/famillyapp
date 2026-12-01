package uz.famillyapp.child

import android.app.Activity
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * The child's home screen: today's screen time, whether protection is on, and the page that
 * says what the parents see. It also decides which screen comes first: pairing, permissions or this one.
 */
class MainActivity : Activity() {

    private val handler = Handler(Looper.getMainLooper())
    private lateinit var hello: TextView
    private lateinit var usedView: TextView
    private lateinit var limitView: TextView
    private lateinit var leftView: TextView
    private lateinit var bonusView: TextView
    private lateinit var bar: ProgressBar
    private lateinit var stateView: TextView
    private lateinit var contactView: TextView

    private val refresher = object : Runnable {
        override fun run() {
            refresh()
            handler.postDelayed(this, 2_000L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val page = Ui.page(this)

        hello = Ui.label(this, "", 24f, heading = true)
        page.addView(hello)
        page.addView(Ui.gap(this, 16))

        val time = Ui.card(this, radiusDp = 28)
        time.addView(Ui.label(this, getString(R.string.time_card_title), 14f, R.color.text_second, weight = 500))
        usedView = Ui.label(this, "", 34f, heading = true).apply { setPadding(0, Ui.dp(this@MainActivity, 6), 0, 0) }
        time.addView(usedView)
        limitView = Ui.label(this, "", 15f, R.color.text_second)
        time.addView(limitView)
        bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 1000
            progressTintList = getColorStateList(R.color.brand)
            progressBackgroundTintList = getColorStateList(R.color.brand_tint)
        }
        time.addView(
            bar,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 10)).apply {
                topMargin = Ui.dp(this@MainActivity, 14)
                bottomMargin = Ui.dp(this@MainActivity, 10)
            },
        )
        leftView = Ui.label(this, "", 16f, weight = 600)
        time.addView(leftView)
        bonusView = Ui.label(this, "", 14f, R.color.text_second)
        time.addView(bonusView)
        page.addView(time)
        page.addView(Ui.gap(this, 12))

        val state = Ui.card(this, R.color.teal_tint)
        stateView = Ui.label(this, "", 16f, weight = 600)
        state.addView(stateView)
        contactView = Ui.label(this, "", 13f, R.color.text_second).apply { setPadding(0, Ui.dp(this@MainActivity, 4), 0, 0) }
        state.addView(contactView)
        page.addView(state)
        page.addView(Ui.gap(this, 12))

        page.addView(Ui.button(this, getString(R.string.about_button)) { startActivity(Intent(this, AboutActivity::class.java)) })
        page.addView(Ui.gap(this, 10))
        page.addView(Ui.button(this, getString(R.string.perms_button), primary = false) {
            startActivity(Intent(this, SetupActivity::class.java).putExtra(SetupActivity.EXTRA_REVIEW, true))
        })

        // Until the pilot is over the journal is how we learn what each phone model does to the service.
        page.addView(Ui.gap(this, 24))
        page.addView(Ui.label(this, getString(R.string.testing_title), 13f, R.color.text_second, weight = 600))
        page.addView(Ui.gap(this, 6))
        page.addView(Ui.button(this, getString(R.string.journal_button), primary = false) { shareJournal() })
        page.addView(Ui.gap(this, 10))
        page.addView(
            Ui.label(this, getString(R.string.version_line, Config.APP_VERSION), 12f, R.color.text_second).apply {
                gravity = Gravity.CENTER
            },
        )
    }

    override fun onResume() {
        super.onResume()
        when {
            // The other screen takes this one's place (and comes back here when it is done),
            // so Back on it leaves the app instead of landing here and being sent away again.
            Store.status(this) != Store.ACTIVE -> {
                startActivity(Intent(this, PairActivity::class.java))
                finish()
                return
            }
            !Permissions.complete(this) || !Store.getFlag(this, Store.SETUP_SEEN) -> {
                startActivity(Intent(this, SetupActivity::class.java))
                finish()
                return
            }
        }
        // If Android or the phone maker killed the service, opening the app brings it back.
        if (!GuardService.isRunning) GuardService.start(this, "app opened")
        HeartbeatReceiver.schedule(this)
        Sync.rules(this)
        handler.post(refresher)
    }

    override fun onPause() {
        handler.removeCallbacks(refresher)
        super.onPause()
    }

    private fun refresh() {
        if (Store.status(this) != Store.ACTIVE) {
            // A parent disconnected the phone while this screen was open.
            handler.removeCallbacks(refresher)
            startActivity(Intent(this, PairActivity::class.java))
            finish()
            return
        }
        hello.text = getString(R.string.home_hello, Store.childName(this))
        val rules = Store.rules(this)
        val now = TrueTime.now(System.currentTimeMillis(), SystemClock.elapsedRealtime())
        val used = if (GuardService.isRunning) GuardService.usedSeconds else 0
        usedView.text = duration(used)

        val limit = rules?.let { Decider.limitSeconds(it, now) }
        val locked = rules?.lockedUntil?.takeIf { it > now }
        if (limit == null) {
            limitView.text = getString(R.string.time_no_limit)
            bar.progress = 0
            leftView.text = ""
        } else {
            limitView.text = getString(R.string.time_of_limit, duration(limit))
            bar.progress = if (limit == 0) 1000 else (used.toLong() * 1000 / limit).toInt().coerceIn(0, 1000)
            val left = limit - used
            leftView.text = if (left > 0) getString(R.string.time_left, duration(left)) else getString(R.string.time_up)
            leftView.setTextColor(getColor(if (left > 0) R.color.text else R.color.danger))
        }
        val bonus = if (rules != null && rules.date == Decider.today(rules.zone, now)) rules.bonusMinutes else 0
        bonusView.text = if (bonus > 0) getString(R.string.time_bonus, bonus) else ""

        stateView.text = when {
            !GuardService.isRunning -> getString(R.string.state_service_off)
            rules == null -> getString(R.string.state_no_rules)
            locked != null -> getString(R.string.state_locked, clock(locked, rules.zone))
            else -> getString(R.string.state_on)
        }
        val contact = Store.getLong(this, Store.LAST_CONTACT)
        contactView.text = if (contact == 0L) {
            getString(R.string.last_contact_never)
        } else {
            getString(R.string.last_contact, SimpleDateFormat("dd.MM HH:mm", Locale.US).format(Date(contact)))
        }
    }

    private fun duration(seconds: Int): String {
        val minutes = seconds / 60
        return if (minutes >= 60) {
            getString(R.string.duration_hours, minutes / 60, minutes % 60)
        } else {
            getString(R.string.duration_minutes, minutes)
        }
    }

    private fun clock(time: Long, zone: String): String {
        val format = SimpleDateFormat("HH:mm", Locale.US)
        format.timeZone = java.util.TimeZone.getTimeZone(Decider.zoneOf(zone))
        return format.format(Date(time))
    }

    private fun deviceLine(): String =
        "${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}), ilova ${Config.APP_VERSION}"

    private fun shareJournal() {
        val lines = Journal.lines(this)
        val body = Report.build(lines, deviceLine(), GuardService.isRunning) +
            "\n\n--- Jurnal (oxirgi ${minOf(lines.size, 400)} qator) ---\n" +
            lines.takeLast(400).joinToString("\n")
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, body)
        startActivity(Intent.createChooser(send, getString(R.string.journal_button)))
    }
}

/** Turns the journal into the numbers the 24-hour test is judged by. */
object Report {
    private val timeFormat = SimpleDateFormat(Journal.TIME_PATTERN, Locale.US)
    private val shortFormat = SimpleDateFormat("dd.MM HH:mm", Locale.US)
    private val delayPattern = Regex("ms=(-?\\d+)")
    private const val GAP_MS = 2 * 60_000L

    private data class Entry(val time: Long, val type: String, val details: String)

    fun build(lines: List<String>, device: String, running: Boolean): String {
        val entries = lines.mapNotNull(::parse)
        val out = StringBuilder()
        out.appendLine("Telefon: $device")
        out.appendLine("Himoya: " + if (running) "xizmat ishlayapti" else "xizmat ishlamayapti")
        if (entries.isEmpty()) {
            out.append("Jurnal hali bo'sh.")
            return out.toString()
        }

        val first = entries.first().time
        val last = entries.last().time
        out.appendLine("Sinov davri: ${shortFormat.format(Date(first))} – ${shortFormat.format(Date(last))} (${hours(last - first)})")

        // Only a blocked app that was just opened measures the speed; "time is up" and "locked"
        // also close apps that have been open for a while.
        val delays = entries.filter { it.type == "BLOCK" && it.details.contains("why=app") }
            .mapNotNull { delayPattern.find(it.details)?.groupValues?.get(1)?.toLongOrNull() }
            .filter { it in 0..60_000 } // an app already open when it became blocked is not a delay
        if (delays.isEmpty()) {
            out.appendLine("Yopiq ilovani bloklash: hali bo'lmagan")
        } else {
            val within = delays.count { it <= 1_000 }
            val fast = delays.count { it <= 300 }
            out.appendLine("Yopiq ilovani bloklash: ${delays.size} marta, o'rtacha ${delays.average().toLong()} ms, eng uzoq ${delays.max()} ms")
            out.appendLine("0,3 soniya ichida: $fast / ${delays.size}; 1 soniya ichida: $within / ${delays.size}")
        }
        val others = entries.count { it.type == "BLOCK" && !it.details.contains("why=app") }
        if (others > 0) out.appendLine("Vaqt tugashi yoki qulf bo'yicha bloklash: $others marta")

        // Downtime: from the last sign of a run to the next START.
        val gaps = mutableListOf<Pair<Long, Long>>()
        var lastSeen: Long? = null
        var restarts = 0
        for (entry in entries) {
            when (entry.type) {
                "START" -> {
                    val seen = lastSeen
                    if (seen != null) {
                        restarts++
                        if (entry.time - seen > GAP_MS) gaps.add(seen to entry.time)
                    }
                    lastSeen = entry.time
                }
                "ALIVE", "BLOCK" -> lastSeen = entry.time
                "UNPAIRED" -> lastSeen = null
            }
        }
        out.appendLine("Xizmat qayta ishga tushgan: $restarts marta")
        if (gaps.isEmpty()) {
            out.appendLine("Xizmat to'xtab qolgan vaqt: yo'q")
        } else {
            out.appendLine("Xizmat to'xtab qolgan vaqtlar:")
            for ((from, to) in gaps) {
                out.appendLine("  ${shortFormat.format(Date(from))} – ${shortFormat.format(Date(to))} (${minutes(to - from)})")
            }
        }
        val lost = entries.count { it.type == "PERMISSION" && it.details.startsWith("lost") }
        if (lost > 0) out.appendLine("Ruxsat o'chirilgan: $lost marta")
        val errors = entries.count { it.type == "ERROR" }
        if (errors > 0) out.appendLine("Xatolar: $errors (jurnalda ERROR qatorlari)")
        return out.toString().trimEnd()
    }

    private fun parse(line: String): Entry? {
        val parts = line.split('|', limit = 3)
        if (parts.size < 2) return null
        val time = try {
            timeFormat.parse(parts[0])?.time
        } catch (e: Exception) {
            null
        } ?: return null
        return Entry(time, parts[1], parts.getOrElse(2) { "" })
    }

    private fun minutes(ms: Long) = "${ms / 60_000} daq"

    private fun hours(ms: Long): String {
        val h = ms / 3_600_000
        val m = (ms % 3_600_000) / 60_000
        return "$h soat $m daq"
    }
}
