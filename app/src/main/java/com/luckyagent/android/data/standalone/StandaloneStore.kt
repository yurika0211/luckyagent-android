package com.luckyagent.android.data.standalone

import android.content.Context
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

class StandaloneStore internal constructor(private val dir: File) {
    constructor(context: Context) : this(File(context.filesDir, "standalone"))

    private val json = Json { ignoreUnknownKeys = true }
    private val writer = Mutex()

    private fun read(sessionId: String): StandaloneSession {
        val file = file(sessionId)
        if (!file.exists()) return StandaloneSession(id = sessionId)
        val session = json.decodeFromString(StandaloneSession.serializer(), file.readText())
        check(session.id == sessionId) { "会话文件与当前会话不匹配" }
        return session
    }

    suspend fun load(sessionId: String): StandaloneSession =
        writer.withLock { withContext(Dispatchers.IO) { read(sessionId) } }

    // Take the lock before switching dispatchers so clicks retain their order.
    internal suspend fun update(
        sessionId: String,
        transform: (StandaloneSession) -> StandaloneSession?,
    ): StandaloneSession? = writer.withLock {
        withContext(Dispatchers.IO) {
            val changed = transform(read(sessionId)) ?: return@withContext null
            require(changed.id == sessionId)
            val saved = changed.copy(updatedAt = System.currentTimeMillis())
            if (!dir.isDirectory) check(dir.mkdirs()) { "无法创建会话目录" }
            val temp = File.createTempFile("turn-", ".tmp", dir)
            try {
                temp.outputStream().use { out ->
                    out.write(json.encodeToString(saved).toByteArray())
                    out.fd.sync()
                }
                Files.move(temp.toPath(), file(sessionId).toPath(),
                    StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
                saved
            } finally {
                temp.delete()
            }
        }
    }

    internal suspend fun addUser(sessionId: String, turnId: String, text: String) = update(sessionId) { current ->
        if (current.messages.any { it.turnId == turnId }) return@update null
        current.copy(
            title = current.title.ifBlank { text.take(24) },
            messages = current.messages + StandaloneMessage("user", text, turnId = turnId),
        )
    }

    internal suspend fun addReply(
        sessionId: String, turnId: String, search: String?, reply: String?,
        stopped: () -> Boolean = { false },
    ) = update(sessionId) { current ->
        val index = current.messages.indexOfFirst { it.turnId == turnId && it.role == "user" }
        if (index < 0 || current.messages.getOrNull(index + 1)?.turnId == turnId || stopped()) return@update null
        val messages = current.messages.toMutableList()
        if (reply != null) messages.add(index + 1, StandaloneMessage("assistant", reply, turnId = turnId))
        if (search != null) messages.add(index + 1, StandaloneMessage("assistant", search, "search", turnId))
        val merged = current.copy(messages = messages)
        // Later users are waiting for their replies. Never compact their anchors.
        if (index == current.messages.lastIndex && standaloneContextTokens(merged) > 3000) {
            compactStandaloneSession(merged) ?: merged
        } else merged
    }

    private fun file(sessionId: String): File {
        val safe = sessionId.filter { it.isLetterOrDigit() || it == '-' || it == '_' }.ifBlank { "standalone-main" }
        return File(dir, "$safe.json")
    }
}
