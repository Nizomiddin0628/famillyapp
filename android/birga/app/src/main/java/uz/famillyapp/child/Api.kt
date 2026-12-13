package uz.famillyapp.child

import android.os.Build
import org.json.JSONException
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

/**
 * One answer of the server. [status] 0 = no answer at all (no internet, time-out). [locate]: a
 * parent pressed "Hozir yangilash" (the X-Locate header, 0.11), so it reaches the phone even
 * without push.
 */
class Reply(val status: Int, val json: JSONObject?, val etag: String?, val locate: String? = null, val text: String = "") {
    val ok: Boolean get() = status in 200..299
    val offline: Boolean get() = status == 0

    /** The server's error code ("invalid_pairing_code", "device_not_paired", ...), or "". */
    val code: String get() = json?.optString("code").orEmpty()
}

/** Plain HTTPS calls with HttpURLConnection. Call only from a background thread. */
object Api {
    fun call(
        method: String,
        path: String,
        token: String? = null,
        body: Any? = null,
        etag: String? = null,
        timeoutMs: Int = 10_000,
    ): Reply = send(method, path, token, etag, timeoutMs) { connection ->
        if (body != null) {
            val bytes = body.toString().toByteArray(Charsets.UTF_8)
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json")
            connection.setFixedLengthStreamingMode(bytes.size)
            connection.outputStream.use { it.write(bytes) }
        }
    }

    /** A file in a multipart/form-data form, the way POST device/photos/ takes it. */
    fun upload(path: String, token: String, field: String, fileName: String, contentType: String, data: ByteArray): Reply =
        send("POST", path, token, null, 30_000) { connection ->
            val boundary = "birga" + UUID.randomUUID().toString().replace("-", "")
            val head = (
                "--$boundary\r\n" +
                    "Content-Disposition: form-data; name=\"$field\"; filename=\"$fileName\"\r\n" +
                    "Content-Type: $contentType\r\n\r\n"
                ).toByteArray(Charsets.UTF_8)
            val tail = "\r\n--$boundary--\r\n".toByteArray(Charsets.UTF_8)
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
            connection.setFixedLengthStreamingMode(head.size + data.size + tail.size)
            connection.outputStream.use {
                it.write(head)
                it.write(data)
                it.write(tail)
            }
        }

    private fun send(
        method: String,
        path: String,
        token: String?,
        etag: String?,
        timeoutMs: Int,
        writeBody: (HttpURLConnection) -> Unit,
    ): Reply {
        var connection: HttpURLConnection? = null
        return try {
            connection = URL(Config.API + path).openConnection() as HttpURLConnection
            connection.requestMethod = method
            connection.connectTimeout = timeoutMs
            connection.readTimeout = timeoutMs
            connection.setRequestProperty("Accept", "application/json")
            connection.setRequestProperty("User-Agent", "BirgaChild/${Config.APP_VERSION} (Android ${Build.VERSION.RELEASE})")
            if (token != null) connection.setRequestProperty("Authorization", "Device $token")
            if (etag != null) connection.setRequestProperty("If-None-Match", etag)
            writeBody(connection)
            val status = connection.responseCode
            val stream = if (status >= 400) connection.errorStream else connection.inputStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            val json = if (text.startsWith("{")) {
                try {
                    JSONObject(text)
                } catch (e: JSONException) {
                    null
                }
            } else {
                null
            }
            Reply(status, json, connection.getHeaderField("ETag"), connection.getHeaderField("X-Locate"), text)
        } catch (e: Exception) {
            // No internet, a time-out, a broken answer: all the same to the caller, who tries again later.
            Reply(0, null, null)
        } finally {
            connection?.disconnect()
        }
    }
}
