package com.luckyagent.android.ui.screens

/**
 * The chat host publishes at most one unacknowledged frame. Reuse only data
 * from the last frame Dart actually rendered, never a coalesced update.
 * A new engine (including a connection/session change) starts with a full map.
 */
internal fun chatWireSnapshot(
    data: Map<String, Any>,
    previous: Map<String, Any>?,
    rendered: Int,
): Map<String, Any> {
    if (rendered <= 0 || data["page"] != "chat" || previous == null || previous["page"] != "chat") return data
    val history = data["history"] as? Map<*, *> ?: return data
    val base = previous["history"] as? Map<*, *> ?: return data
    val wire = data.toMutableMap()
    // Values are immutable ByteArrays from the thumbnail loader. A new array,
    // changed key, or removal must replace the whole map (including an empty map).
    if (data["thumbnails"] != null && data["thumbnails"] == previous["thumbnails"]) {
        wire.remove("thumbnails")
    }
    if (history === base) {
        wire.remove("history")
    } else {
        val rows = history["rows"] as? List<*> ?: return data
        val old = base["rows"] as? List<*> ?: return data
        // The bounded history window can move on send or pagination. Reuse a
        // row by index only after comparing its entire map, including guards,
        // attachments, date labels and action flags. Keys alone aren't enough.
        val byKey = HashMap<Any, Int>(old.size)
        old.forEachIndexed { i, row ->
            (row as? Map<*, *>)?.get("key")?.let { byKey[it] = i }
        }
        val changes = rows.map { row ->
            val index = (row as? Map<*, *>)?.get("key")?.let(byKey::get)
            if (index != null && row == old[index]) index else row
        }
        wire["history"] = buildMap<Any?, Any?> {
            putAll(history)
            put("rows", changes)
        }
    }
    wire["chatBaseVersion"] = rendered
    return wire
}
