package com.ras4ek.ras4code.engine

import com.ras4ek.ras4code.data.str
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.job
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import kotlin.coroutines.coroutineContext

class ApiError(val code: Int, message: String) : Exception(message)

/** Client for the local opencode HTTP API. */
class Api(private val engine: Engine) {
    private fun connection(path: String, readTimeoutMs: Int = 120_000): HttpURLConnection =
        (URL("http://127.0.0.1:${engine.port}$path").openConnection() as HttpURLConnection).apply {
            connectTimeout = 5_000
            readTimeout = readTimeoutMs
            setRequestProperty("Authorization", engine.auth())
        }

    suspend fun call(method: String, path: String, body: JSONObject? = null): JSONObject = withContext(Dispatchers.IO) {
        val conn = connection(path)
        try {
            // Android's implementation (OkHttp underneath) supports PATCH, unlike the desktop JDK.
            conn.requestMethod = method
            if (body != null) {
                conn.doOutput = true
                conn.setRequestProperty("Content-Type", "application/json")
                conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val raw = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (code !in 200..299) {
                val parsed = runCatching { JSONObject(raw) }.getOrNull()
                val message = parsed?.str("message")
                    ?: parsed?.optJSONObject("error")?.str("message")
                    ?: raw.take(400).ifBlank { "HTTP $code" }
                throw ApiError(code, message)
            }
            if (raw.isBlank()) JSONObject()
            else runCatching { JSONObject(raw) }.getOrElse { JSONObject().put("text", raw) }
        } finally {
            conn.disconnect()
        }
    }

    suspend fun get(path: String): JSONObject = call("GET", path)

    suspend fun post(path: String, body: JSONObject = JSONObject()): JSONObject = call("POST", path, body)

    suspend fun delete(path: String): JSONObject = call("DELETE", path)

    /** Streams opencode events as server-sent events until cancelled or disconnected. */
    suspend fun events(on: (JSONObject) -> Unit) = withContext(Dispatchers.IO) {
        val conn = connection("/api/event", 0)
        conn.setRequestProperty("Accept", "text/event-stream")
        val disconnectOnCancel = coroutineContext.job.invokeOnCompletion { runCatching { conn.disconnect() } }
        try {
            if (conn.responseCode != 200) throw ApiError(conn.responseCode, "events: HTTP ${conn.responseCode}")
            val pending = StringBuilder()
            conn.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
                while (true) {
                    val line = reader.readLine() ?: break
                    when {
                        line.isEmpty() -> {
                            if (pending.isNotEmpty()) {
                                runCatching { JSONObject(pending.toString()) }.getOrNull()?.let(on)
                                pending.setLength(0)
                            }
                        }
                        line.startsWith("data:") -> pending.append(line.substring(5).trimStart())
                    }
                }
            }
        } finally {
            disconnectOnCancel.dispose()
            conn.disconnect()
        }
    }

    companion object {
        fun enc(s: String): String = URLEncoder.encode(s, "UTF-8").replace("+", "%20")
    }
}
