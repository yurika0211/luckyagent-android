package com.luckyagent.android.ui.util

import com.luckyagent.android.data.api.RuntimeCommand

private val slashCommandNameRegex = Regex("^[A-Za-z][A-Za-z0-9_-]*$")

private val standaloneCommands: List<RuntimeCommand> = listOf(
    RuntimeCommand(
        name = "search",
        usage = "/search <关键词>",
        description = "联网搜索并结合网页结果回答",
        group = "local",
    ),
    RuntimeCommand(
        name = "stop",
        usage = "/stop",
        description = "停止当前生成",
        group = "session",
    ),
)

private val runtimeStopCommand = RuntimeCommand(
    name = "stop",
    usage = "/stop",
    description = "停止当前生成",
    group = "session",
)

private val runtimeLuckyCommand = RuntimeCommand(
    name = "lucky",
    usage = "/lucky on|off|status|cancel",
    description = "分段收集消息并合并发送",
    group = "session",
)

/**
 * Extracts the active slash command query when the composer starts with a single `/`
 * and has no arguments, newlines, or invalid command characters yet.
 */
fun extractSlashCommandQuery(text: String): String? {
    if (!text.startsWith("/")) return null
    if (text.startsWith("//")) return null
    val query = text.substring(1)
    if (query.isEmpty()) return ""
    if (query.any { it == '\n' || it == '\r' || it.isWhitespace() }) return null
    if (!slashCommandNameRegex.matches(query)) return null
    return query
}

/**
 * Builds the deduplicated list of slash commands available for the current connection mode.
 */
fun availableComposerCommands(
    serverCommands: List<RuntimeCommand>,
    connectionMode: String,
    luckySupported: Boolean,
): List<RuntimeCommand> {
    if (connectionMode == "standalone") {
        return standaloneCommands
    }
    val deduped = linkedMapOf<String, RuntimeCommand>()
    for (command in serverCommands) {
        val normalized = command.name.trim().trimStart('/').lowercase()
        if (normalized.isEmpty() || normalized in deduped) continue
        deduped[normalized] = command.copy(name = command.name.trim().trimStart('/'))
    }
    if ("stop" !in deduped) {
        deduped["stop"] = runtimeStopCommand
    }
    if (luckySupported && "lucky" !in deduped) {
        deduped["lucky"] = runtimeLuckyCommand
    }
    return deduped.values.toList()
}

/**
 * Filters and ranks slash commands by prefix match, then name substring, then usage/description.
 */
fun filterSlashCommands(
    commands: List<RuntimeCommand>,
    query: String,
    limit: Int = 8,
): List<RuntimeCommand> {
    if (limit <= 0) return emptyList()
    val deduped = linkedMapOf<String, RuntimeCommand>()
    for (command in commands) {
        val key = command.name.trim().trimStart('/').lowercase()
        if (key.isEmpty() || key in deduped) continue
        deduped[key] = command.copy(name = command.name.trim().trimStart('/'))
    }
    val needle = query.trim().trimStart('/').lowercase()
    if (needle.isEmpty()) {
        return deduped.values.take(limit)
    }
    val prefixMatches = mutableListOf<RuntimeCommand>()
    val nameSubstringMatches = mutableListOf<RuntimeCommand>()
    val detailSubstringMatches = mutableListOf<RuntimeCommand>()
    for ((key, command) in deduped) {
        when {
            key.startsWith(needle) -> prefixMatches += command
            key.contains(needle) -> nameSubstringMatches += command
            command.usage.lowercase().contains(needle) ||
                command.description.lowercase().contains(needle) -> detailSubstringMatches += command
        }
    }
    return (prefixMatches + nameSubstringMatches + detailSubstringMatches).take(limit)
}

fun selectSlashCommandText(command: RuntimeCommand): String = "/${command.name.trimStart('/')} "

fun nextSlashSelectionIndex(currentIndex: Int, delta: Int, count: Int): Int? {
    if (count <= 0) return null
    val safeCurrent = currentIndex.coerceIn(0, count - 1)
    return ((safeCurrent + delta) % count + count) % count
}

fun shouldShowComposerStopButton(
    isResponding: Boolean,
    inputText: String,
    hasPendingMedia: Boolean,
): Boolean = isResponding && inputText.isBlank() && !hasPendingMedia