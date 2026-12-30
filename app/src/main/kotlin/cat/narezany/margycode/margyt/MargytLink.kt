package cat.narezany.margycode.margyt

import android.content.Context
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** The paired MargyT DevLink endpoint, as handed over by its pairing screen. */
class MargytLink(context: Context) {
    private val prefs = context.getSharedPreferences("margyt_devlink", Context.MODE_PRIVATE)

    val linked: Boolean
        get() = prefs.getInt("port", 0) > 0 && prefs.getString("token", "").orEmpty().isNotEmpty()

    val port: Int get() = prefs.getInt("port", 0)

    fun pair(port: Int, token: String) {
        prefs.edit().putInt("port", port).putString("token", token).apply()
    }

    fun clear() {
        prefs.edit().clear().apply()
    }

    /** POST {"tool": ..., "args": {...}} with the pairing token; returns the JSON reply. */
    fun call(tool: String, args: JSONObject = JSONObject()): JSONObject {
        val p = prefs.getInt("port", 0)
        val token = prefs.getString("token", "").orEmpty()
        if (p <= 0 || token.isEmpty()) error("Not connected")
        val c = URL("http://127.0.0.1:$p/").openConnection() as HttpURLConnection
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
            val text = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) error("MargyT answered HTTP $code")
            return JSONObject(text)
        } finally {
            c.disconnect()
        }
    }
}
