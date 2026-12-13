package uz.famillyapp.health

import uz.famillyapp.tr

import uz.famillyapp.BaseActivity
import uz.famillyapp.R
import uz.famillyapp.Ui

import android.Manifest
import android.app.AlertDialog
import android.content.Intent
import android.location.Location
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import uz.famillyapp.lib.Gps

/**
 * A walk or a run (0.11: either, chosen on this screen). Before it: one "Boshlash" asks for
 * everything that is missing, in turn: the location permission (and the precise one), location
 * switched on (Android's own window, one tap), the step counter; meanwhile GPS warms up and says
 * how good the signal is. During it: the route on the map, the distance, time, pace and calories
 * from RunService, with Pauza and Tugatish. After it: the route, the numbers and each
 * kilometre's time. The walk or run goes on in the service with this screen closed.
 */
class RunActivity : BaseActivity() {

    companion object {
        const val EXTRA_WHO = "who"

        /** RunService.WALK or RunService.RUN; none = the one chosen last time. */
        const val EXTRA_KIND = "kind"

        /** The child's running goal for the day in metres; 0 = none. */
        const val EXTRA_GOAL = "goal"
        private const val ASK_LOCATION = 31
        private const val ASK_SWITCH = 32
        private const val ASK_STEPS = 33

        /** A fix at least this good (metres) counts for the distance; RunService uses the same. */
        private const val GOOD_M = 25f
    }

    private val who by lazy { intent.getStringExtra(EXTRA_WHO) ?: HealthSync.CHILD }
    private val goal by lazy { intent.getIntExtra(EXTRA_GOAL, 0) }
    private val prefs by lazy { getSharedPreferences("run", MODE_PRIVATE) }
    private var kind = RunService.RUN
    private var title: TextView? = null

    /** GPS warming up while the screen waits for "Boshlash": the first fix is then ready. */
    private var warm: Gps.Feed? = null
    private var warmAccuracy = -1f
    private var warmAt = 0L
    private var warmPlace: RoutePoint? = null
    private var signal: TextView? = null
    private val handler = Handler(Looper.getMainLooper())
    private val maps by lazy { MapSlot(this) }
    private var liveMap: RouteSurface? = null

    /** Before the start (0.12.1): the map with where the phone is now, from the GPS warming up. */
    private var hereMap: RouteSurface? = null
    private var shownPoints = -1
    private lateinit var body: LinearLayout
    private var view = ""
    private var alive = false

    /** "Yana yugurish": the last run's summary is not shown again. */
    private var fresh = false

    private var distance: TextView? = null
    private var progress: LinearLayout? = null
    private var left: TextView? = null
    private var time: TextView? = null
    private var pace: TextView? = null
    private var kcal: TextView? = null
    private var gps: TextView? = null
    private var pauseButton: TextView? = null
    private var sentLine: TextView? = null

    private val ticker = object : Runnable {
        override fun run() {
            update()
            handler.postDelayed(this, 1_000L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        kind = intent.getStringExtra(EXTRA_KIND) ?: prefs.getString("kind_$who", RunService.RUN) ?: RunService.RUN
        if (RunService.running) kind = RunService.kind
        val page = Ui.page(this)
        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val back = ImageView(this).apply {
            setImageResource(R.drawable.ic_back)
            scaleType = ImageView.ScaleType.CENTER
            background = Ui.rounded(this@RunActivity, R.color.card, 16)
            contentDescription = tr("Orqaga")
        }
        Ui.tap(back, 16) { finish() }
        head.addView(back, LinearLayout.LayoutParams(Ui.dp(this, 44), Ui.dp(this, 44)))
        head.addView(View(this), LinearLayout.LayoutParams(Ui.dp(this, 12), 1))
        title = Ui.label(this, RunService.title(kind), 22f, heading = true)
        head.addView(title, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        page.addView(head)
        page.addView(Ui.gap(this, 16))
        body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        page.addView(body)
    }

    override fun onResume() {
        super.onResume()
        alive = true
        view = ""
        maps.resume()
        handler.post(ticker)
    }

    override fun onPause() {
        alive = false
        handler.removeCallbacks(ticker)
        stopWarm()
        maps.pause()
        super.onPause()
    }

    override fun onDestroy() {
        maps.destroy()
        super.onDestroy()
    }

    override fun onLowMemory() {
        super.onLowMemory()
        maps.lowMemory()
    }

    /** A card holding a map: [lite] a still one (the result), else one that follows the run. */
    private fun mapCard(heightDp: Int, lite: Boolean): Pair<View, RouteSurface> {
        val surface = maps.make(lite)
        val card = Ui.card(this, radiusDp = 20)
        card.setPadding(Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 8))
        val frame = android.widget.FrameLayout(this).apply {
            background = Ui.rounded(this@RunActivity, R.color.map_ground, 20)
            clipToOutline = true
        }
        frame.addView(surface.view, android.widget.FrameLayout.LayoutParams(android.widget.FrameLayout.LayoutParams.MATCH_PARENT, android.widget.FrameLayout.LayoutParams.MATCH_PARENT))
        card.addView(frame, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, heightDp)))
        return card to surface
    }

    // --- Starting: everything that is missing is asked for, in turn ------------------------------

    /** "Boshlash": the permission, then location on, then the step counter, then the start. */
    private fun startFlow() {
        if (!RunService.canStart(this)) {
            requestPermissions(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION), ASK_LOCATION)
            return
        }
        Gps.switchOn(this, ASK_SWITCH) { state ->
            if (!alive && state != Gps.Switch.ASKED) return@switchOn
            when (state) {
                Gps.Switch.ON -> askSteps()
                Gps.Switch.ASKED -> {} // Android's window is up: onActivityResult goes on
                Gps.Switch.SETTINGS -> AlertDialog.Builder(this)
                    .setTitle(tr("Joylashuv oʻchiq"))
                    .setMessage(tr("Masofa va xarita uchun telefonda joylashuvni (GPS) yoqing, keyin shu yerga qaytib, yana «Boshlash» ni bosing."))
                    .setPositiveButton(tr("Yoqish")) { _, _ -> openPage(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)) }
                    .setNegativeButton(tr("Bekor qilish"), null)
                    .show()
            }
        }
    }

    /** The step counter: asked once (the walk or run goes on without it, with no steps). */
    private fun askSteps() {
        if (Build.VERSION.SDK_INT >= 29 && Steps.available(this) && !Steps.allowed(this) && !prefs.getBoolean("steps_asked", false)) {
            prefs.edit().putBoolean("steps_asked", true).apply()
            requestPermissions(arrayOf(Manifest.permission.ACTIVITY_RECOGNITION), ASK_STEPS)
            return
        }
        launch()
    }

    private fun launch() {
        stopWarm()
        prefs.edit().putString("kind_$who", kind).apply()
        if (!RunService.command(this, RunService.ACTION_START, who, kind)) {
            Toast.makeText(this, if (kind == RunService.WALK) tr("Telefon yurishni boshlashga ruxsat bermadi. Ilovani yopib, qayta oching.") else tr("Telefon yugurishni boshlashga ruxsat bermadi. Ilovani yopib, qayta oching."), Toast.LENGTH_LONG).show()
            return
        }
        handler.postDelayed({ if (alive) update() }, 300L)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        view = ""
        update()
        when (requestCode) {
            ASK_LOCATION -> when {
                RunService.canStart(this) -> startFlow()
                RunService.onlyApproximate(this) -> AlertDialog.Builder(this)
                    .setTitle(tr("Aniq joylashuv kerak"))
                    .setMessage(tr("Taxminiy joylashuv bir necha yuz metr adashadi: yoʻl va masofa chiqmaydi. Ruxsat oynasida «Aniq» ni yoqing."))
                    .setPositiveButton(tr("Qayta soʻrash")) { _, _ -> startFlow() }
                    .setNegativeButton(tr("Sozlamalar")) { _, _ -> openAppSettings() }
                    .show()
                // Refused with "Boshqa soʻralmasin" (or twice): Android no longer shows its window.
                !shouldShowRequestPermissionRationale(Manifest.permission.ACCESS_FINE_LOCATION) -> AlertDialog.Builder(this)
                    .setTitle(tr("Joylashuvga ruxsat yoʻq"))
                    .setMessage(tr("Telefon endi ruxsat oynasini koʻrsatmaydi. Sozlamalarda: Ruxsatlar → Joylashuv → «Faqat ilova ishlatilganda» va «Aniq joylashuv» ni yoqing."))
                    .setPositiveButton(tr("Sozlamalarni ochish")) { _, _ -> openAppSettings() }
                    .setNegativeButton(tr("Bekor qilish"), null)
                    .show()
                else -> Toast.makeText(this, tr("Joylashuvsiz masofa va yoʻl oʻlchanmaydi."), Toast.LENGTH_LONG).show()
            }
            ASK_STEPS -> launch()
        }
    }

    /** Android's own "turn on location" window answers here (lib/Gps). */
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != ASK_SWITCH) return
        // "OK" turns location on; "Yoʻq, rahmat" with GPS already on (only Google's extra accuracy off) is fine too.
        if (Gps.switchedOn(this)) askSteps() else Toast.makeText(this, tr("Joylashuv yoqilmadi: masofa oʻlchanmaydi."), Toast.LENGTH_LONG).show()
    }

    private fun openAppSettings() = openPage(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))

    private fun openPage(page: Intent) {
        try {
            startActivity(page)
        } catch (e: Exception) {
            Toast.makeText(this, tr("Telefon sozlamalarini oʻzingiz oching."), Toast.LENGTH_LONG).show()
        }
    }

    // --- GPS warming up before the start ------------------------------------------------------------

    private fun startWarm() {
        if (warm != null || !RunService.canStart(this) || !Gps.switchedOn(this)) return
        val feed = Gps.Feed(this) { fix: Location ->
            warmAccuracy = if (fix.hasAccuracy()) fix.accuracy else 0f
            warmAt = SystemClock.elapsedRealtime()
            warmPlace = RoutePoint(fix.latitude, fix.longitude, 0)
            hereMap?.place(RoutePoint(fix.latitude, fix.longitude, 0), warmAccuracy.toDouble())
        }
        if (feed.start()) warm = feed
    }

    private fun stopWarm() {
        warm?.stop()
        warm = null
    }

    /** What the signal is like: [accuracy] of the last fix, [at] when it came (0 = none yet). */
    private fun signalLine(accuracy: Float, at: Long, extra: String): String {
        val age = SystemClock.elapsedRealtime() - at
        return when {
            at == 0L -> tr("GPS qidirilmoqda… Ochiq joyda tezroq topadi; xona ichida va baland binolar orasida qiyin.")
            age > 20_000L -> tr("GPS signali yoʻqoldi: ochiq joyga chiqing.")
            accuracy > GOOD_M -> tr("GPS signali kuchsiz (±{0} m): masofa aniqroq signalda sanaladi. Ochiq joyga chiqing.", accuracy.toInt())
            else -> tr("GPS yaxshi (±{0} m){1}", accuracy.toInt().coerceAtLeast(1), extra)
        }
    }

    private fun update() {
        val wanted = when {
            RunService.running -> "live"
            RunService.finished != null && !fresh && SystemClock.elapsedRealtime() - RunService.finishedAt < 30 * 60_000L -> "done"
            else -> "before:$kind:${RunService.canStart(this)}:${RunService.gpsOn(this)}"
        }
        if (wanted != view) {
            view = wanted
            body.removeAllViews()
            maps.destroy()
            liveMap = null
            hereMap = null
            shownPoints = -1
            signal = null
            when {
                wanted == "live" -> live()
                wanted == "done" -> done()
                else -> before()
            }
            title?.text = RunService.title(if (wanted.startsWith("before")) kind else RunService.kind)
        }
        if (view.startsWith("before")) {
            if (alive) startWarm() else stopWarm()
            signal?.text = if (warm == null) "" else signalLine(warmAccuracy, warmAt, tr(": boshlashga tayyor."))
        }
        if (view == "live") fill(RunService.distanceM, RunService.seconds(), RunService.steps)
        if (view == "live" && RunService.route.size != shownPoints) {
            shownPoints = RunService.route.size
            if (RunService.route.isNotEmpty()) liveMap?.show(listOf(RunService.route), live = true)
        }
        if (view == "done") sentLine?.text = when {
            !RunService.finishedSent -> tr("Saqlandi. Internet paydo boʻlganda yuboriladi.")
            else -> tr("Saqlandi va yuborildi.")
        }
    }

    // --- Before the run --------------------------------------------------------------------------

    private fun before() {
        // Walk or run: two big choices, the chosen one filled.
        val modes = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        fun mode(code: String, name: String): View {
            val picked = code == kind
            return Ui.label(this, name, 16f, if (picked) R.color.on_brand else R.color.brand_text, weight = 700).apply {
                gravity = Gravity.CENTER
                minHeight = Ui.dp(this@RunActivity, 52)
                background = Ui.rounded(this@RunActivity, if (picked) R.color.brand else R.color.brand_tint, 16)
                Ui.tap(this, 16, onDark = picked) {
                    if (kind != code) {
                        kind = code
                        prefs.edit().putString("kind_$who", kind).apply()
                        update()
                    }
                }
            }
        }
        body.addView(Ui.pair(this, mode(RunService.WALK, tr("Yurish")), mode(RunService.RUN, tr("Yugurish")), 10))
        body.addView(Ui.gap(this, 12))
        // Where you are, on the map of streets, before the start: once GPS finds the phone.
        if (RunService.canStart(this) && RunService.gpsOn(this)) {
            val (map, surface) = mapCard(220, lite = false)
            hereMap = surface
            warmPlace?.let { surface.place(it, warmAccuracy.toDouble()) }
            body.addView(map)
            body.addView(Ui.gap(this, 12))
        }
        val walking = kind == RunService.WALK
        val card = Ui.card(this, R.color.teal_tint, 20)
        card.addView(Ui.label(this, when {
            !walking && goal > 0 -> tr("Bugungi maqsad: {0} km", Format.km(goal.toDouble()))
            walking -> tr("Qancha yursangiz, shuncha")
            else -> tr("Qancha yugursangiz, shuncha")
        }, 18f, heading = true))
        card.addView(Ui.gap(this, 8))
        card.addView(Ui.label(this, tr("Yoʻl xaritada chiziladi, masofa GPS bilan, qadamlar telefonning qadam sensori bilan sanaladi. Telefonni choʻntakka soling: ekran oʻchsa ham sanayveradi, har kilometrda signal chalinadi."), 15f))
        body.addView(card)
        body.addView(Ui.gap(this, 12))
        val need = when {
            !RunService.canStart(this) && RunService.onlyApproximate(this) -> tr("Hozir faqat taxminiy joylashuvga ruxsat bor: «Boshlash» ni bosing va «Aniq» ni yoqing.")
            !RunService.canStart(this) -> tr("«Boshlash» ni bosing: telefon joylashuvga ruxsat soʻraydi. Faqat {0} paytida ishlatiladi.", if (walking) tr("yurish") else tr("yugurish"))
            !RunService.gpsOn(this) -> tr("Telefonda joylashuv (GPS) oʻchiq: «Boshlash» ni bossangiz, yoqishni soʻraydi.")
            else -> ""
        }
        if (need.isNotEmpty()) {
            body.addView(Ui.label(this, need, 15f, R.color.text_second))
            body.addView(Ui.gap(this, 10))
        }
        signal = Ui.label(this, "", 14f, R.color.text_second)
        body.addView(signal)
        body.addView(Ui.gap(this, 10))
        body.addView(Ui.button(this, tr("Boshlash")) { startFlow() })
    }

    // --- During the run ----------------------------------------------------------------------------

    private fun metric(label: String): Pair<View, TextView> {
        val card = Ui.card(this)
        card.addView(Ui.label(this, label, 13f, R.color.text_second, weight = 600))
        val value = Ui.label(this, "", 24f, heading = true)
        card.addView(value)
        return card to value
    }

    private fun live() {
        val (map, surface) = mapCard(230, lite = false)
        liveMap = surface
        body.addView(map)
        body.addView(Ui.gap(this, 10))
        val card = Ui.card(this, R.color.teal_tint, 20)
        card.gravity = Gravity.CENTER_HORIZONTAL
        card.addView(Ui.label(this, tr("Masofa"), 14f, R.color.text_second, weight = 600).apply { gravity = Gravity.CENTER })
        distance = Ui.label(this, "0,00", 64f, heading = true).apply { gravity = Gravity.CENTER }
        card.addView(distance)
        card.addView(Ui.label(this, tr("kilometr"), 16f, weight = 600).apply { gravity = Gravity.CENTER })
        if (goal > 0) {
            card.addView(Ui.gap(this, 12))
            progress = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                background = Ui.rounded(this@RunActivity, R.color.card, 5)
            }
            card.addView(progress, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 10)))
            left = Ui.label(this, "", 14f).apply {
                gravity = Gravity.CENTER
                setPadding(0, Ui.dp(this@RunActivity, 6), 0, 0)
            }
            card.addView(left)
        }
        body.addView(card)
        body.addView(Ui.gap(this, 10))
        val grid = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val (timeCard, timeValue) = metric(tr("Vaqt"))
        val (paceCard, paceValue) = metric(tr("Daq / km"))
        val (kcalCard, kcalValue) = metric(tr("Kkal"))
        time = timeValue
        pace = paceValue
        kcal = kcalValue
        grid.addView(timeCard, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        grid.addView(View(this), LinearLayout.LayoutParams(Ui.dp(this, 8), 1))
        grid.addView(paceCard, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        grid.addView(View(this), LinearLayout.LayoutParams(Ui.dp(this, 8), 1))
        grid.addView(kcalCard, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        body.addView(grid)
        body.addView(Ui.gap(this, 10))
        gps = Ui.label(this, "", 14f, R.color.text_second)
        body.addView(gps)
        body.addView(Ui.gap(this, 16))
        val buttons = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        pauseButton = Ui.button(this, tr("Pauza"), primary = false) {
            RunService.command(this, if (RunService.paused) RunService.ACTION_RESUME else RunService.ACTION_PAUSE, who, RunService.kind)
            handler.postDelayed({ if (alive) update() }, 200L)
        }
        val stop = Ui.button(this, tr("Tugatish")) {
            AlertDialog.Builder(this)
                .setMessage(if (RunService.kind == RunService.WALK) tr("Yurish tugatilsinmi?") else tr("Yugurish tugatilsinmi?"))
                .setPositiveButton(tr("Tugatish")) { _, _ ->
                    RunService.command(this, RunService.ACTION_STOP, who, RunService.kind)
                    handler.postDelayed({ if (alive) update() }, 300L)
                }
                .setNegativeButton(tr("Davom etish"), null)
                .show()
        }
        buttons.addView(pauseButton, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        buttons.addView(View(this), LinearLayout.LayoutParams(Ui.dp(this, 10), 1))
        buttons.addView(stop, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        body.addView(buttons)
    }

    private fun fill(metres: Double, seconds: Int, stepCount: Int) {
        distance?.text = Format.km(metres)
        time?.text = Format.clock(seconds)
        pace?.text = Format.pace(seconds, metres)
        kcal?.text = Burn.of(RunService.kind, metres, HealthSync.weight(this, who)).toString()
        pauseButton?.text = if (RunService.paused) tr("Davom etish") else tr("Pauza")
        val stepsNote = if (Steps.allowed(this)) tr(" · {0} qadam", Format.number(stepCount)) else ""
        gps?.text = if (RunService.paused) tr("Pauza: masofa sanalmayapti.") else signalLine(RunService.accuracyM, RunService.lastFixAt, tr("{0}. Telefonni choʻntakka solsangiz boʻladi.", stepsNote))
        val bar = progress ?: return
        val part = if (goal > 0) (metres * 100 / goal).toInt().coerceIn(0, 100) else 0
        bar.removeAllViews()
        bar.addView(View(this).apply { background = Ui.rounded(this@RunActivity, R.color.teal, 5) }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, part.toFloat()))
        bar.addView(View(this), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, (100 - part).toFloat()))
        val rest = goal - metres.toInt()
        left?.text = if (rest > 0) tr("Maqsadgacha {0} km qoldi", Format.km(rest.toDouble())) else tr("Maqsad bajarildi!")
    }

    // --- After the run -----------------------------------------------------------------------------

    private fun done() {
        val run = RunService.finished ?: return
        val metres = run.optInt("distance_m").toDouble()
        val seconds = run.optInt("seconds")
        val points = run.optJSONArray("route")?.let { HealthSync.parse(it) }.orEmpty()
        val kg = HealthSync.weight(this, who)
        val what = run.optString("kind", RunService.RUN)
        val burnt = Burn.of(what, metres, kg)
        body.addView(Ui.label(this, if (what == RunService.RUN && goal in 1..metres.toInt()) tr("Maqsad bajarildi!") else tr("Barakalla!"), 22f, heading = true))
        body.addView(Ui.gap(this, 10))
        if (points.size >= 2) {
            val (map, surface) = mapCard(200, lite = true)
            surface.show(listOf(points), live = false)
            body.addView(map)
            body.addView(Ui.gap(this, 10))
        }
        val grid = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        fun tile(label: String, value: String, tint: Int = R.color.card): View {
            val box = Ui.card(this, tint)
            box.addView(Ui.label(this, label, 13f, R.color.text_second, weight = 600))
            box.addView(Ui.label(this, value, 22f, heading = true))
            return box
        }
        grid.addView(Ui.pair(this, tile(tr("Masofa"), tr("{0} km", Format.km(metres))), tile(tr("Vaqt"), Format.clock(seconds)), 8))
        grid.addView(Ui.gap(this, 8))
        grid.addView(Ui.pair(this, tile(tr("Oʻrtacha temp"), tr("{0} /km", Format.pace(seconds, metres))), tile(tr("Sarfladi"), tr("{0} kkal", burnt), R.color.saffron_tint), 8))
        body.addView(grid)
        val splits = Route.splits(points)
        if (splits.isNotEmpty()) {
            body.addView(Ui.gap(this, 10))
            val card = Ui.card(this)
            card.addView(Ui.label(this, tr("Har kilometr"), 15f, weight = 700))
            val slowest = splits.max().coerceAtLeast(1)
            for ((index, time) in splits.withIndex()) {
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    minimumHeight = Ui.dp(this@RunActivity, 30)
                }
                row.addView(Ui.label(this, tr("{0} km", index + 1), 14f, R.color.text_second), LinearLayout.LayoutParams(Ui.dp(this, 48), LinearLayout.LayoutParams.WRAP_CONTENT))
                row.addView(Bars.line(this, time / slowest.toFloat(), R.color.brand).apply {
                    (layoutParams as LinearLayout.LayoutParams).apply { width = 0; weight = 1f; topMargin = 0 }
                })
                row.addView(Ui.label(this, Format.clock(time), 14f, weight = 700).apply { gravity = Gravity.END }, LinearLayout.LayoutParams(Ui.dp(this, 56), LinearLayout.LayoutParams.WRAP_CONTENT))
                card.addView(row)
            }
            card.addView(Ui.label(this, tr("{0} qadam", Format.number(run.optInt("steps"))), 13f, R.color.text_second))
            body.addView(card)
        }
        body.addView(Ui.gap(this, 10))
        if (metres < 20 && points.size < 2) {
            body.addView(Ui.label(this, tr("Masofa sanalmadi: GPS aniq joyni topa olmadi. Keyingi safar ochiq joyda boshlang va «GPS yaxshi» yozuvini kuting."), 14f, R.color.danger))
            body.addView(Ui.gap(this, 6))
        }
        val rate = if (what == RunService.WALK) "0,5 × " else ""
        body.addView(Ui.label(this, tr("Kaloriya: {0}{1} kg × {2} km ≈ {3} kkal (taxminan).", rate, kg, Format.km(metres), burnt), 13f, R.color.text_second))
        body.addView(Ui.gap(this, 6))
        sentLine = Ui.label(this, "", 14f, R.color.text_second)
        body.addView(sentLine)
        body.addView(Ui.gap(this, 16))
        body.addView(Ui.button(this, tr("Tayyor")) { finish() })
        body.addView(Ui.gap(this, 10))
        body.addView(Ui.button(this, if (what == RunService.WALK) tr("Yana yurish") else tr("Yana yugurish"), primary = false) {
            fresh = true
            view = ""
            update()
        })
    }
}
