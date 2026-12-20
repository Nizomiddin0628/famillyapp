package uz.famillyapp.parent

import android.content.Context
import android.os.Build
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant
import kotlin.math.abs

/**
 * One answer of the server. [status] 0 = no answer at all; then [failure] names what went wrong on
 * the way ("UnknownHostException": the address was not found, "SSLHandshakeException": no secure
 * connection, "SocketTimeoutException": no answer in time), so the screen can say why.
 */
class Reply(val status: Int, val text: String, val bytes: ByteArray? = null, val failure: String = "") {
    val ok: Boolean get() = status in 200..299
    val offline: Boolean get() = status == 0

    val obj: JSONObject? by lazy {
        if (text.startsWith("{")) {
            try {
                JSONObject(text)
            } catch (e: JSONException) {
                null
            }
        } else {
            null
        }
    }

    val arr: JSONArray by lazy {
        if (text.startsWith("[")) {
            try {
                JSONArray(text)
            } catch (e: JSONException) {
                JSONArray()
            }
        } else {
            JSONArray()
        }
    }

    /** The server's error code ("plan_limit", "invalid_code", ...), or "". */
    val code: String get() = obj?.optString("code").orEmpty()
}

/**
 * Plain HTTPS calls as the signed-in parent. Call only from a background thread.
 * An access token lives 30 minutes: on a 401 a new one is taken with the refresh token once, and
 * when that is refused too (signed out on another phone, account removed) the sign-in is forgotten.
 */
object Api {
    /** How far the server's clock is ahead of this phone's, from the Date header of the last answer. */
    @Volatile
    private var serverAheadMs = 0L

    /**
     * True once the server answered without the API level this app needs: it was not updated
     * after the app's code was. The home screen says so, since saving new things then fails.
     */
    @Volatile var serverOld = false
        private set

    /**
     * The moment now by the server's clock. "Lock for 30 minutes" is sent as a moment in time and
     * the child's phone checks it against the server's clock, so a wrong clock on the parent's
     * phone must not make the lock shorter or longer.
     */
    fun now(): Instant = Instant.now().plusMillis(serverAheadMs)

    fun call(context: Context, method: String, path: String, body: Any? = null, auth: Boolean = true): Reply {
        val reply = send(method, Config.API + path, body, if (auth) Session.access(context) else null)
        if (!auth || reply.status != 401) return reply
        val renewed = renew(context)
        return if (renewed.ok) send(method, Config.API + path, body, Session.access(context)) else renewed
    }

    /** A picture behind the parent's sign-in (a task photo). [path] starts with /api/v1/. */
    fun picture(context: Context, path: String): ByteArray? {
        var reply = send("GET", Config.HOST + path, null, Session.access(context), binary = true)
        if (reply.status == 401 && renew(context).ok) reply = send("GET", Config.HOST + path, null, Session.access(context), binary = true)
        return if (reply.ok) reply.bytes else null
    }

    /**
     * A new access token. When the server refuses the refresh token (signed out, account removed)
     * the sign-in is forgotten; with no internet it is kept and the caller sees "offline".
     */
    private fun renew(context: Context): Reply {
        val refresh = Session.refresh(context)
        if (refresh.isEmpty()) {
            Session.signOut(context)
            return Reply(401, "")
        }
        val reply = send("POST", Config.API + "auth/refresh/", JSONObject().put("refresh", refresh), null)
        val access = reply.obj?.optString("access").orEmpty()
        when {
            reply.ok && access.isNotEmpty() -> {
                Session.setAccess(context, access)
                // A refresh token in the second half of its 90 days comes back with a new one: a
                // phone that is used stays signed in instead of asking for an SMS every three months.
                val newer = reply.obj?.optString("refresh").orEmpty()
                if (newer.isNotEmpty() && Session.signedIn(context)) Session.setRefresh(context, newer)
            }
            reply.status == 401 || reply.status == 400 -> {
                // The server ended this sign-in: whoever signs in next makes their own code.
                AppLock.clear(context)
                Session.signOut(context)
            }
        }
        return reply
    }

    /**
     * The most telling exception in the chain: "certificate not trusted" is often wrapped in an
     * SSLHandshakeException, and that cause is what says what is wrong.
     */
    private fun failureName(e: Throwable): String {
        var cause: Throwable? = e
        var name = e.javaClass.simpleName
        while (cause != null) {
            val simple = cause.javaClass.simpleName
            if (simple.contains("Certificate") || simple.contains("CertPath")) name = simple
            cause = cause.cause?.takeIf { it !== cause }
        }
        return name
    }

    private fun send(method: String, url: String, body: Any?, token: String?, binary: Boolean = false): Reply {
        var connection: HttpURLConnection? = null
        return try {
            connection = URL(url).openConnection() as HttpURLConnection
            connection.requestMethod = method
            connection.connectTimeout = 15_000
            connection.readTimeout = 20_000
            connection.setRequestProperty("Accept", if (binary) "*/*" else "application/json")
            connection.setRequestProperty("User-Agent", "BirgaParent/${Config.APP_VERSION} (Android ${Build.VERSION.RELEASE})")
            if (!token.isNullOrEmpty()) connection.setRequestProperty("Authorization", "Bearer $token")
            if (body != null) {
                val bytes = body.toString().toByteArray(Charsets.UTF_8)
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json")
                connection.setFixedLengthStreamingMode(bytes.size)
                connection.outputStream.use { it.write(bytes) }
            }
            val status = connection.responseCode
            // The Date header counts in whole seconds and the answer takes time to arrive: a
            // difference of a few seconds is the network, not the clock.
            val serverDate = connection.getHeaderFieldDate("Date", 0L)
            if (serverDate > 0L) {
                val ahead = serverDate - System.currentTimeMillis()
                serverAheadMs = if (abs(ahead) < 10_000L) 0L else ahead
            }
            if (status in 200..499 && status != 404) {
                val level = connection.getHeaderField("X-Birga-Api")?.toIntOrNull() ?: 0
                serverOld = level < Config.NEEDS_API
            }
            val stream = if (status >= 400) connection.errorStream else connection.inputStream
            if (binary && status in 200..299) {
                Reply(status, "", stream?.use { it.readBytes() })
            } else {
                Reply(status, stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty())
            }
        } catch (e: Exception) {
            Reply(0, "", failure = failureName(e))
        } finally {
            connection?.disconnect()
        }
    }
}
