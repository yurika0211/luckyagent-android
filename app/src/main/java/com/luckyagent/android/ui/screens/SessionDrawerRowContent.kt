package com.luckyagent.android.ui.screens

import com.luckyagent.android.data.api.RuntimeSession
import com.luckyagent.android.ui.isFixedRoleSession
import java.time.Instant
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

internal data class SessionDrawerRowContent(
    val id: String,
    val title: String,
    val summary: String,
    val meta: String,
    val pinned: Boolean,
    val fixedRole: Boolean,
    val unread: Boolean = false,
    val unreadCount: Int = 0,
    val hasDraft: Boolean = false,
)

private val sessionTimeFormatter = DateTimeFormatter.ofPattern("HH:mm", Locale.getDefault())
private val sessionSameYearFormatter = DateTimeFormatter.ofPattern("MM-dd", Locale.getDefault())
private val sessionOlderFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.getDefault())

internal fun clipSessionLine(value: String, limit: Int): String {
    val text = value.trim()
    if (text.length <= limit) return text
    return text.take(limit - 1) + "…"
}

/** Title, one-line summary, and meta are fixed before the row is composed. */
internal fun sessionDrawerRowContent(
    session: RuntimeSession,
    draftSummary: String? = null,
    unread: Boolean = false,
    unreadCount: Int = 0,
    hasDraft: Boolean = false,
    nowMillis: Long = System.currentTimeMillis(),
    zoneId: ZoneId = ZoneId.systemDefault(),
): SessionDrawerRowContent {
    val title = session.title?.trim()?.takeIf { it.isNotEmpty() } ?: session.id
    val summary = draftSummary?.takeIf { it.isNotEmpty() }
        ?: session.recap.orEmpty().lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() }.orEmpty()
    val timestamp = sequenceOf(session.updatedAt, session.createdAt)
        .mapNotNull { it?.trim()?.takeIf(String::isNotEmpty) }
        .firstOrNull()
    val meta = buildList {
        timestamp?.let { raw ->
            formatSessionDrawerTimestamp(raw, nowMillis = nowMillis, zoneId = zoneId)
                .takeIf(String::isNotEmpty)
                ?.let(::add)
        }
        session.messageCount?.let { add("$it 条消息") }
    }.joinToString(" · ")
    return SessionDrawerRowContent(
        id = session.id,
        title = clipSessionLine(title, 48),
        summary = clipSessionLine(summary, 80),
        meta = meta,
        pinned = session.pinned,
        fixedRole = isFixedRoleSession(session),
        unread = unread,
        unreadCount = unreadCount.coerceAtLeast(0),
        hasDraft = hasDraft,
    )
}

internal fun formatSessionDrawerTimestamp(
    raw: String,
    nowMillis: Long = System.currentTimeMillis(),
    zoneId: ZoneId = ZoneId.systemDefault(),
): String {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return ""
    val parsed = parseSessionTimestamp(trimmed, zoneId) ?: return formatSessionRowTime(trimmed)
    val date = parsed.toLocalDate()
    val nowDate = Instant.ofEpochMilli(nowMillis).atZone(zoneId).toLocalDate()
    return when {
        date == nowDate -> parsed.format(sessionTimeFormatter)
        date == nowDate.minusDays(1) -> "昨天 ${parsed.format(sessionTimeFormatter)}"
        date.year == nowDate.year -> parsed.format(sessionSameYearFormatter)
        else -> parsed.format(sessionOlderFormatter)
    }
}

private fun parseSessionTimestamp(raw: String, zoneId: ZoneId): ZonedDateTime? {
    runCatching { return Instant.parse(raw).atZone(zoneId) }
    runCatching { return OffsetDateTime.parse(raw).atZoneSameInstant(zoneId) }
    runCatching { return LocalDateTime.parse(raw).atZone(zoneId) }
    return null
}

internal fun formatSessionRowTime(raw: String): String {
    val clock = raw.substringAfter('T', "").take(5)
    return if (clock.length == 5 && clock[2] == ':') clock else raw.take(16)
}
