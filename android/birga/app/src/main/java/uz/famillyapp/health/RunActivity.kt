package uz.famillyapp.health

import uz.famillyapp.BaseActivity
import uz.famillyapp.R
import uz.famillyapp.Ui

import android.Manifest
import android.app.AlertDialog
import android.content.Intent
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

/**
 * The run: before it, what is needed (the location permission, GPS on); during it, the route on
 * the map, the distance, time, pace and calories from RunService, with Pauza and Tugatish; after
 * it, the route, the numbers and each kilometre's time (0.10). The run goes on in the service with
 * this screen closed and the phone in a pocket.
 */
class RunActivity : BaseActivity() {

    companion object {
        const val EXTRA_WHO = "who"

        /** The child's goal for the day in metres; 0 = none. */
        const val EXTRA_GOAL = "goal"
        private const val ASK_LOCATION = 31
    }

    private val who by lazy { intent.getStringExtra(EXTRA_WHO) ?: HealthSync.CHILD }
    private val goal by lazy { intent.getIntExtra(EXTRA_GOAL, 0) }
    private val handler = Handler(Looper.getMainLooper())
    private val maps by lazy { MapSlot(this) }
    private var liveMap: RouteSurface? = null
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
        val page = Ui.page(this)
        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val back = ImageView(this).apply {
            setImageResource(R.drawable.ic_back)
            scaleType = ImageView.ScaleType.CENTER
            background = Ui.rounded(this@RunActivity, R.color.card, 22)
            contentDescription = "Orqaga"
        }
        Ui.tap(back, 22) { finish() }
        head.addView(back, LinearLayout.LayoutParams(Ui.dp(this, 44), Ui.dp(this, 44)))
        head.addView(View(this), LinearLayout.LayoutParams(Ui.dp(this, 12), 1))
        head.addView(Ui.label(this, "Yugurish", 22f, heading = true), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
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
        val card = Ui.card(this, radiusDp = 28)
        card.setPadding(Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 8))
        val frame = android.widget.FrameLayout(this).apply {
            background = Ui.rounded(this@RunActivity, R.color.map_ground, 20)
            clipToOutline = true
        }
        frame.addView(surface.view, android.widget.FrameLayout.LayoutParams(android.widget.FrameLayout.LayoutParams.MATCH_PARENT, android.widget.FrameLayout.LayoutParams.MATCH_PARENT))
        card.addView(frame, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, heightDp)))
        return card to surface
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        view = ""
        update()
    }

    private fun update() {
        val wanted = when {
            RunService.running -> "live"
            RunService.finished != null && !fresh && SystemClock.elapsedRealtime() - RunService.finishedAt < 30 * 60_000L -> "done"
            else -> "before:${RunService.canStart(this)}:${RunService.gpsOn(this)}"
        }
        if (wanted != view) {
            view = wanted
            body.removeAllViews()
            maps.destroy()
            liveMap = null
            shownPoints = -1
            when {
                wanted == "live" -> live()
                wanted == "done" -> done()
                else -> before()
            }
        }
        if (view == "live") fill(RunService.distanceM, RunService.seconds(), RunService.steps)
        if (view == "live" && RunService.route.size != shownPoints) {
            shownPoints = RunService.route.size
            if (RunService.route.isNotEmpty()) liveMap?.show(listOf(RunService.route), live = true)
        }
        if (view == "done") sentLine?.text = when {
            !RunService.finishedSent -> "Saqlandi. Internet paydo boʻlganda yuboriladi."
            else -> "Saqlandi va yuborildi."
        }
    }

    // --- Before the run --------------------------------------------------------------------------

    private fun before() {
        val card = Ui.card(this, R.color.teal_tint, 28)
        card.addView(Ui.label(this, if (goal > 0) "Bugungi maqsad: ${Format.km(goal.toDouble())} km" else "Qancha yugursangiz, shuncha", 18f, heading = true))
        card.addView(Ui.gap(this, 8))
        card.addView(Ui.label(this, "Masofa GPS bilan, qadamlar telefonning qadam sensori bilan sanaladi. Telefonni choʻntakka soling: ekran oʻchsa ham sanayveradi, har kilometrda signal chalinadi.", 15f))
        body.addView(card)
        body.addView(Ui.gap(this, 14))
        when {
            !RunService.canStart(this) -> {
                body.addView(Ui.label(this, "Masofani oʻlchash uchun joylashuvga ruxsat kerak. Yugurish paytidagina ishlatiladi.", 15f, R.color.text_second))
                body.addView(Ui.gap(this, 10))
                body.addView(Ui.button(this, "Joylashuvga ruxsat berish") {
                    requestPermissions(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION), ASK_LOCATION)
                })
            }
            !RunService.gpsOn(this) -> {
                body.addView(Ui.label(this, "Telefonda joylashuv (GPS) oʻchiq. Yoqing va shu yerga qayting.", 15f, R.color.text_second))
                body.addView(Ui.gap(this, 10))
                body.addView(Ui.button(this, "Joylashuvni yoqish") {
                    try {
                        startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
                    } catch (e: Exception) {
                        // A phone without that page: the quick settings have the switch too.
                    }
                })
            }
            else -> body.addView(Ui.button(this, "Boshlash") {
                RunService.command(this, RunService.ACTION_START, who)
                handler.postDelayed({ if (alive) update() }, 300L)
            })
        }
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
        val card = Ui.card(this, R.color.teal_tint, 28)
        card.gravity = Gravity.CENTER_HORIZONTAL
        card.addView(Ui.label(this, "Masofa", 14f, R.color.text_second, weight = 600).apply { gravity = Gravity.CENTER })
        distance = Ui.label(this, "0,00", 64f, heading = true).apply { gravity = Gravity.CENTER }
        card.addView(distance)
        card.addView(Ui.label(this, "kilometr", 16f, weight = 600).apply { gravity = Gravity.CENTER })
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
        val (timeCard, timeValue) = metric("Vaqt")
        val (paceCard, paceValue) = metric("Daq / km")
        val (kcalCard, kcalValue) = metric("Kkal")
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
        pauseButton = Ui.button(this, "Pauza", primary = false) {
            RunService.command(this, if (RunService.paused) RunService.ACTION_RESUME else RunService.ACTION_PAUSE, who)
            handler.postDelayed({ if (alive) update() }, 200L)
        }
        val stop = Ui.button(this, "Tugatish") {
            AlertDialog.Builder(this)
                .setMessage("Yugurish tugatilsinmi?")
                .setPositiveButton("Tugatish") { _, _ ->
                    RunService.command(this, RunService.ACTION_STOP, who)
                    handler.postDelayed({ if (alive) update() }, 300L)
                }
                .setNegativeButton("Davom etish", null)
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
        kcal?.text = Burn.run(metres, HealthSync.weight(this, who)).toString()
        pauseButton?.text = if (RunService.paused) "Davom etish" else "Pauza"
        gps?.text = when {
            RunService.paused -> "Pauza: masofa sanalmayapti."
            !RunService.located -> "GPS qidirilmoqda… Ochiq joyda tezroq topadi."
            else -> "GPS ishlayapti · ${Format.number(stepCount)} qadam. Telefonni choʻntakka solsangiz boʻladi."
        }
        val bar = progress ?: return
        val part = if (goal > 0) (metres * 100 / goal).toInt().coerceIn(0, 100) else 0
        bar.removeAllViews()
        bar.addView(View(this).apply { background = Ui.rounded(this@RunActivity, R.color.teal, 5) }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, part.toFloat()))
        bar.addView(View(this), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, (100 - part).toFloat()))
        val rest = goal - metres.toInt()
        left?.text = if (rest > 0) "Maqsadgacha ${Format.km(rest.toDouble())} km qoldi" else "Maqsad bajarildi!"
    }

    // --- After the run -----------------------------------------------------------------------------

    private fun done() {
        val run = RunService.finished ?: return
        val metres = run.optInt("distance_m").toDouble()
        val seconds = run.optInt("seconds")
        val points = run.optJSONArray("route")?.let { HealthSync.parse(it) }.orEmpty()
        val kg = HealthSync.weight(this, who)
        body.addView(Ui.label(this, if (goal in 1..metres.toInt()) "Maqsad bajarildi!" else "Barakalla!", 22f, heading = true))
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
        grid.addView(Ui.pair(this, tile("Masofa", "${Format.km(metres)} km"), tile("Vaqt", Format.clock(seconds)), 8))
        grid.addView(Ui.gap(this, 8))
        grid.addView(Ui.pair(this, tile("Oʻrtacha temp", "${Format.pace(seconds, metres)} /km"), tile("Sarfladi", "${Burn.run(metres, kg)} kkal", R.color.saffron_tint), 8))
        body.addView(grid)
        val splits = Route.splits(points)
        if (splits.isNotEmpty()) {
            body.addView(Ui.gap(this, 10))
            val card = Ui.card(this)
            card.addView(Ui.label(this, "Har kilometr", 15f, weight = 700))
            val slowest = splits.max().coerceAtLeast(1)
            for ((index, time) in splits.withIndex()) {
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    minimumHeight = Ui.dp(this@RunActivity, 30)
                }
                row.addView(Ui.label(this, "${index + 1} km", 14f, R.color.text_second), LinearLayout.LayoutParams(Ui.dp(this, 48), LinearLayout.LayoutParams.WRAP_CONTENT))
                row.addView(Bars.line(this, time / slowest.toFloat(), R.color.brand).apply {
                    (layoutParams as LinearLayout.LayoutParams).apply { width = 0; weight = 1f; topMargin = 0 }
                })
                row.addView(Ui.label(this, Format.clock(time), 14f, weight = 700).apply { gravity = Gravity.END }, LinearLayout.LayoutParams(Ui.dp(this, 56), LinearLayout.LayoutParams.WRAP_CONTENT))
                card.addView(row)
            }
            card.addView(Ui.label(this, "${Format.number(run.optInt("steps"))} qadam", 13f, R.color.text_second))
            body.addView(card)
        }
        body.addView(Ui.gap(this, 10))
        body.addView(Ui.label(this, "Kaloriya: $kg kg × ${Format.km(metres)} km ≈ ${Burn.run(metres, kg)} kkal (taxminan).", 13f, R.color.text_second))
        body.addView(Ui.gap(this, 6))
        sentLine = Ui.label(this, "", 14f, R.color.text_second)
        body.addView(sentLine)
        body.addView(Ui.gap(this, 16))
        body.addView(Ui.button(this, "Tayyor") { finish() })
        body.addView(Ui.gap(this, 10))
        body.addView(Ui.button(this, "Yana yugurish", primary = false) {
            fresh = true
            view = ""
            update()
        })
    }
}
