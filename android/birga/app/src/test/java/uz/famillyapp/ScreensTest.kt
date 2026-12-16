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

    private fun shot(name: String, screen: Class<out Activity>, qualifiers: String = portrait, extras: Intent.() -> Unit = {}) {
        try {
            RuntimeEnvironment.setQualifiers(qualifiers)
            val app = RuntimeEnvironment.getApplication()
            shadowOf(app).grantPermissions(Manifest.permission.CAMERA)
            val intent = Intent(app, screen).apply(extras)
            val controller = Robolectric.buildActivity(screen, intent).setup()
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(1200))
            val activity = controller.get()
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

    @Test
    fun screens() {
        shot("01-start", StartActivity::class.java)
        shot("10-exercise-squat", uz.famillyapp.health.ExerciseActivity::class.java) { putExtra("code", "squat") }
        shot("11-exercise-pushup", uz.famillyapp.health.ExerciseActivity::class.java) { putExtra("code", "pushup") }
        shot("12-camera-squat", uz.famillyapp.health.CameraCountActivity::class.java) { putExtra("code", "squat") }
        shot("13-camera-pushup-wide", uz.famillyapp.health.CameraCountWideActivity::class.java, landscape) { putExtra("code", "pushup") }
        shot("14-count-squat", uz.famillyapp.health.CountActivity::class.java) { putExtra("code", "squat") }
        shot("15-health", uz.famillyapp.health.HealthActivity::class.java)
        shot("20-child-home", uz.famillyapp.child.MainActivity::class.java)
        shot("21-child-games", uz.famillyapp.child.GamesActivity::class.java)
        shot("22-move-game", uz.famillyapp.child.MoveGameActivity::class.java, landscape) { putExtra("game", "hands") }
        shot("23-runner", uz.famillyapp.child.RunnerActivity::class.java, landscape)
        shot("30-parent-home", uz.famillyapp.parent.MainActivity::class.java)
        shot("31-parent-login", uz.famillyapp.parent.LoginActivity::class.java)
        shot("40-dev", DevActivity::class.java)
    }
}
