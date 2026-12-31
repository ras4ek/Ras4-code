package com.ras4ek.ras4code.engine

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.ServerSocket
import java.net.URL
import java.security.SecureRandom
import java.util.Base64

/**
 * Runs the real opencode (`opencode serve`) on localhost. The executable ships as
 * lib/arm64-v8a/libopencode.so because Android only lets apps run binaries from the
 * native library directory.
 */
class Engine(private val context: Context) {
    private var process: Process? = null
    private val startLock = Mutex()

    var port: Int = 0
        private set

    val password: String = ByteArray(24)
        .also { SecureRandom().nextBytes(it) }
        .let { Base64.getUrlEncoder().withoutPadding().encodeToString(it) }

    val home: File get() = File(context.filesDir, "home")
    val workspace: File get() = File(context.filesDir, "workspace")
    val config: File get() = File(home, ".config/opencode")
    val log: File get() = File(context.filesDir, "opencode.log")
    private val tmp: File get() = File(context.cacheDir, "tmp")
    private val savedEnvFile: File get() = File(context.filesDir, "engine-env.json")

    val running: Boolean get() = process?.isAlive == true

    /** Extra environment (built-in config, Alpine paths, Claude bridge). */
    var extraEnv: () -> Map<String, String> = { emptyMap() }

    /** Called right before a fresh process starts, on a background thread. */
    var beforeStart: () -> Unit = {}

    fun baseEnv(): Map<String, String> = mapOf(
        "HOME" to home.absolutePath,
        "XDG_CONFIG_HOME" to File(home, ".config").absolutePath,
        "XDG_DATA_HOME" to File(home, ".local/share").absolutePath,
        "XDG_STATE_HOME" to File(home, ".local/state").absolutePath,
        "XDG_CACHE_HOME" to File(home, ".cache").absolutePath,
        "TMPDIR" to tmp.absolutePath,
        "SHELL" to "/system/bin/sh",
        "PATH" to (System.getenv("PATH") ?: "/system/bin"),
    )

    private fun readSavedEnv(): Map<String, String> = runCatching {
        val o = JSONObject(savedEnvFile.readText())
        val result = LinkedHashMap<String, String>()
        val keys = o.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            result[key] = o.optString(key)
        }
        result
    }.getOrDefault(emptyMap())

    private fun writeSavedEnv(env: Map<String, String>) = runCatching {
        val o = JSONObject()
        for ((key, value) in env) o.put(key, value)
        savedEnvFile.writeText(o.toString())
    }

    suspend fun start(): Unit = withContext(Dispatchers.IO) {
        startLock.withLock {
            if (running) return@withLock
            val binary = File(context.applicationInfo.nativeLibraryDir, "libopencode.so")
            if (!binary.exists()) error("opencode is missing from the app: $binary")
            port = ServerSocket(0).use { it.localPort }
            for (dir in listOf(home, workspace, tmp, config)) dir.mkdirs()
            beforeStart()
            val fresh = runCatching { extraEnv() }.getOrDefault(emptyMap())
            val merged = readSavedEnv() + fresh
            if (fresh.isNotEmpty()) writeSavedEnv(merged)
            val builder = ProcessBuilder(
                binary.absolutePath,
                "serve",
                "--hostname", "127.0.0.1",
                "--port", port.toString(),
            )
                .directory(workspace)
                .redirectErrorStream(true)
                .redirectOutput(log)
            builder.environment().putAll(baseEnv() + merged + ("OPENCODE_PASSWORD" to password))
            process = builder.start()

            // Wait for the API to answer; the very first start also builds its database.
            val deadline = System.currentTimeMillis() + 60_000L
            while (System.currentTimeMillis() < deadline) {
                if (!running) error("opencode stopped: " + log.readText().takeLast(1500))
                if (ping()) return@withLock
                delay(250)
            }
            error("opencode didn't start in a minute: " + log.readText().takeLast(1500))
        }
    }

    private fun ping(): Boolean = runCatching {
        val conn = URL("http://127.0.0.1:$port/api/info").openConnection() as HttpURLConnection
        conn.connectTimeout = 500
        conn.readTimeout = 2_000
        conn.setRequestProperty("Authorization", auth())
        try {
            conn.responseCode == 200
        } finally {
            conn.disconnect()
        }
    }.getOrDefault(false)

    fun auth(): String {
        val raw = "opencode:$password".toByteArray(Charsets.UTF_8)
        return "Basic " + Base64.getEncoder().encodeToString(raw)
    }

    fun stop() {
        process?.destroy()
        process = null
    }
}
