package uz.famillyapp.child

import uz.famillyapp.BaseActivity
import uz.famillyapp.R
import uz.famillyapp.Ui

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.MediaStore
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * The child's home screen: today's screen time, today's tasks, the points, the SOS button and the
 * page that says what the parents see. It also decides which screen comes first: pairing,
 * permissions or this one.
 */
class MainActivity : BaseActivity() {

    private companion object {
        const val REQUEST_PHOTO = 7
        const val ASK_CAMERA = 8
        /** The permissions screen is shown again once when a version asks for something new (0.2: location). */
        const val SETUP_VERSION = 2L
    }

    private val handler = Handler(Looper.getMainLooper())
    private lateinit var hello: TextView
    private lateinit var usedView: TextView
    private lateinit var limitView: TextView
    private lateinit var leftView: TextView
    private lateinit var bonusView: TextView
    private lateinit var bar: ProgressBar
    private lateinit var tasksBox: LinearLayout
    private lateinit var pointsView: TextView
    private lateinit var nextRewardView: TextView
    private lateinit var sosButton: TextView
    private lateinit var stateView: TextView
    private lateinit var contactView: TextView
    private var shownLists = ""
    private var listsAskedAt = 0L
    private var sosBusy = false
    /** The task whose photo waits for the camera permission. */
    private var waitingPhoto: Pair<TaskItem, String>? = null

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

        // --- Screen time ---
        val time = Ui.card(this, radiusDp = 28)
        time.addView(Ui.label(this, getString(R.string.time_card_title), 14f, R.color.text_second, weight = 500))
        usedView = Ui.label(this, "", 34f, heading = true).apply { setPadding(0, Ui.dp(this@MainActivity, 6), 0, 0) }
        time.addView(usedView)
        limitView = Ui.label(this, "", 15f, R.color.text_second)
        time.addView(limitView)
        bar = progress(R.color.brand, R.color.brand_tint)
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
        page.addView(Ui.gap(this, 20))

        // --- Today's tasks ---
        page.addView(Ui.label(this, getString(R.string.tasks_title), 19f, heading = true))
        page.addView(Ui.gap(this, 10))
        tasksBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        page.addView(tasksBox)
        page.addView(Ui.gap(this, 10))

        // --- Points ---
        val points = Ui.card(this, R.color.saffron_tint, radiusDp = 28)
        Ui.tap(points, 28) { startActivity(Intent(this@MainActivity, RewardsActivity::class.java)) }
        points.addView(Ui.label(this, getString(R.string.points_title), 14f, R.color.text_second, weight = 500))
        pointsView = Ui.label(this, "0", 34f, heading = true)
        points.addView(pointsView)
        nextRewardView = Ui.label(this, "", 15f)
        points.addView(nextRewardView)
        points.addView(Ui.gap(this, 6))
        points.addView(Ui.label(this, getString(R.string.points_open) + "  ›", 14f, R.color.brand, weight = 600))
        page.addView(points)
        page.addView(Ui.gap(this, 12))

        // --- SOS ---
        sosButton = Ui.label(this, getString(R.string.sos_button), 30f, R.color.on_brand, heading = true, weight = 800).apply {
            gravity = Gravity.CENTER
            minHeight = Ui.dp(this@MainActivity, 72)
            background = Ui.rounded(this@MainActivity, R.color.danger, 22)
            Ui.tap(this, 22, onDark = true) { askSos() }
        }
        page.addView(sosButton)
        page.addView(
            Ui.label(this, getString(R.string.sos_hint), 13f, R.color.text_second).apply {
                gravity = Gravity.CENTER
                setPadding(0, Ui.dp(this@MainActivity, 6), 0, 0)
            },
        )
        page.addView(Ui.gap(this, 16))

        // --- Protection ---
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
        if (uz.famillyapp.Dev.on(this)) {
            page.addView(Ui.button(this, getString(R.string.dev_button), primary = false) { uz.famillyapp.Dev.toParent(this) })
            page.addView(Ui.gap(this, 10))
        }
        page.addView(
            Ui.label(this, getString(R.string.version_line, Config.APP_VERSION), 12f, R.color.text_second).apply {
                gravity = Gravity.CENTER
            },
        )
        ChildMenu.show(this, page, ChildMenu.TODAY)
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
            !Permissions.complete(this) || Store.getLong(this, Store.SETUP_VERSION) < SETUP_VERSION -> {
                startActivity(Intent(this, SetupActivity::class.java).putExtra(SetupActivity.EXTRA_VERSION, SETUP_VERSION))
                finish()
                return
            }
        }
        // Push: the token goes with the next heartbeat.
        uz.famillyapp.lib.Push.refresh(this)
        // If Android or the phone maker killed the service, opening the app brings it back.
        if (!GuardService.isRunning) GuardService.start(this, "app opened")
        HeartbeatReceiver.schedule(this)
        Sync.rules(this)
        listsAskedAt = 0L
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

        val uptime = SystemClock.elapsedRealtime()
        if (listsAskedAt == 0L || uptime - listsAskedAt >= Config.LISTS_EVERY_MS) {
            listsAskedAt = uptime
            Sync.lists(this) { runOnUiThread { showLists() } }
        }
        showLists()
    }

    // --- Tasks and points ------------------------------------------------------------------------

    /** Draws the tasks and the points again, only when something changed (the list keeps its place). */
    private fun showLists() {
        val tasksJson = Store.getString(this, Store.TASKS)
        val rewardsJson = Store.getString(this, Store.REWARDS)
        val waiting = Queues.items(this, Queues.SUBMISSIONS).map { it.optString("task") }.toSet()
        val key = tasksJson + "|" + rewardsJson + "|" + waiting.sorted().joinToString(",")
        if (key == shownLists) return
        shownLists = key

        val list = Queues.parse(tasksJson)
        val day = list?.optString("date").orEmpty()
        val tasks = Lists.tasks(list)
        tasksBox.removeAllViews()
        if (tasks.isEmpty()) {
            val empty = Ui.card(this)
            empty.addView(Ui.label(this, getString(R.string.tasks_empty), 15f, R.color.text_second))
            tasksBox.addView(empty)
        }
        for (task in tasks) {
            tasksBox.addView(taskCard(task, day, task.id in waiting))
            tasksBox.addView(Ui.gap(this, 10))
        }

        val rewards = Queues.parse(rewardsJson)
        pointsView.text = (rewards?.optInt("points_balance") ?: 0).toString()
        val open = Lists.rewards(rewards).filter { it.status != "given" }
        val reached = open.firstOrNull { it.status == "reached" }
        val next = open.filter { it.status == "active" }.minByOrNull { it.needed }
        nextRewardView.text = when {
            reached != null -> getString(R.string.points_reached, reached.title)
            next != null -> getString(R.string.points_next, next.title, next.needed)
            else -> getString(R.string.points_none)
        }
    }

    private fun taskCard(task: TaskItem, day: String, sending: Boolean): View {
        val card = Ui.card(this)
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val badge = Ui.label(this, symbol(task.category), 22f).apply {
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(getColor(tint(task.category)))
            }
        }
        row.addView(badge, LinearLayout.LayoutParams(Ui.dp(this, 48), Ui.dp(this, 48)))
        val text = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dp(this@MainActivity, 14), 0, 0, 0)
        }
        text.addView(Ui.label(this, task.title, 17f, weight = 600))
        val reward = if (task.bonusMinutes > 0) {
            getString(R.string.task_points_minutes, task.points, task.bonusMinutes)
        } else {
            getString(R.string.task_points, task.points)
        }
        text.addView(Ui.label(this, reward, 14f, R.color.text_second))
        row.addView(text, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        card.addView(row)

        val status: Pair<String, Int>? = when {
            sending -> getString(R.string.task_sending) to R.color.text_second
            task.status == "pending" -> getString(R.string.task_pending) to R.color.brand
            task.status == "approved" -> getString(R.string.task_approved, task.pointsAwarded) to R.color.teal
            task.status == "rejected" && task.note.isNotEmpty() -> getString(R.string.task_rejected_note, task.note) to R.color.danger
            task.status == "rejected" -> getString(R.string.task_rejected) to R.color.danger
            else -> null
        }
        if (status != null) {
            card.addView(Ui.gap(this, 10))
            card.addView(Ui.label(this, status.first, 15f, status.second, weight = 600))
        }
        val canHandIn = !sending && (task.status == null || task.status == "rejected")
        if (canHandIn && task.exercise.isNotEmpty()) {
            // An exercise is handed in by counting it: the phone does that on the next screen.
            card.addView(Ui.gap(this, 12))
            card.addView(Ui.button(this, getString(R.string.task_exercise_button)) {
                startActivity(
                    Intent(this, uz.famillyapp.health.ExerciseActivity::class.java)
                        .putExtra(uz.famillyapp.health.ExerciseActivity.EXTRA_CODE, task.exercise)
                        .putExtra(uz.famillyapp.health.ExerciseActivity.EXTRA_TARGET, task.exerciseTarget)
                        .putExtra(uz.famillyapp.health.ExerciseActivity.EXTRA_TASK, task.id)
                        .putExtra(uz.famillyapp.health.ExerciseActivity.EXTRA_TITLE, task.title)
                        .putExtra(uz.famillyapp.health.ExerciseActivity.EXTRA_POINTS, task.points)
                        .putExtra(uz.famillyapp.health.ExerciseActivity.EXTRA_WHO, uz.famillyapp.health.HealthSync.CHILD),
                )
            })
        } else if (canHandIn) {
            card.addView(Ui.gap(this, 12))
            val label = when {
                task.status == "rejected" -> getString(R.string.task_again_button)
                task.requiresPhoto -> getString(R.string.task_photo_button)
                else -> getString(R.string.task_done_button)
            }
            card.addView(Ui.button(this, label) {
                if (task.requiresPhoto) takePhoto(task, day) else Sync.submit(this, task.id, task.title, day, "")
                shownLists = ""
                showLists()
            })
        }
        return card
    }

    private fun symbol(category: String): String = when (category) {
        "study" -> "📚" // books
        "sport" -> "⚽" // ball
        "hygiene" -> "🚿" // shower
        "family" -> "❤️" // heart
        else -> "🏠" // house
    }

    private fun tint(category: String): Int = when (category) {
        "study", "hygiene" -> R.color.teal_tint
        "sport" -> R.color.saffron_tint
        else -> R.color.brand_tint
    }

    // --- Task photo --------------------------------------------------------------------------------

    private fun takePhoto(task: TaskItem, day: String) {
        val capture = Intent(MediaStore.ACTION_IMAGE_CAPTURE)
        @Suppress("DEPRECATION")
        val cameras = packageManager.queryIntentActivities(capture, 0).map { it.activityInfo.packageName }.toSet()
        if (cameras.isEmpty()) {
            Toast.makeText(this, getString(R.string.no_camera), Toast.LENGTH_LONG).show()
            return
        }
        // Since 0.9 the app may use the camera itself (counting exercises), so its manifest asks for
        // CAMERA. Android then lets the phone's camera app take a photo for it only once that is allowed.
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            waitingPhoto = task to day
            requestPermissions(arrayOf(Manifest.permission.CAMERA), ASK_CAMERA)
            return
        }
        val (file, uri) = Photos.newPhoto(this)
        capture.putExtra(MediaStore.EXTRA_OUTPUT, uri)
        capture.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        // Remembered on disk: the camera may close this screen while it is open.
        val note = JSONObject().put("task", task.id).put("title", task.title).put("date", day).put("photo", file.name)
        Store.setString(this, Store.CAPTURE, note.toString())
        GuardService.allowForAWhile(cameras)
        try {
            startActivityForResult(capture, REQUEST_PHOTO)
        } catch (e: Exception) {
            GuardService.endPass()
            Toast.makeText(this, getString(R.string.no_camera), Toast.LENGTH_LONG).show()
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != ASK_CAMERA) return
        val waiting = waitingPhoto ?: return
        waitingPhoto = null
        if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) {
            takePhoto(waiting.first, waiting.second)
        } else {
            Toast.makeText(this, getString(R.string.photo_needs_camera), Toast.LENGTH_LONG).show()
        }
    }

    @Deprecated("The platform's own Activity, without libraries: this is how it returns a result.")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_PHOTO) return
        GuardService.endPass()
        val note = Queues.parse(Store.getString(this, Store.CAPTURE)) ?: return
        Store.setString(this, Store.CAPTURE, "")
        val name = note.optString("photo")
        val file = Photos.fileFor(this, name) ?: return
        if (resultCode != RESULT_OK) {
            file.delete()
            return
        }
        val app = applicationContext
        Thread {
            if (Photos.shrink(file)) {
                Sync.submit(app, note.optString("task"), note.optString("title"), note.optString("date"), name)
            } else {
                file.delete()
                runOnUiThread { Toast.makeText(app, getString(R.string.photo_failed), Toast.LENGTH_LONG).show() }
            }
            runOnUiThread {
                shownLists = ""
                showLists()
            }
        }.start()
    }

    // --- SOS ---------------------------------------------------------------------------------------

    private fun askSos() {
        if (sosBusy) return
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.sos_confirm_title))
            .setMessage(getString(R.string.sos_confirm_body))
            .setPositiveButton(getString(R.string.sos_send)) { _, _ -> sendSos() }
            .setNegativeButton(getString(R.string.cancel), null)
            .show()
    }

    private fun sendSos() {
        sosBusy = true
        sosButton.text = getString(R.string.sos_sending)
        val app = applicationContext
        Thread {
            val location = Places.current(app, 6_000)
            Sync.sos(app, location) { sent ->
                runOnUiThread {
                    sosBusy = false
                    sosButton.text = getString(R.string.sos_button)
                    if (isFinishing) return@runOnUiThread
                    if (sent) {
                        Toast.makeText(this, getString(R.string.sos_sent), Toast.LENGTH_LONG).show()
                    } else {
                        AlertDialog.Builder(this)
                            .setMessage(getString(R.string.sos_waiting))
                            .setPositiveButton(getString(R.string.sos_call)) { _, _ -> openDialer() }
                            .setNegativeButton(getString(R.string.ok), null)
                            .show()
                    }
                }
            }
        }.start()
    }

    private fun openDialer() {
        try {
            startActivity(Intent(Intent.ACTION_DIAL))
        } catch (e: Exception) {
            // No phone app: nothing more can be done from here.
        }
    }

    // --- Helpers -----------------------------------------------------------------------------------

    private fun progress(color: Int, background: Int): ProgressBar =
        ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 1000
            progressTintList = getColorStateList(color)
            progressBackgroundTintList = getColorStateList(background)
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
        val queues = "Navbatda: vazifa ${Queues.size(this, Queues.SUBMISSIONS)}, joylashuv ${Queues.size(this, Queues.LOCATIONS)}, " +
            "SOS ${Queues.size(this, Queues.SOS)}. Joylashuv ruxsati: " +
            (if (Places.allowedAlways(this)) "har doim" else if (Places.allowed(this)) "faqat ochiq paytda" else "yoʻq")
        val body = Report.build(lines, deviceLine(), GuardService.isRunning) + "\n" + queues +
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
            out.append("Jurnal hali boʻsh.")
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
            out.appendLine("Yopiq ilovani bloklash: hali boʻlmagan")
        } else {
            val within = delays.count { it <= 1_000 }
            val fast = delays.count { it <= 300 }
            out.appendLine("Yopiq ilovani bloklash: ${delays.size} marta, oʻrtacha ${delays.average().toLong()} ms, eng uzoq ${delays.max()} ms")
            out.appendLine("0,3 soniya ichida: $fast / ${delays.size}; 1 soniya ichida: $within / ${delays.size}")
        }
        val others = entries.count { it.type == "BLOCK" && !it.details.contains("why=app") }
        if (others > 0) out.appendLine("Vaqt tugashi yoki qulf boʻyicha bloklash: $others marta")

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
            out.appendLine("Xizmat toʻxtab qolgan vaqt: yoʻq")
        } else {
            out.appendLine("Xizmat toʻxtab qolgan vaqtlar:")
            for ((from, to) in gaps) {
                out.appendLine("  ${shortFormat.format(Date(from))} – ${shortFormat.format(Date(to))} (${minutes(to - from)})")
            }
        }
        val lost = entries.count { it.type == "PERMISSION" && it.details.startsWith("lost") }
        if (lost > 0) out.appendLine("Ruxsat oʻchirilgan: $lost marta")
        val handedIn = entries.count { it.type == "TASK" && it.details.startsWith("handed in") }
        if (handedIn > 0) out.appendLine("Topshirilgan vazifalar: $handedIn")
        val sos = entries.count { it.type == "SOS" && it.details == "sent" }
        if (sos > 0) out.appendLine("SOS yuborilgan: $sos marta")
        val placesTaken = entries.count { it.type == "PLACE" && it.details == "taken" }
        val placesMissed = entries.count { it.type == "PLACE" && it.details == "none" }
        if (placesTaken + placesMissed > 0) out.appendLine("Joylashuv olindi: $placesTaken marta, olinmadi: $placesMissed marta")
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
