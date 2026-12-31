package com.ras4ek.ras4code.mcp

import android.content.Context
import com.ras4ek.ras4code.Brain
import com.ras4ek.ras4code.data.jsonOf
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.SecureRandom
import java.util.Base64
import java.util.concurrent.atomic.AtomicBoolean

/** One MCP tool: what the model sees and what runs when it calls it. */
class McpTool(
    val name: String,
    val description: String,
    val schema: JSONObject,
    val call: (JSONObject) -> McpResult,
)

/** The result of a tool call, as MCP's tools/call result. */
class McpResult(val content: JSONArray, val isError: Boolean = false) {
    fun toJson(): JSONObject = JSONObject().put("content", content).put("isError", isError)

    companion object {
        fun text(text: String, error: Boolean = false) =
            McpResult(JSONArray().put(JSONObject().put("type", "text").put("text", text)), error)

        fun image(base64: String, mime: String = "image/jpeg", text: String? = null): McpResult {
            val arr = JSONArray()
            if (!text.isNullOrEmpty()) arr.put(JSONObject().put("type", "text").put("text", text))
            arr.put(JSONObject().put("type", "image").put("data", base64).put("mimeType", mime))
            return McpResult(arr)
        }
    }
}

fun toolSchema(required: List<String> = emptyList(), vararg props: Pair<String, JSONObject>): JSONObject {
    val properties = JSONObject()
    for ((name, value) in props) properties.put(name, value)
    val req = JSONArray()
    for (name in required) req.put(name)
    return JSONObject()
        .put("type", "object")
        .put("properties", properties)
        .put("required", req)
}

fun stringProp(description: String, enumValues: List<String>? = null): JSONObject {
    val o = JSONObject().put("type", "string").put("description", description)
    if (enumValues != null) {
        val arr = JSONArray()
        for (v in enumValues) arr.put(v)
        o.put("enum", arr)
    }
    return o
}

fun intProp(description: String): JSONObject =
    JSONObject().put("type", "integer").put("description", description)

fun numberProp(description: String): JSONObject =
    JSONObject().put("type", "number").put("description", description)

fun boolProp(description: String): JSONObject =
    JSONObject().put("type", "boolean").put("description", description)

/**
 * The app's own Model Context Protocol server, speaking the legacy Streamable HTTP dialect on
 * localhost. opencode connects to it as an ordinary remote MCP server and sees our tools with
 * the server name as their prefix: `phone_*` and `margyt_*`.
 *
 * It lives on the Application so a re-created activity keeps the same address and token as the
 * already-running opencode process. [bind] points it at the current Brain; tools are looked up on
 * each request so changes of preference take effect without losing the port.
 */
class BuiltinMcp(private val context: Context) {
    private val chatTools = ChatTools(context)
    @Volatile private var brain: Brain? = null
    @Volatile var port = 0
        private set
    private val token: String = run {
        val bytes = ByteArray(24)
        SecureRandom().nextBytes(bytes)
        Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }
    private val running = AtomicBoolean(false)
    private var server: ServerSocket? = null

    fun bind(b: Brain) {
        brain = b
    }

    @Synchronized
    fun start() {
        if (running.get() || port > 0) return
        val socket = ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"))
        server = socket
        port = socket.localPort
        running.set(true)
        Thread({
            while (running.get()) {
                val client = try {
                    socket.accept()
                } catch (_: Exception) {
                    if (!running.get()) break
                    continue
                }
                Thread({ serve(client) }, "ras4-mcp").apply {
                    isDaemon = true
                    start()
                }
            }
        }, "ras4-mcp-accept").apply {
            isDaemon = true
            start()
        }
    }

    @Synchronized
    fun stop() {
        running.set(false)
        port = 0
        runCatching { server?.close() }
        server = null
    }

    /** The MCP servers to put into opencode's in-memory config. */
    fun serversConfig(): JSONObject {
        val out = JSONObject()
        if (port <= 0) return out
        val b = brain
        if (b?.prefs?.phoneControl == true) out.put("phone", remote("phone"))
        out.put("margyt", remote("margyt"))
        out.put("chat", remote("chat"))
        return out
    }

    private fun remote(name: String) = jsonOf(
        "type" to "remote",
        "url" to "http://127.0.0.1:$port/$name",
        "headers" to JSONObject().put("Authorization", "Bearer $token"),
        "oauth" to false,
        "protocol" to "legacy",
    )

    private fun toolsFor(name: String): List<McpTool> {
        val b = brain ?: return emptyList()
        return when (name) {
            "phone" -> if (b.prefs.phoneControl) b.phoneTools.definitions() else emptyList()
            "margyt" -> b.margytTools.definitions(b)
            "chat" -> chatTools.definitions(b)
            else -> emptyList()
        }
    }

    private fun serve(client: Socket) {
        try {
            client.soTimeout = 30_000
            val input = BufferedInputStream(client.getInputStream())
            val head = ByteArrayOutputStream()
            var matched = 0
            while (matched < 4) {
                val b = input.read()
                if (b < 0) return
                head.write(b)
                matched = when {
                    b == 13 -> if (matched == 2) 3 else 1
                    b == 10 -> if (matched == 1) 2 else if (matched == 3) 4 else 0
                    else -> 0
                }
            }
            val lines = head.toString("UTF-8").split("\r\n")
            val request = lines.firstOrNull().orEmpty().split(" ")
            val method = request.getOrNull(0).orEmpty()
            val path = request.getOrNull(1).orEmpty().substringBefore('?')
            var auth = ""
            var length = 0
            for (line in lines.drop(1)) {
                val colon = line.indexOf(':')
                if (colon <= 0) continue
                val key = line.substring(0, colon).trim().lowercase()
                val value = line.substring(colon + 1).trim()
                if (key == "authorization") auth = value
                if (key == "content-length") length = value.toIntOrNull() ?: 0
            }
            if (auth != "Bearer $token") {
                reply(client, 401, JSONObject().put("error", "unauthorized").toString())
                return
            }
            val serverName = when (path) {
                "/phone" -> "phone"
                "/margyt" -> "margyt"
                "/chat" -> "chat"
                else -> {
                    reply(client, 404, JSONObject().put("error", "not found").toString())
                    return
                }
            }
            if (method == "GET" || method == "DELETE") {
                reply(client, 405, JSONObject().put("error", "no server stream").toString(), extra = "Allow: POST\r\n")
                return
            }
            if (method != "POST") {
                reply(client, 405, JSONObject().put("error", "method not allowed").toString(), extra = "Allow: POST\r\n")
                return
            }
            if (length > 16 * 1024 * 1024) {
                reply(client, 413, JSONObject().put("error", "too large").toString())
                return
            }
            val body = ByteArray(length)
            var at = 0
            while (at < length) {
                val got = input.read(body, at, length - at)
                if (got < 0) break
                at += got
            }
            val text = String(body, 0, at, Charsets.UTF_8)
            val parsed = try {
                JSONTokener(text).nextValue()
            } catch (_: Exception) {
                reply(client, 400, rpcError(JSONObject.NULL, -32700, "Parse error").toString())
                return
            }
            when (parsed) {
                is JSONArray -> {
                    val answers = JSONArray()
                    for (i in 0 until parsed.length()) {
                        val item = parsed.optJSONObject(i) ?: continue
                        handle(serverName, item)?.let { answers.put(it) }
                    }
                    if (answers.length() == 0) reply(client, 202, null)
                    else reply(client, 200, answers.toString())
                }
                is JSONObject -> {
                    val answer = handle(serverName, parsed)
                    if (answer == null) reply(client, 202, null) else reply(client, 200, answer.toString())
                }
                else -> reply(client, 400, rpcError(JSONObject.NULL, -32600, "Invalid Request").toString())
            }
        } catch (_: Exception) {
        } finally {
            runCatching { client.close() }
        }
    }

    private fun handle(serverName: String, req: JSONObject): JSONObject? {
        val method = req.optString("method")
        val hasId = req.has("id") && !req.isNull("id")
        val id = if (hasId) req.opt("id") else JSONObject.NULL
        if (!hasId) return null
        fun ok(result: Any?): JSONObject = JSONObject().put("jsonrpc", "2.0").put("id", id).put("result", result)
        return when (method) {
            "initialize" -> {
                val params = req.optJSONObject("params")
                val requested = params?.optString("protocolVersion").orEmpty()
                val version = if (requested in SUPPORTED_VERSIONS) requested else "2025-11-25"
                ok(jsonOf(
                    "protocolVersion" to version,
                    "capabilities" to jsonOf("tools" to jsonOf("listChanged" to false)),
                    "serverInfo" to jsonOf("name" to "ras4-$serverName", "version" to "0.3.0"),
                ))
            }
            "ping" -> ok(JSONObject())
            "tools/list" -> {
                val arr = JSONArray()
                for (t in toolsFor(serverName)) arr.put(jsonOf(
                    "name" to t.name,
                    "description" to t.description,
                    "inputSchema" to t.schema,
                ))
                ok(jsonOf("tools" to arr))
            }
            "tools/call" -> {
                val params = req.optJSONObject("params") ?: JSONObject()
                val name = params.optString("name")
                val args = params.optJSONObject("arguments") ?: JSONObject()
                val tool = toolsFor(serverName).firstOrNull { it.name == name }
                if (tool == null) {
                    ok(McpResult.text("There is no tool called $name", true).toJson())
                } else {
                    val result = try {
                        tool.call(args)
                    } catch (e: Throwable) {
                        McpResult.text(e.message ?: e.toString(), true)
                    }
                    ok(result.toJson())
                }
            }
            else -> if (method.startsWith("notifications/")) null
            else rpcError(id, -32601, "Method not found: $method")
        }
    }

    private fun rpcError(id: Any?, code: Int, message: String): JSONObject =
        JSONObject().put("jsonrpc", "2.0").put("id", id ?: JSONObject.NULL)
            .put("error", JSONObject().put("code", code).put("message", message))

    private fun reply(client: Socket, code: Int, body: String?, extra: String = "") {
        val bytes = if (body != null) body.toByteArray(Charsets.UTF_8) else ByteArray(0)
        val reason = when (code) {
            200 -> "OK"
            202 -> "Accepted"
            400 -> "Bad Request"
            401 -> "Unauthorized"
            404 -> "Not Found"
            405 -> "Method Not Allowed"
            413 -> "Payload Too Large"
            else -> "Error"
        }
        val out = client.getOutputStream()
        val headers = buildString {
            append("HTTP/1.1 $code $reason\r\n")
            if (body != null) append("Content-Type: application/json\r\n")
            append("Content-Length: ${bytes.size}\r\n")
            append(extra)
            append("Connection: close\r\n\r\n")
        }
        out.write(headers.toByteArray(Charsets.UTF_8))
        if (bytes.isNotEmpty()) out.write(bytes)
        out.flush()
    }

    companion object {
        private val SUPPORTED_VERSIONS = setOf(
            "2024-11-05", "2025-03-26", "2025-06-18", "2025-11-25", "2026-07-28",
        )
    }
}
