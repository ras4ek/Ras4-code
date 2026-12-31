package com.ras4ek.ras4code.margyt

import android.content.Context
import com.ras4ek.ras4code.data.str
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** The paired MargyT DevLink endpoint, as handed over by MargyT's pairing screen. */
class MargytLink(context: Context) {
    private val store = context.getSharedPreferences("margyt_devlink", Context.MODE_PRIVATE)

    val port: Int get() = store.getInt(KEY_PORT, 0)
    private val token: String get() = store.getString(KEY_TOKEN, "").orEmpty()

    val linked: Boolean get() = port > 0 && token.isNotEmpty()

    fun pair(port: Int, token: String) {
        store.edit().putInt(KEY_PORT, port).putString(KEY_TOKEN, token.trim()).apply()
    }

    fun clear() {
        store.edit().clear().apply()
    }

    /** Sends {"tool": ..., "args": {...}} with the pairing token and returns MargyT's JSON reply. */
    fun call(tool: String, args: JSONObject = JSONObject()): JSONObject {
        if (!linked) error("MargyT isn't paired")
        val c = URL("http://127.0.0.1:$port/").openConnection() as HttpURLConnection
        try {
            c.requestMethod = "POST"
            c.connectTimeout = 4000
            c.readTimeout = 30_000
            c.doOutput = true
            c.setRequestProperty("Authorization", "Bearer $token")
            c.setRequestProperty("Content-Type", "application/json")
            val body = JSONObject().put("tool", tool).put("args", args).toString().toByteArray(Charsets.UTF_8)
            c.outputStream.use { it.write(body) }
            val code = c.responseCode
            val text = (if (code in 200..299) c.inputStream else c.errorStream)
                ?.bufferedReader()?.use { it.readText() }.orEmpty()
            val reply = runCatching { JSONObject(text) }.getOrNull()
            if (code !in 200..299) {
                val said = reply?.str("error")?.takeIf { it.isNotBlank() } ?: text.take(200).ifBlank { "no answer" }
                error("MargyT answered HTTP $code: $said")
            }
            return reply ?: error("MargyT sent something that isn't JSON")
        } catch (e: IOException) {
            throw IllegalStateException("Can't reach MargyT on port $port: ${e.message ?: "connection failed"}", e)
        } finally {
            c.disconnect()
        }
    }

    private companion object {
        const val KEY_PORT = "port"
        const val KEY_TOKEN = "token"
    }
}
