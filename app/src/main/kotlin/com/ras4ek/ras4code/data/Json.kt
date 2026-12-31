package com.ras4ek.ras4code.data

import org.json.JSONArray
import org.json.JSONObject

/**
 * Small, forgiving readers around org.json. They treat JSON null and missing keys
 * the same way and never hand callers the literal string "null".
 */
fun JSONObject.str(key: String): String? {
    if (!has(key) || isNull(key)) return null
    val value = optString(key)
    return value.takeIf { it.isNotEmpty() }
}

fun JSONArray?.objects(): List<JSONObject> {
    val array = this ?: return emptyList()
    val items = ArrayList<JSONObject>(array.length())
    for (i in 0 until array.length()) {
        array.optJSONObject(i)?.let { items.add(it) }
    }
    return items
}

fun JSONArray?.strings(): List<String> {
    val array = this ?: return emptyList()
    val items = ArrayList<String>(array.length())
    for (i in 0 until array.length()) {
        val text = array.optString(i)
        if (text.isNotEmpty()) items.add(text)
    }
    return items
}

fun JSONObject?.entries(): List<Pair<String, JSONObject>> {
    val obj = this ?: return emptyList()
    val items = ArrayList<Pair<String, JSONObject>>()
    val keys = obj.keys()
    while (keys.hasNext()) {
        val key = keys.next()
        obj.optJSONObject(key)?.let { items.add(key to it) }
    }
    return items
}

/** Builds a JSON object, quietly skipping null values. */
fun jsonOf(vararg pairs: Pair<String, Any?>): JSONObject {
    val obj = JSONObject()
    for ((key, value) in pairs) {
        if (value != null) obj.put(key, value)
    }
    return obj
}
