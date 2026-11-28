package uz.famillyapp.probe

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * One screen for the whole test: permissions, the apps to block, the on/off switch and the
 * report the 24-hour test is judged by. Built in code without layouts or libraries on purpose.
 */
class MainActivity : Activity() {

    private lateinit var permissionsBox: LinearLayout
    private lateinit var toggle: Button
    private lateinit var reportView: TextView
    private lateinit var appsBox: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val scroll = ScrollView(this).apply { fitsSystemWindows = true }
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(16), dp(20), dp(32))
        }
        scroll.addView(page)
        setContentView(scroll)

        page.addView(text("Bloklash sinovi", 24f, bold = true))
        page.addView(text(deviceLine(), 13f, color = "#5C6278"))

        page.addView(heading("1. Ruxsatlar"))
        permissionsBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        page.addView(permissionsBox)

        page.addView(heading("2. Himoya"))
        toggle = button("") { onToggle() }
        page.addView(toggle)

        page.addView(heading("3. Qaysi ilovalar bloklansin"))
        page.addView(text("Belgilangan ilova ochilishi bilan yopiladi.", 13f, color = "#5C6278"))
        appsBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        page.addView(appsBox)

        page.addView(heading("4. Sinov natijasi"))
        reportView = text("", 14f).apply { setTextIsSelectable(true) }
        page.addView(reportView)
        page.addView(button("Jurnalni yuborish") { shareJournal() })
        page.addView(button("Natijani yangilash") { refresh() })
        page.addView(button("Jurnalni tozalash") {
            ProbeLog.clear(this)
            refresh()
        })

        fillApps()
    }

    override fun onResume() {
        super.onResume()
        // If Android or the phone maker killed the service, opening the probe brings it back
        // (and the journal records how long it was gone).
        if (Prefs.enabled(this) && !BlockService.isRunning && ready()) {
            BlockService.start(this, "probe opened")
        }
        refresh()
    }

    private fun ready() = Permissions.hasUsageAccess(this) && Permissions.hasOverlay(this)

    private fun refresh() {
        permissionsBox.removeAllViews()
        permissionRow("Foydalanish ma'lumoti (qaysi ilova ochiq)", Permissions.hasUsageAccess(this)) {
            open(Permissions.usageAccessScreen())
        }
        permissionRow("Boshqa ilovalar ustida ko'rsatish", Permissions.hasOverlay(this)) {
            open(Permissions.overlayScreen(this))
        }
        if (Build.VERSION.SDK_INT >= 33) {
            permissionRow("Bildirishnomalar", Permissions.hasNotifications(this)) {
                requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
            }
        }
        permissionRow("Batareya cheklovisiz ishlash", Permissions.ignoresBatteryLimits(this)) {
            open(Permissions.batteryScreen(this))
        }
        permissionRow("Avtoishga tushirish (Xiaomi, Tecno va boshqalar)", null) {
            open(Permissions.autostartScreen(this))
        }
        if (Permissions.isXiaomi()) {
            permissionRow("Xiaomi: fonda qalqib chiquvchi oynalar", null) {
                open(Permissions.xiaomiOtherPermissions(this))
            }
        }

        val on = Prefs.enabled(this)
        toggle.text = if (on) "Himoyani o'chirish" else "Himoyani yoqish"
        reportView.text = Report.build(ProbeLog.lines(this), deviceLine(), on, BlockService.isRunning)
    }

    private fun onToggle() {
        if (Prefs.enabled(this)) {
            Prefs.setEnabled(this, false)
            BlockService.stop(this)
        } else {
            if (!ready()) {
                Toast.makeText(this, "Avval 1-bo'limdagi birinchi ikki ruxsatni yoqing", Toast.LENGTH_LONG).show()
                return
            }
            if (Prefs.blocked(this).isEmpty()) {
                Toast.makeText(this, "3-bo'limda kamida bitta ilovani belgilang", Toast.LENGTH_LONG).show()
                return
            }
            Prefs.setEnabled(this, true)
            BlockService.start(this, "user")
        }
        toggle.postDelayed({ refresh() }, 500)
    }

    @Suppress("DEPRECATION")
    private fun fillApps() {
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = packageManager.queryIntentActivities(launcher, 0)
            .map { it.activityInfo.packageName to it.loadLabel(packageManager).toString() }
            .filter { it.first != packageName }
            .distinctBy { it.first }
            .sortedBy { it.second.lowercase(Locale.ROOT) }
        val chosen = Prefs.blocked(this).toMutableSet()
        for ((pkg, label) in apps) {
            appsBox.addView(CheckBox(this).apply {
                text = "$label\n$pkg"
                textSize = 14f
                isChecked = pkg in chosen
                setPadding(dp(4), dp(6), 0, dp(6))
                setOnCheckedChangeListener { _, checked ->
                    if (checked) chosen.add(pkg) else chosen.remove(pkg)
                    Prefs.setBlocked(this@MainActivity, chosen)
                }
            })
        }
    }

    private fun shareJournal() {
        val lines = ProbeLog.lines(this)
        val body = Report.build(lines, deviceLine(), Prefs.enabled(this), BlockService.isRunning) +
            "\n\n--- Jurnal (oxirgi ${minOf(lines.size, 400)} qator) ---\n" +
            lines.takeLast(400).joinToString("\n")
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, body)
        startActivity(Intent.createChooser(send, "Jurnalni yuborish"))
    }

    private fun open(intent: Intent) {
        try {
            startActivity(intent)
        } catch (e: Exception) {
            try {
                startActivity(Permissions.appDetailsScreen(this))
            } catch (ignored: Exception) {
                Toast.makeText(this, "Bu telefonda bunday sozlama topilmadi", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun deviceLine(): String =
        "${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})"

    // --- Small view helpers --------------------------------------------------------------

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun text(value: String, size: Float, bold: Boolean = false, color: String = "#121735"): TextView =
        TextView(this).apply {
            text = value
            textSize = size
            setTextColor(Color.parseColor(color))
            if (bold) setTypeface(typeface, Typeface.BOLD)
            setPadding(0, dp(2), 0, dp(2))
        }

    private fun heading(value: String): TextView =
        text(value, 18f, bold = true).apply { setPadding(0, dp(20), 0, dp(6)) }

    private fun button(label: String, onClick: () -> Unit): Button =
        Button(this).apply {
            text = label
            isAllCaps = false
            setOnClickListener { onClick() }
        }

    /** [granted] null = the phone cannot tell us, so no tick is shown. */
    private fun permissionRow(label: String, granted: Boolean?, onOpen: () -> Unit) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(4), 0, dp(4))
        }
        val mark = when (granted) {
            true -> "✓  "
            false -> "✗  "
            null -> "•  "
        }
        val color = when (granted) {
            true -> "#086B61"
            false -> "#B42318"
            null -> "#5C6278"
        }
        row.addView(
            text(mark + label, 15f, color = color),
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f),
        )
        if (granted != true) {
            row.addView(button("Ochish") { onOpen() })
        }
        permissionsBox.addView(row)
    }
}

/** Turns the journal into the numbers the test is judged by. */
object Report {
    private val timeFormat = SimpleDateFormat(ProbeLog.TIME_PATTERN, Locale.US)
    private val shortFormat = SimpleDateFormat("dd.MM HH:mm", Locale.US)
    private val delayPattern = Regex("ms=(-?\\d+)")
    private const val GAP_MS = 2 * 60_000L

    private data class Entry(val time: Long, val type: String, val details: String)

    fun build(lines: List<String>, device: String, enabled: Boolean, running: Boolean): String {
        val entries = lines.mapNotNull(::parse)
        val out = StringBuilder()
        out.appendLine("Telefon: $device")
        out.appendLine("Himoya: " + if (!enabled) "o'chirilgan" else if (running) "yoqilgan, xizmat ishlayapti" else "yoqilgan, lekin xizmat ishlamayapti")
        if (entries.isEmpty()) {
            out.append("Jurnal hali bo'sh.")
            return out.toString()
        }

        val first = entries.first().time
        val last = entries.last().time
        out.appendLine("Sinov davri: ${shortFormat.format(Date(first))} – ${shortFormat.format(Date(last))} (${hours(last - first)})")

        val delays = entries.filter { it.type == "BLOCK" }
            .mapNotNull { delayPattern.find(it.details)?.groupValues?.get(1)?.toLongOrNull() }
            .filter { it in 0..60_000 } // an app already open before protection was turned on is not a delay
        if (delays.isEmpty()) {
            out.appendLine("Bloklash: hali bo'lmagan")
        } else {
            val within = delays.count { it <= 1_000 }
            out.appendLine("Bloklash: ${delays.size} marta, o'rtacha ${delays.average().toLong()} ms, eng uzoq ${delays.max()} ms")
            out.appendLine("1 soniya ichida: $within / ${delays.size}" + if (within == delays.size) " (mezon bajarildi)" else "")
        }

        // Downtime: from the last sign of a run that was not stopped by the user to the next START.
        val gaps = mutableListOf<Pair<Long, Long>>()
        var lastSeen: Long? = null
        var stoppedByUser = false
        var restarts = 0
        for (entry in entries) {
            when (entry.type) {
                "START" -> {
                    val seen = lastSeen
                    if (seen != null && !stoppedByUser) {
                        restarts++
                        if (entry.time - seen > GAP_MS) gaps.add(seen to entry.time)
                    }
                    stoppedByUser = false
                    lastSeen = entry.time
                }
                "ALIVE", "BLOCK" -> lastSeen = entry.time
                "USER_STOP" -> {
                    stoppedByUser = true
                    lastSeen = null
                }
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
