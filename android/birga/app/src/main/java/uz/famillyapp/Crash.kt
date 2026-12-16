package uz.famillyapp

import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.widget.Toast
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * When the app closes with an error, the reason is kept on this phone (files/last-crash.txt), and
 * the next screen that opens shows it once, with a button that copies it, so the family can send
 * it to us. Nothing is sent anywhere by itself. Only the error's own lines are kept: the screen,
 * the line of code and the phone's model, no data of the family.
 */
object Crash {
    private const val FILE = "last-crash.txt"
    private const val MAX_CHARS = 8000
    private var shownThisRun = false

    fun install(context: Context) {
        val app = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            try {
                File(app.filesDir, FILE).writeText(report(thread, error))
            } catch (_: Throwable) {
                // Keeping the reason must never stop the phone's own crash handling.
            }
            previous?.uncaughtException(thread, error)
        }
    }

    private fun report(thread: Thread, error: Throwable): String {
        val trace = StringWriter().also { error.printStackTrace(PrintWriter(it)) }.toString()
        val time = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
        val head = "Birga $APP_VERSION · Android ${Build.VERSION.RELEASE} (${Build.VERSION.SDK_INT}) · " +
            "${Build.MANUFACTURER} ${Build.MODEL} · $time · ${thread.name}\n"
        return (head + trace).take(MAX_CHARS)
    }

    /** Show the kept reason once, on the first screen after the crash. */
    fun showIfAny(activity: Activity) {
        if (shownThisRun) return
        shownThisRun = true
        val file = File(activity.filesDir, FILE)
        val text = try {
            if (file.exists()) file.readText() else return
        } catch (_: Throwable) {
            return
        }
        file.delete()
        AlertDialog.Builder(activity)
            .setTitle(tr("Ilova oxirgi marta xato bilan yopildi"))
            .setMessage(tr("Sababini nusxalab, bizga yuboring: tezroq tuzatamiz.") + "\n\n" + text.lineSequence().take(6).joinToString("\n"))
            .setPositiveButton(tr("Nusxa olish")) { _, _ ->
                val clipboard = activity.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("Birga", text))
                Toast.makeText(activity, tr("Nusxa olindi"), Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton(tr("Yopish"), null)
            .show()
    }
}
