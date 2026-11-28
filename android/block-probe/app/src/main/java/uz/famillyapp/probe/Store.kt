package uz.famillyapp.probe

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Settings of the probe: which apps to block and whether protection is on. */
object Prefs {
    private const val FILE = "probe"
    private const val KEY_BLOCKED = "blocked"
    private const val KEY_ENABLED = "enabled"

    private fun prefs(context: Context) = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun blocked(context: Context): Set<String> =
        prefs(context).getStringSet(KEY_BLOCKED, null)?.toSet() ?: emptySet()

    fun setBlocked(context: Context, packages: Set<String>) {
        prefs(context).edit().putStringSet(KEY_BLOCKED, HashSet(packages)).apply()
    }

    fun enabled(context: Context): Boolean = prefs(context).getBoolean(KEY_ENABLED, false)

    fun setEnabled(context: Context, value: Boolean) {
        prefs(context).edit().putBoolean(KEY_ENABLED, value).apply()
    }
}

/**
 * A plain text journal in the app's own folder, one line per event:
 *   2026-11-30 14:05:00|TYPE|details
 * Types: START, ALIVE, STOP, USER_STOP, TASK_REMOVED, BOOT, BLOCK, ERROR.
 * It is what the 24-hour test is judged by, and what "Send the journal" shares.
 */
object ProbeLog {
    private const val FILE = "probe-log.txt"
    private const val MAX_BYTES = 512 * 1024
    private const val KEEP_LINES = 3000
    const val TIME_PATTERN = "yyyy-MM-dd HH:mm:ss"
    private val format = SimpleDateFormat(TIME_PATTERN, Locale.US)

    @Synchronized
    fun add(context: Context, type: String, details: String = "") {
        try {
            val file = File(context.filesDir, FILE)
            if (file.length() > MAX_BYTES) {
                val keep = file.readLines().takeLast(KEEP_LINES)
                file.writeText(keep.joinToString(separator = "\n", postfix = "\n"))
            }
            file.appendText("${format.format(Date())}|$type|$details\n")
        } catch (e: Exception) {
            // A full disk must never stop the blocking itself.
        }
    }

    @Synchronized
    fun lines(context: Context): List<String> {
        val file = File(context.filesDir, FILE)
        return if (file.exists()) file.readLines() else emptyList()
    }

    @Synchronized
    fun clear(context: Context) {
        File(context.filesDir, FILE).delete()
    }
}
