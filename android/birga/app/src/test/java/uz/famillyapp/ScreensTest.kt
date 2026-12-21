package uz.famillyapp

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.ScrollView
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.Duration

/**
 * Pictures of the screens, drawn on the build machine without a phone (Robolectric's real
 * graphics), so a change to the look can be seen in the CI run's «Artifacts» (birga-screens).
 * It checks nothing: a screen that cannot open here is written down and skipped.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ScreensTest {

    private val out = File("build/screens").apply { mkdirs() }
    private val portrait = "w393dp-h852dp-port-xhdpi"
    private val landscape = "w852dp-h393dp-land-xhdpi"

    private fun shot(
        name: String,
        screen: Class<out Activity>,
        qualifiers: String = portrait,
        after: (Activity) -> Unit = {},
        extras: Intent.() -> Unit = {},
    ) {
        try {
            RuntimeEnvironment.setQualifiers(qualifiers)
            val app = RuntimeEnvironment.getApplication()
            shadowOf(app).grantPermissions(Manifest.permission.CAMERA)
            val intent = Intent(app, screen).apply(extras)
            val controller = Robolectric.buildActivity(screen, intent).setup()
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(5000))
            val activity = controller.get()
            // The child's home fills itself every two seconds once the phone is set up; here it is
            // filled once by hand, since the setup's permissions cannot be given on the build machine.
            // The parents' home draws the last saved answers once the opening logo has moved, which
            // needs a real screen: here they are drawn by hand.
            if (activity is uz.famillyapp.parent.MainActivity) {
                val saved = activity.javaClass.getDeclaredMethod("remembered").apply { isAccessible = true }.invoke(activity)
                if (saved != null) activity.javaClass.declaredMethods.first { it.name == "show" }.apply { isAccessible = true }.invoke(activity, saved)
                shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500))
            }
            if (activity is uz.famillyapp.child.MainActivity) {
                activity.javaClass.getDeclaredMethod("refresh").apply { isAccessible = true }.invoke(activity)
                shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500))
            }
            after(activity)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500))
            val root = activity.window.decorView
            save(root, File(out, "$name.png"))
            val scroll = find(root)
            val content = scroll?.getChildAt(0)
            if (content != null && content.height > root.height) {
                val bitmap = Bitmap.createBitmap(content.width, content.height, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(bitmap)
                canvas.drawColor(app.getColor(R.color.bg))
                content.draw(canvas)
                write(bitmap, File(out, "$name-full.png"))
            }
            controller.pause().stop().destroy()
            println("screen $name: ok")
        } catch (e: Throwable) {
            println("screen $name: failed: $e")
            e.printStackTrace()
        }
    }

    private fun find(view: View): ScrollView? {
        if (view is ScrollView) return view
        if (view is ViewGroup) for (i in 0 until view.childCount) find(view.getChildAt(i))?.let { return it }
        return null
    }

    private fun save(view: View, file: File) {
        val bitmap = Bitmap.createBitmap(view.width.coerceAtLeast(1), view.height.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        write(bitmap, file)
    }

    private fun write(bitmap: Bitmap, file: File) {
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        // A small copy for reading the pictures from the run's log, where artifacts are out of reach.
        val small = File(file.parentFile, "small/" + file.nameWithoutExtension + ".jpg").apply { parentFile?.mkdirs() }
        val scale = 0.5f
        val scaled = Bitmap.createScaledBitmap(bitmap, (bitmap.width * scale).toInt().coerceAtLeast(1), (bitmap.height * scale).toInt().coerceAtLeast(1), true)
        small.outputStream().use { scaled.compress(Bitmap.CompressFormat.JPEG, 72, it) }
    }

    /** Made-up family data, so the home screens draw as on a phone that was used before. */
    private fun seed() {
        val app = RuntimeEnvironment.getApplication()
        uz.famillyapp.child.Store.setActive(app, "Laylo", "Karimovlar", "Asia/Tashkent")
        val child = { id: String, name: String, used: Int, done: Int, total: Int, points: Int ->
            org.json.JSONObject().put("id", id).put("name", name).put("is_paired", true).put("used_seconds", used)
                .put("limit_minutes", 120).put("tasks_done", done).put("tasks_total", total).put("tasks_waiting", 1)
                .put("points_balance", points).put("last_seen_at", "2026-12-16T09:40:00Z").put("has_tasks", true).put("has_rewards", true)
        }
        val overview = org.json.JSONObject().put("date", "2026-12-16").put("pending_reviews", 2).put("unseen_alerts", 0)
            .put("children", org.json.JSONArray().put(child("c1", "Laylo", 3900, 2, 4, 120)).put(child("c2", "Bobur", 6100, 1, 3, 45)))
        val family = org.json.JSONObject().put("id", "f1").put("name", "Karimovlar").put("role", "parent")
            .put("plan", org.json.JSONObject().put("code", "free").put("limits", org.json.JSONObject().put("devices_per_child", 1)))
        val me = org.json.JSONObject().put("id", "u1").put("full_name", "Aziz Karimov")
        uz.famillyapp.parent.Session.setHome(app, org.json.JSONObject().put("me", me.toString())
            .put("families", org.json.JSONArray().put(family).toString()).put("overview", overview.toString()).toString())
    }

    /** Calls the screen's own drawing function with a made-up server answer, as if it had come. */
    private fun drawWith(activity: Activity, method: String, data: org.json.JSONObject) {
        activity.javaClass.declaredMethods.first { it.name == method }.apply { isAccessible = true }.invoke(activity, data)
    }

    /** families/<id>/dashboard/ as the server answers: two children, seven days (games.0005 era). */
    private fun dashboard(): org.json.JSONObject {
        fun days(seed: Int) = org.json.JSONArray().apply {
            for (i in 0 until 7) {
                put(
                    org.json.JSONObject().put("date", "2026-12-${10 + i}").put("screen_seconds", if (i == 2) 0 else (seed + i) * 600)
                        .put("tasks_total", if (i % 3 == 0) 0 else 3).put("tasks_done", i % 3).put("game_rounds", i % 2)
                        .put("game_correct", i).put("game_total", if (i % 2 == 0) 0 else 8),
                )
            }
        }
        val children = org.json.JSONArray()
            .put(org.json.JSONObject().put("id", "c1").put("name", "Laylo").put("avatar", "avatar_2").put("days", days(4)))
            .put(org.json.JSONObject().put("id", "c2").put("name", "Bobur").put("avatar", "avatar_1").put("days", days(9)))
        return org.json.JSONObject().put("date", "2026-12-16").put("children", children)
    }

    @Test
    fun screens() {
        // The role chooser first: once the made-up family is in, the app opens in a part.
        shot("01-start", StartActivity::class.java)
        seed()
        shot("10-exercise-squat", uz.famillyapp.health.ExerciseActivity::class.java) { putExtra("code", "squat") }
        shot("11-exercise-pushup", uz.famillyapp.health.ExerciseActivity::class.java) { putExtra("code", "pushup") }
        shot("12-camera-squat", uz.famillyapp.health.CameraCountActivity::class.java) { putExtra("code", "squat") }
        shot("13-camera-pushup-wide", uz.famillyapp.health.CameraCountWideActivity::class.java, landscape) { putExtra("code", "pushup") }
        shot("14-count-squat", uz.famillyapp.health.CountActivity::class.java) { putExtra("code", "squat") }
        shot("15-health", uz.famillyapp.health.HealthActivity::class.java)
        shot("20-child-home", uz.famillyapp.child.MainActivity::class.java)
        shot("21-child-games", uz.famillyapp.child.GamesActivity::class.java)
        shot("21b-child-games-camera", uz.famillyapp.child.GamesActivity::class.java, after = {
            it.javaClass.getDeclaredField("camera").apply { isAccessible = true }.setBoolean(it, true)
            it.javaClass.getDeclaredMethod("show").apply { isAccessible = true }.invoke(it)
        })
        shot("22b-bubbles", uz.famillyapp.child.BubbleGameActivity::class.java)
        shot("27b-arcade-order", uz.famillyapp.child.ArcadeActivity::class.java) { putExtra("game", "order") }
        shot("27c-arcade-catch", uz.famillyapp.child.ArcadeActivity::class.java) { putExtra("game", "catch") }
        shot("22-move-game", uz.famillyapp.child.MoveGameActivity::class.java, landscape) { putExtra("game", "hands") }
        shot("23-runner", uz.famillyapp.child.RunnerActivity::class.java, landscape)
        shot("24-child-rewards", uz.famillyapp.child.RewardsActivity::class.java)
        shot("25-child-about", uz.famillyapp.child.AboutActivity::class.java)
        shot("26-game-memory", uz.famillyapp.child.GameActivity::class.java) { putExtra("game", "memory") }
        shot("27-game-count", uz.famillyapp.child.GameActivity::class.java) { putExtra("game", "count") }
        shot("28-puzzle-sudoku", uz.famillyapp.child.PuzzleActivity::class.java) { putExtra("game", "sudoku") }
        shot("29-child-pair", uz.famillyapp.child.PairActivity::class.java)
        shot("30-parent-home", uz.famillyapp.parent.MainActivity::class.java)
        shot("32-parent-dashboard", uz.famillyapp.parent.DashboardActivity::class.java, after = { drawWith(it, "draw", dashboard()) }) {
            putExtra("family", "f1")
        }
        shot("31-parent-login", uz.famillyapp.parent.LoginActivity::class.java)
        shot("31b-parent-login-code", uz.famillyapp.parent.LoginActivity::class.java, after = {
            it.javaClass.getDeclaredField("sentTo").apply { isAccessible = true }.set(it, "+998901234567")
            it.javaClass.getDeclaredMethod("showCodeStep").apply { isAccessible = true }.invoke(it)
            val code = it.javaClass.getDeclaredField("code").apply { isAccessible = true }.get(it) as android.widget.EditText
            code.setText("12")
        })
        val app = RuntimeEnvironment.getApplication()
        Look.set(app, Look.DARK)
        shot("31c-parent-login-dark", uz.famillyapp.parent.LoginActivity::class.java)
        Look.set(app, Look.SYSTEM)
        shot("33-child-page", uz.famillyapp.parent.ChildActivity::class.java, after = { drawChild(it, menu = false) }) { childExtras() }
        shot("33b-child-page-menu", uz.famillyapp.parent.ChildActivity::class.java, after = { drawChild(it, menu = true) }) { childExtras() }
        shot("34-diary", uz.famillyapp.parent.DiaryReportActivity::class.java, after = {
            it.javaClass.getDeclaredField("data").apply { isAccessible = true }.set(it, diary())
            it.javaClass.getDeclaredField("loaded").apply { isAccessible = true }.setBoolean(it, true)
            it.javaClass.getDeclaredMethod("draw").apply { isAccessible = true }.invoke(it)
        }) { childExtras() }
        shot("35-pin-make", uz.famillyapp.parent.PinActivity::class.java) { putExtra(uz.famillyapp.parent.PinActivity.EXTRA_MODE, uz.famillyapp.parent.PinActivity.MAKE) }
        shot("35b-pin-open", uz.famillyapp.parent.PinActivity::class.java, after = {
            it.javaClass.getDeclaredField("typed").apply { isAccessible = true }.set(it, "12")
            it.javaClass.getDeclaredMethod("drawDots").apply { isAccessible = true }.invoke(it)
        }) { putExtra(uz.famillyapp.parent.PinActivity.EXTRA_MODE, uz.famillyapp.parent.PinActivity.OPEN) }
        shot("40-dev", DevActivity::class.java)
        shot("42-ninja", uz.famillyapp.child.NinjaGameActivity::class.java, after = { playing(it, ninja = true) })
        shot("43-wall", uz.famillyapp.child.WallGameActivity::class.java, after = { playing(it, ninja = false) })
        dialogShot("41-dialog-delete") {
            uz.famillyapp.Ask(it).setMessage("Matematika oʻchirilsinmi? Uning darslari, uy vazifalari va baholari ham oʻchadi.")
                .setPositiveButton("Oʻchirish", null).setNegativeButton("Bekor qilish", null).create()
        }
        dialogShot("41b-dialog-pick") {
            uz.famillyapp.Ask(it).setTitle("Matematikadan qanday oʻqiydi?")
                .setItems(arrayOf("5 — aʼlo", "4 — yaxshi", "3 — oʻrta", "2 — qoniqarsiz", "Fanni oʻchirish"), null)
                .setNegativeButton("Bekor qilish", null).create()
        }
        Look.set(app, Look.DARK)
        dialogShot("41c-dialog-ask-dark") {
            val field = android.widget.EditText(it).apply { setText("Shaxmat") }
            uz.famillyapp.Ask(it).setMessage("Oʻz faningiz").setView(field)
                .setPositiveButton("Qoʻshish", null).setNegativeButton("Bekor qilish", null).create()
        }
        Look.set(app, Look.SYSTEM)
    }

    /**
     * A camera game in the middle of a round, without a camera: a made-up body, the round's clock
     * moved on by hand, so the screen shows what the child sees while playing.
     */
    private fun playing(activity: Activity, ninja: Boolean) {
        val base = uz.famillyapp.child.BodyGameActivity::class.java
        fun field(name: String) = base.getDeclaredField(name).apply { isAccessible = true }
        val j = HashMap<Int, uz.famillyapp.health.Joint>()
        fun put(type: Int, x: Float, y: Float) { j[type] = uz.famillyapp.health.Joint(x, y, 0.95f) }
        val J = uz.famillyapp.health.Joints
        put(J.NOSE, 240f, 230f); put(J.LEFT_SHOULDER, 285f, 290f); put(J.RIGHT_SHOULDER, 195f, 290f)
        put(J.LEFT_ELBOW, 300f, 350f); put(J.RIGHT_ELBOW, 180f, 350f); put(J.LEFT_WRIST, 305f, 410f); put(J.RIGHT_WRIST, 175f, 410f)
        put(J.LEFT_HIP, 270f, 440f); put(J.RIGHT_HIP, 210f, 440f)
        val frame = uz.famillyapp.health.PoseFrame(480, 640, j)
        val picture = field("picture").get(activity) as uz.famillyapp.health.PoseView
        picture.setGeometry(640, 480, 90, true)
        field("stopped").setBoolean(activity, false)
        field("state").setInt(activity, 2)
        field("lastFrame").set(activity, frame)
        field("level").setInt(activity, 6)
        val advance = activity.javaClass.getDeclaredMethod("advance", Long::class.javaPrimitiveType).apply { isAccessible = true }
        val active = field("activeMs")
        if (ninja) {
            // Three things on the way: time moves on in small steps, as on a phone.
            var t = 0L
            while (t < 4_000L) {
                t += 50L
                active.setLong(activity, t)
                advance.invoke(activity, 50L)
            }
        } else {
            val cls = activity.javaClass
            fun own(name: String) = cls.getDeclaredField(name).apply { isAccessible = true }
            own("matchingNow").setBoolean(activity, true)
            var t = 0L
            while (t < 3_600L) {
                t += 50L
                active.setLong(activity, t)
                advance.invoke(activity, 50L)
            }
        }
        picture.invalidate()
    }

    /** A question box as the app shows it, drawn on its own at the phone's width. */
    private fun dialogShot(name: String, build: (Activity) -> android.app.AlertDialog) {
        try {
            RuntimeEnvironment.setQualifiers(portrait)
            val controller = Robolectric.buildActivity(DevActivity::class.java).setup()
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(1000))
            val dialog = build(controller.get())
            dialog.show()
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500))
            val view = dialog.window!!.decorView
            val width = controller.get().window.decorView.width.coerceAtLeast(786)
            view.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(1600, View.MeasureSpec.AT_MOST))
            view.layout(0, 0, view.measuredWidth, view.measuredHeight)
            val bitmap = Bitmap.createBitmap(view.measuredWidth.coerceAtLeast(1), view.measuredHeight.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            canvas.drawColor(0xFF808080.toInt())
            view.draw(canvas)
            write(bitmap, File(out, "$name.png"))
            dialog.dismiss()
            controller.pause().stop().destroy()
            println("screen $name: ok")
        } catch (e: Throwable) {
            println("screen $name: failed: $e")
            e.printStackTrace()
        }
    }

    private fun Intent.childExtras() {
        putExtra("child", "c1")
        putExtra("family", "f1")
        putExtra("name", "Laylo")
        putExtra("parent", "1")
    }

    /** children/<id>/diary/ as the server answers: four subjects, two of them marked. */
    private fun diary(): org.json.JSONObject {
        fun subject(id: String, name: String, mark: Int?, share: Int) = org.json.JSONObject().put("id", id).put("name", name)
            .put("average", org.json.JSONObject.NULL).put("grades", 0).put("mark", mark ?: org.json.JSONObject.NULL)
            .put("low_interest", false).put("topic", "other").put("level", mark?.toDouble() ?: 4.5).put("share", share)
        return org.json.JSONObject().put("today", "2026-12-16")
            .put("subjects", org.json.JSONArray().put(subject("s1", "Matematika", 3, 46)).put(subject("s2", "Ona tili", 5, 9))
                .put(subject("s3", "Ingliz tili", null, 22)).put(subject("s4", "Tabiatshunoslik", null, 23)))
            .put("timetable", org.json.JSONArray()).put("homework", org.json.JSONArray()).put("grades", org.json.JSONArray())
    }

    /** The parent's page of one child drawn with made-up answers (no place: the map needs a phone). */
    private fun drawChild(activity: Activity, menu: Boolean) {
        val info = org.json.JSONObject().put("id", "c1").put("name", "Laylo").put("birth_year", 2016).put("points_balance", 120)
            .put("weight_kg", 30).put("height_cm", 134)
        val devices = org.json.JSONArray().put(org.json.JSONObject().put("id", "d1").put("status", "active").put("manufacturer", "Samsung")
            .put("model", "A15").put("last_seen_at", "2026-12-16T09:40:00Z").put("app_version", "0.12.1"))
        val rule = org.json.JSONObject().put("daily_limit_minutes", 120).put("locked_until", org.json.JSONObject.NULL)
        val usage = org.json.JSONObject().put("total_seconds", 3900).put("apps", org.json.JSONArray())
        val task = { title: String, status: String? -> org.json.JSONObject().put("title", title).put("points", 5).put("repeat", "daily")
            .put("submission", if (status == null) org.json.JSONObject.NULL else org.json.JSONObject().put("status", status)) }
        val day = org.json.JSONObject().put("tasks", org.json.JSONArray().put(task("Tish yuvish", "approved"))
            .put(task("Kitob oʻqish", "pending")).put(task("Xonani yigʻish", null)))
        val health = org.json.JSONObject().put("steps_today", 4200).put("steps_goal", 6000)
        val type = Class.forName("uz.famillyapp.parent.ChildActivity\$Data")
        val data = type.declaredConstructors.first { it.parameterCount == 9 }.apply { isAccessible = true }
            .newInstance(info, devices, rule, usage, null, day, null, health, diary())
        activity.javaClass.declaredMethods.first { it.name == "show" && it.parameterCount == 1 }.apply { isAccessible = true }.invoke(activity, data)
        if (menu) activity.javaClass.getDeclaredMethod("openMenu").apply { isAccessible = true }.invoke(activity)
    }

    /**
     * Every screen of the app opened once, with no data and no network: a screen that closes the
     * app here would close it on a phone too. Only the failures are printed ("sweep ... failed").
     */
    @Test
    fun sweep() {
        seed()
        val app = RuntimeEnvironment.getApplication()
        val info = app.packageManager.getPackageInfo(app.packageName, android.content.pm.PackageManager.GET_ACTIVITIES)
        var opened = 0
        for (activity in info.activities.orEmpty()) {
            val type = try {
                @Suppress("UNCHECKED_CAST")
                Class.forName(activity.name) as Class<out Activity>
            } catch (e: Throwable) {
                continue
            }
            try {
                RuntimeEnvironment.setQualifiers(portrait)
                val controller = Robolectric.buildActivity(type, Intent(app, type).putExtra("family", "f1").putExtra("child", "c1")).setup()
                shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(3000))
                controller.pause().stop().destroy()
                opened++
            } catch (e: Throwable) {
                println("sweep ${activity.name}: failed: $e")
                e.printStackTrace()
            }
        }
        println("sweep: $opened screens opened")
    }
}
