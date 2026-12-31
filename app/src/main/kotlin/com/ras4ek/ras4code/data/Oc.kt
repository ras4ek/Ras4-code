package com.ras4ek.ras4code.data

import org.json.JSONObject

/** Slim views over the JSON objects opencode's local API returns. */

class Model(
    val id: String,
    val provider: String,
    val name: String,
    val variants: List<String>,
    val images: Boolean,
    val context: Long,
    val costIn: Double?,
    val costOut: Double?,
    val released: Long,
) {
    val ref: String get() = "$provider/$id"

    companion object {
        fun from(o: JSONObject): Model {
            val limits = o.optJSONObject("limit")
            val price = o.optJSONArray("cost")?.optJSONObject(0)
            val caps = o.optJSONObject("capabilities")?.optJSONArray("input").strings()
            val variantIds = o.optJSONArray("variants").objects().mapNotNull { it.str("id") }
            return Model(
                id = o.str("id").orEmpty(),
                provider = o.str("providerID").orEmpty(),
                name = o.str("name") ?: o.str("id") ?: "",
                variants = variantIds,
                images = "image" in caps,
                context = limits?.optLong("context") ?: 0L,
                costIn = price?.takeIf { it.has("input") }?.optDouble("input"),
                costOut = price?.takeIf { it.has("output") }?.optDouble("output"),
                released = o.optJSONObject("time")?.optLong("released") ?: 0L,
            )
        }
    }
}

class Method(val id: String?, val type: String, val label: String?)

class Connection(val id: String, val label: String?, val active: Boolean)

/** A provider opencode can sign in to, with the ways it offers. */
class Integration(
    val id: String,
    val name: String,
    val methods: List<Method>,
    val connections: List<Connection>,
) {
    val connected: Boolean get() = connections.isNotEmpty()
    val key: Boolean get() = methods.any { it.type == "key" }
    val oauth: List<Method> get() = methods.filter { it.type == "oauth" }
    val external: Boolean get() = methods.any { it.type == "external" }

    companion object {
        fun from(o: JSONObject): Integration {
            val id = o.str("id").orEmpty()
            val name = o.str("name") ?: o.str("id") ?: ""
            val methods = o.optJSONArray("methods").objects().map { m ->
                Method(m.str("id"), m.str("type").orEmpty(), m.str("label"))
            }
            val connections = o.optJSONArray("connections").objects().map { c ->
                val connectionId = c.str("id") ?: c.str("credentialID") ?: ""
                Connection(connectionId, c.str("label"), c.optBoolean("active", true))
            }
            return Integration(id, name, methods, connections)
        }
    }
}

class Session(
    val id: String,
    val title: String,
    val model: String?,
    val variant: String?,
    val updated: Long,
    val busy: Boolean,
    val directory: String?,
    val agent: String?,
) {
    companion object {
        fun from(o: JSONObject): Session {
            val time = o.optJSONObject("time")
            val busyAt = time?.optLong("busy") ?: 0L
            val idleAt = time?.optLong("idle") ?: 0L
            val chosen = o.optJSONObject("model")
            return Session(
                id = o.str("id").orEmpty(),
                title = o.str("title").orEmpty(),
                model = chosen?.let { "${it.str("providerID")}/${it.str("id")}" },
                variant = chosen?.str("variant"),
                updated = time?.optLong("updated") ?: 0L,
                busy = busyAt > 0L && busyAt > idleAt,
                directory = o.optJSONObject("location")?.str("directory"),
                agent = o.str("agent"),
            )
        }
    }
}

sealed interface Part {
    class Text(val text: String) : Part
    class Reasoning(val text: String, val ms: Long) : Part
    class Tool(
        val name: String,
        val status: String,
        val input: JSONObject,
        val output: String,
        val error: String?,
    ) : Part
}

class Message(
    val id: String,
    /** "user", "assistant" or "idle" (the marker that ends a turn and may carry its error). */
    val role: String,
    val text: String = "",
    val files: List<ChatFile> = emptyList(),
    val parts: List<Part> = emptyList(),
    val model: String? = null,
    val error: String? = null,
    val outcome: String? = null,
    val tokensIn: Long = 0L,
    val tokensOut: Long = 0L,
    val done: Boolean = true,
) {
    val user: Boolean get() = role == "user"

    companion object {
        fun error(o: JSONObject?): String? = o?.let { it.str("message") ?: it.str("type") }

        /** Converts an opencode message; attachments are resolved lazily through [attach]. */
        fun from(o: JSONObject, attach: (String, Int, JSONObject) -> ChatFile? = { _, _, _ -> null }): Message? {
            val id = o.str("id") ?: return null
            return when (o.str("type")) {
                "user" -> {
                    val attached = o.optJSONArray("files").objects().mapIndexedNotNull { index, raw ->
                        attach(id, index, raw)
                    }
                    Message(id, "user", text = o.str("text").orEmpty(), files = attached)
                }
                "assistant" -> {
                    val content = o.optJSONArray("content").objects().mapNotNull { parsePart(it) }
                    val tokens = o.optJSONObject("tokens")
                    val modelId = o.optJSONObject("model")?.str("id")
                    val finishTime = o.optJSONObject("time")
                    Message(
                        id = id,
                        role = "assistant",
                        parts = content,
                        model = modelId,
                        error = error(o.optJSONObject("error")),
                        tokensIn = tokens?.optLong("input") ?: 0L,
                        tokensOut = (tokens?.optLong("output") ?: 0L) + (tokens?.optLong("reasoning") ?: 0L),
                        done = finishTime?.has("completed") == true,
                    )
                }
                "idle" -> Message(
                    id = id,
                    role = "idle",
                    outcome = o.str("outcome"),
                    error = error(o.optJSONObject("error")),
                )
                else -> null
            }
        }

        private fun parsePart(c: JSONObject): Part? = when (c.str("type")) {
            "text" -> Part.Text(c.str("text").orEmpty())
            "reasoning" -> {
                val time = c.optJSONObject("time")
                val ms = if (time != null && time.has("completed")) {
                    time.optLong("completed") - time.optLong("created")
                } else 0L
                Part.Reasoning(c.str("text").orEmpty(), ms)
            }
            "tool" -> {
                val state = c.optJSONObject("state") ?: JSONObject()
                val text = state.optJSONArray("content").objects()
                    .mapNotNull { piece -> piece.str("text") }
                    .joinToString("\n")
                Part.Tool(
                    name = c.str("name") ?: "tool",
                    status = state.str("status") ?: "running",
                    input = state.optJSONObject("input") ?: JSONObject(),
                    output = text,
                    error = error(state.optJSONObject("error")),
                )
            }
            else -> null
        }
    }
}

/** A permission request from opencode: run [action] on [resources]? */
class Ask(
    val id: String,
    val session: String,
    val action: String,
    val resources: List<String>,
    val message: String?,
) {
    companion object {
        fun from(o: JSONObject) = Ask(
            id = o.str("id").orEmpty(),
            session = o.str("sessionID").orEmpty(),
            action = o.str("action").orEmpty(),
            resources = o.optJSONArray("resources").strings(),
            message = o.str("message"),
        )
    }
}
